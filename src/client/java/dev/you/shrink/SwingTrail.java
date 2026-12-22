package dev.you.shrink;

import dev.you.shrink.mixin.RenderLayersAccessor;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderContext;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.util.Arm;
import net.minecraft.util.math.Vec3d;
import org.joml.Vector3f;

import java.util.ArrayDeque;
import java.util.Iterator;

/**
 * Purely cosmetic, client-only golden ribbon shown when the local player swings.
 * It does not change hit detection, damage, reach, or any server-side behavior.
 *
 * Several translucent, tapered ribbons overlap to create a soft gold aura,
 * a warm amber body, and a narrow ivory center. No textures or particles.
 */
public final class SwingTrail {
    private static final long ACTIVE_SWEEP_NANOS = 190_000_000L;
    private static final long TRAIL_LIFETIME_NANOS = 470_000_000L;
    private static final long SAMPLE_INTERVAL_NANOS = 4_000_000L;
    private static final int MAX_POINTS = 52;

    private static final ArrayDeque<TrailPoint> POINTS = new ArrayDeque<>(MAX_POINTS);

    private static long startedAtNanos = Long.MIN_VALUE;
    private static long lastSampleAtNanos = Long.MIN_VALUE;
    private static int playerEntityId = -1;
    private static double capturedYaw;
    private static double capturedPitch;
    private static double sweepLength = 0.72;

    private SwingTrail() {
    }

    /**
     * Starts a local visual-only ribbon. The event is triggered by the local
     * player's client attack hook; it never alters the attack itself.
     */
    public static void start(ClientPlayerEntity player) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (player == null || client.player != player || !ShrinkConfig.swingTrailEnabled) {
            return;
        }

        long now = System.nanoTime();
        POINTS.clear();
        startedAtNanos = now;
        lastSampleAtNanos = Long.MIN_VALUE;
        playerEntityId = player.getId();

        capturedYaw = Math.toRadians(player.getYaw());
        capturedPitch = Math.toRadians(player.getPitch());
        sweepLength = player.getMainHandStack().isEmpty() ? 0.48 : 0.82;
    }

    /**
     * Uses ShrinkClient's existing render callback. This class registers no
     * additional WorldRenderEvents listener.
     */
    public static void render(WorldRenderContext context) {
        MinecraftClient client = MinecraftClient.getInstance();
        ClientPlayerEntity player = client.player;

        if (client.world == null || player == null || !ShrinkConfig.swingTrailEnabled
                || player.getId() != playerEntityId) {
            clear();
            return;
        }

        if (startedAtNanos == Long.MIN_VALUE) {
            return;
        }

        long now = System.nanoTime();
        long age = now - startedAtNanos;

        if (age >= TRAIL_LIFETIME_NANOS) {
            clear();
            return;
        }

        if (age <= ACTIVE_SWEEP_NANOS
                && (lastSampleAtNanos == Long.MIN_VALUE
                || now - lastSampleAtNanos >= SAMPLE_INTERVAL_NANOS)) {
            double progress = clamp01(age / (double) ACTIVE_SWEEP_NANOS);
            POINTS.addLast(new TrailPoint(weaponTip(player, progress), progress));

            while (POINTS.size() > MAX_POINTS) {
                POINTS.removeFirst();
            }

            lastSampleAtNanos = now;
        }

        if (POINTS.size() < 2) {
            return;
        }

        float fade = age <= ACTIVE_SWEEP_NANOS
                ? 1.0f
                : 1.0f - clamp01((age - ACTIVE_SWEEP_NANOS)
                / (float) (TRAIL_LIFETIME_NANOS - ACTIVE_SWEEP_NANOS));

        if (fade <= 0.001f) {
            clear();
            return;
        }

        Vec3d cameraPos = context.gameRenderer().getCamera().getCameraPos();
        Vector3f rotatedRight = context.gameRenderer().getCamera()
                .getRotation()
                .transform(new Vector3f(1.0f, 0.0f, 0.0f));
        Vec3d cameraRight = new Vec3d(
                rotatedRight.x,
                rotatedRight.y,
                rotatedRight.z
        );

        // PRÜFEN: The built-in untextured layer supports translucent vertex alpha,
        // but does not expose additive blending. The stacked ribbons create the glow.
        VertexConsumer consumer = context.consumers().getBuffer(
                RenderLayersAccessor.shrink$getDebugFilledBox()
        );

        Iterator<TrailPoint> iterator = POINTS.iterator();
        TrailPoint previous = iterator.next();

        while (iterator.hasNext()) {
            TrailPoint current = iterator.next();
            drawSegment(consumer, previous, current, cameraPos, cameraRight, fade);
            previous = current;
        }
    }

    /**
     * Makes a smooth stylized arc in front of the player's hand position.
     * This is only a render path; it does not participate in combat mechanics.
     */
    private static Vec3d weaponTip(ClientPlayerEntity player, double progress) {
        double yaw = Math.toRadians(player.getYaw());
        double pitch = capturedPitch * 0.35 + Math.toRadians(player.getPitch()) * 0.65;

        Vec3d forward = new Vec3d(
                -Math.sin(yaw) * Math.cos(pitch),
                -Math.sin(pitch),
                Math.cos(yaw) * Math.cos(pitch)
        ).normalize();

        Vec3d right = new Vec3d(
                Math.cos(yaw),
                0.0,
                Math.sin(yaw)
        ).normalize();

        double handSide = player.getMainArm() == Arm.RIGHT ? 1.0 : -1.0;
        Vec3d hand = player.getLerpedPos(1.0f)
                .add(0.0, player.getHeight() * 0.72, 0.0)
                .add(right.multiply(0.31 * handSide))
                .add(forward.multiply(0.20));

        double arc = -1.20 + progress * 2.40;
        double lateral = Math.sin(arc) * sweepLength * 0.72 * handSide;
        double lift = Math.cos(arc) * sweepLength * 0.31;
        double extension = sweepLength * (0.74 + 0.24 * Math.sin(progress * Math.PI));

        Vec3d tip = hand
                .add(forward.multiply(extension))
                .add(right.multiply(lateral))
                .add(0.0, lift, 0.0);

        double yawDrift = yaw - capturedYaw;
        return tip.add(right.multiply(Math.sin(yawDrift) * 0.035));
    }

    private static void drawSegment(
            VertexConsumer consumer,
            TrailPoint from,
            TrailPoint to,
            Vec3d cameraPos,
            Vec3d cameraRight,
            float fade
    ) {
        Vec3d delta = to.position.subtract(from.position);
        if (delta.lengthSquared() < 1.0E-8) {
            return;
        }

        Vec3d midpoint = from.position.add(to.position).multiply(0.5);
        Vec3d side = delta.crossProduct(cameraPos.subtract(midpoint));
        if (side.lengthSquared() < 1.0E-6) {
            side = cameraRight;
        }
        side = side.normalize();

        // The envelope narrows both ends so the ribbon tapers to a clean point.
        float startTaper = taper(from.progress);
        float endTaper = taper(to.progress);
        float middleProgress = (float) ((from.progress + to.progress) * 0.5);
        float fullness = 0.30f + 0.70f * (float) Math.sin(Math.PI * middleProgress);
        float baseHalfWidth = (0.030f + 0.025f * fullness)
                * fade * ShrinkConfig.swingTrailScale;

        Vec3d a = from.position.subtract(cameraPos);
        Vec3d b = to.position.subtract(cameraPos);

        // Wide low-alpha gold haze.
        emitRibbon(
                consumer, a, b, side,
                baseHalfWidth * 3.7f * startTaper,
                baseHalfWidth * 3.7f * endTaper,
                1.0f, 0.60f, 0.12f, fade * 0.075f
        );

        // Softer amber transition band.
        emitRibbon(
                consumer, a, b, side,
                baseHalfWidth * 2.45f * startTaper,
                baseHalfWidth * 2.45f * endTaper,
                1.0f, 0.77f, 0.30f, fade * 0.16f
        );

        // Main luminous gold ribbon.
        emitRibbon(
                consumer, a, b, side,
                baseHalfWidth * 1.32f * startTaper,
                baseHalfWidth * 1.32f * endTaper,
                1.0f, 0.88f, 0.52f, fade * 0.34f
        );

        // Narrow warm-white center for a polished, bright silk-like finish.
        emitRibbon(
                consumer, a, b, side,
                baseHalfWidth * 0.34f * startTaper,
                baseHalfWidth * 0.34f * endTaper,
                1.0f, 0.98f, 0.86f, fade * 0.78f
        );
    }

    private static float taper(double progress) {
        double envelope = Math.sin(Math.PI * clamp01(progress));
        return (float) Math.pow(Math.max(0.0, envelope), 0.62);
    }

    private static void emitRibbon(
            VertexConsumer consumer,
            Vec3d from,
            Vec3d to,
            Vec3d side,
            float fromHalfWidth,
            float toHalfWidth,
            float red,
            float green,
            float blue,
            float alpha
    ) {
        Vec3d fromOffset = side.multiply(fromHalfWidth);
        Vec3d toOffset = side.multiply(toHalfWidth);

        vertex(consumer, from.add(fromOffset), red, green, blue, alpha);
        vertex(consumer, to.add(toOffset), red, green, blue, alpha);
        vertex(consumer, to.subtract(toOffset), red, green, blue, alpha);
        vertex(consumer, from.subtract(fromOffset), red, green, blue, alpha);
    }

    private static void vertex(
            VertexConsumer consumer,
            Vec3d position,
            float red,
            float green,
            float blue,
            float alpha
    ) {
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

    private record TrailPoint(Vec3d position, double progress) {
    }
}
