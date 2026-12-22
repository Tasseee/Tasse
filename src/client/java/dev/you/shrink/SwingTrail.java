package dev.you.shrink;

import dev.you.shrink.mixin.RenderLayersAccessor;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderContext;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.util.Arm;
import net.minecraft.util.math.Vec3d;

import java.util.ArrayDeque;
import java.util.Iterator;

/**
 * Client-only luminous swing ribbon for the local player's attack.
 *
 * The trail samples a stylized weapon-tip arc from the local hand position.
 * It stores at most 30 timestamped points and fades each point over 300 ms.
 */
public final class SwingTrail {
    private static final long TRAIL_LIFETIME_NANOS = 300_000_000L;
    private static final int MAX_POINTS = 30;
    private static final long SAMPLE_INTERVAL_NANOS = 5_000_000L;

    private static final ArrayDeque<TrailPoint> POINTS = new ArrayDeque<>(MAX_POINTS);

    private static long startedAtNanos = Long.MIN_VALUE;
    private static long lastSampleAtNanos = Long.MIN_VALUE;
    private static int playerEntityId = -1;
    private static double capturedYaw;
    private static double capturedPitch;
    private static double weaponLength = 0.72;

    private SwingTrail() {
    }

    /**
     * Called by the client attack hook. It deliberately ignores every player
     * except MinecraftClient.getInstance().player.
     */
    public static void start(ClientPlayerEntity player) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (player == null || client.player != player) {
            return;
        }

        long now = System.nanoTime();
        POINTS.clear();
        startedAtNanos = now;
        lastSampleAtNanos = Long.MIN_VALUE;
        playerEntityId = player.getId();

        capturedYaw = Math.toRadians(player.getYaw());
        capturedPitch = Math.toRadians(player.getPitch());

        // A held item extends the trail further than an empty-hand punch.
        weaponLength = player.getMainHandStack().isEmpty() ? 0.46 : 0.78;
    }

    /**
     * Called inside the existing ShrinkClient END_MAIN render callback.
     * No additional WorldRenderEvents listener is registered here.
     */
    public static void render(WorldRenderContext context) {
        MinecraftClient client = MinecraftClient.getInstance();
        ClientPlayerEntity player = client.player;

        if (client.world == null || player == null || player.getId() != playerEntityId) {
            clear();
            return;
        }

        if (startedAtNanos == Long.MIN_VALUE) {
            return;
        }

        long now = System.nanoTime();
        long age = now - startedAtNanos;

        if (age <= TRAIL_LIFETIME_NANOS
                && (lastSampleAtNanos == Long.MIN_VALUE
                || now - lastSampleAtNanos >= SAMPLE_INTERVAL_NANOS)) {
            double progress = clamp01(age / (double) TRAIL_LIFETIME_NANOS);
            POINTS.addLast(new TrailPoint(weaponTip(player, progress), now));

            while (POINTS.size() > MAX_POINTS) {
                POINTS.removeFirst();
            }

            lastSampleAtNanos = now;
        }

        while (!POINTS.isEmpty()
                && now - POINTS.peekFirst().createdAtNanos >= TRAIL_LIFETIME_NANOS) {
            POINTS.removeFirst();
        }

        if (POINTS.size() < 2) {
            if (age > TRAIL_LIFETIME_NANOS && POINTS.isEmpty()) {
                clear();
            }
            return;
        }

        Vec3d cameraPos = context.gameRenderer().getCamera().getCameraPos();
        Vec3d cameraRight = context.gameRenderer().getCamera()
                .getRotation()
                .transform(new Vec3d(1.0, 0.0, 0.0));
        VertexConsumer consumer = context.consumers().getBuffer(
                RenderLayersAccessor.shrink$getDebugFilledBox()
        );

        Iterator<TrailPoint> iterator = POINTS.iterator();
        TrailPoint previous = iterator.next();

        while (iterator.hasNext()) {
            TrailPoint current = iterator.next();
            drawSegment(consumer, previous, current, cameraPos, cameraRight, now);
            previous = current;
        }

        if (age > TRAIL_LIFETIME_NANOS && POINTS.isEmpty()) {
            clear();
        }
    }

    /**
     * Approximate the held item's tip by starting at the active hand and
     * sweeping it through a smooth arc in front of the player's facing vector.
     */
    private static Vec3d weaponTip(ClientPlayerEntity player, double progress) {
        // Use the player's live yaw while retaining the pitch captured at attack start.
        double yaw = Math.toRadians(player.getYaw());
        double pitch = capturedPitch * 0.35 + Math.toRadians(player.getPitch()) * 0.65;

        Vec3d forward = new Vec3d(
                -Math.sin(yaw) * Math.cos(pitch),
                -Math.sin(pitch),
                Math.cos(yaw) * Math.cos(pitch)
        ).normalize();

        Vec3d right = new Vec3d(Math.cos(yaw), 0.0, Math.sin(yaw)).normalize();
        double handSide = player.getMainArm() == Arm.RIGHT ? 1.0 : -1.0;

        Vec3d hand = player.getLerpedPos(1.0f)
                .add(0.0, player.getHeight() * 0.72, 0.0)
                .add(right.multiply(0.31 * handSide))
                .add(forward.multiply(0.20));

        double arc = -1.16 + progress * 2.32;
        double lateral = Math.sin(arc) * weaponLength * 0.70 * handSide;
        double lift = Math.cos(arc) * weaponLength * 0.30;
        double extension = weaponLength * (0.74 + 0.25 * Math.sin(progress * Math.PI));

        Vec3d tip = hand
                .add(forward.multiply(extension))
                .add(right.multiply(lateral))
                .add(0.0, lift, 0.0);

        // A faint secondary sweep follows the captured attack direction, making
        // the shape stable if the player rotates slightly during the 300 ms arc.
        double yawDrift = yaw - capturedYaw;
        return tip.add(right.multiply(Math.sin(yawDrift) * 0.035));
    }

    private static void drawSegment(
            VertexConsumer consumer,
            TrailPoint from,
            TrailPoint to,
            Vec3d cameraPos,
            Vec3d cameraRight,
            long now
    ) {
        Vec3d delta = to.position.subtract(from.position);
        if (delta.lengthSquared() < 1.0E-8) {
            return;
        }

        float fromFade = 1.0f - clamp01(
                (now - from.createdAtNanos) / (float) TRAIL_LIFETIME_NANOS
        );
        float toFade = 1.0f - clamp01(
                (now - to.createdAtNanos) / (float) TRAIL_LIFETIME_NANOS
        );
        float alpha = Math.min(fromFade, toFade);
        if (alpha <= 0.005f) {
            return;
        }

        Vec3d side = delta.crossProduct(cameraPos.subtract(from.position)).normalize();
        if (side.lengthSquared() < 1.0E-6) {
            side = cameraRight;
        }
        side = side.normalize();

        float halfWidth = 0.012f + 0.034f * alpha;
        Vec3d offset = side.multiply(halfWidth);
        Vec3d a = from.position.subtract(cameraPos);
        Vec3d b = to.position.subtract(cameraPos);

        // Three translucent bands make a soft gold-white glow without textures.
        emitRibbon(consumer, a, b, offset.multiply(2.6),
                1.0f, 0.70f, 0.24f, alpha * 0.10f);
        emitRibbon(consumer, a, b, offset.multiply(1.35),
                1.0f, 0.86f, 0.48f, alpha * 0.32f);
        emitRibbon(consumer, a, b, offset.multiply(0.34),
                1.0f, 0.98f, 0.84f, alpha * 0.82f);
    }

    private static void emitRibbon(
            VertexConsumer consumer,
            Vec3d from,
            Vec3d to,
            Vec3d halfWidth,
            float red,
            float green,
            float blue,
            float alpha
    ) {
        Vec3d a = from.add(halfWidth);
        Vec3d b = to.add(halfWidth);
        Vec3d c = to.subtract(halfWidth);
        Vec3d d = from.subtract(halfWidth);

        vertex(consumer, a, red, green, blue, alpha);
        vertex(consumer, b, red, green, blue, alpha);
        vertex(consumer, c, red, green, blue, alpha);
        vertex(consumer, d, red, green, blue, alpha);
    }

    private static void vertex(
            VertexConsumer consumer,
            Vec3d position,
            float red,
            float green,
            float blue,
            float alpha
    ) {
        // PRÜFEN: The debug filled-box layer is color-only and uses vertex alpha;
        // it does not expose a dedicated additive blend mode.
        consumer.vertex(
                (float) position.x,
                (float) position.y,
                (float) position.z
        ).color(red, green, blue, alpha);
    }

    private static double clamp01(double value) {
        return Math.max(0.0, Math.min(1.0, value));
    }

    private static float clamp01(float value) {
        return Math.max(0.0f, Math.min(1.0f, value));
    }

    private static void clear() {
        POINTS.clear();
        startedAtNanos = Long.MIN_VALUE;
        lastSampleAtNanos = Long.MIN_VALUE;
        playerEntityId = -1;
    }

    private record TrailPoint(Vec3d position, long createdAtNanos) {
    }
}
