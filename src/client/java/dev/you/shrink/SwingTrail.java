package dev.you.shrink;

import dev.you.shrink.mixin.RenderLayersAccessor;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderContext;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.Arm;
import net.minecraft.util.math.Vec3d;

import java.util.ArrayDeque;
import java.util.Iterator;

/**
 * A short-lived luminous ribbon sampled at the local player's weapon tip.
 * The 30 point deque is a bounded ring buffer and uses nanosecond timestamps.
 */
public final class SwingTrail {
    private static final long TRAIL_LIFETIME_NANOS = 300_000_000L;
    private static final int MAX_POINTS = 30;
    private static final long MIN_SAMPLE_SPACING_NANOS = 4_000_000L;

    private static final ArrayDeque<TrailPoint> POINTS = new ArrayDeque<>(MAX_POINTS);

    private static long swingStartedAtNanos = Long.MIN_VALUE;
    private static long lastSampleAtNanos = Long.MIN_VALUE;
    private static int sampledPlayerId = -1;

    private SwingTrail() {
    }

    /**
     * Called by the ClientPlayerInteractionManager.attackEntity HEAD hook.
     */
    public static void start(ClientPlayerEntity player) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (player == null || client.player != player) {
            return;
        }

        long now = System.nanoTime();
        POINTS.clear();
        swingStartedAtNanos = now;
        lastSampleAtNanos = Long.MIN_VALUE;
        sampledPlayerId = player.getId();
    }

    public static void render(WorldRenderContext context) {
        MinecraftClient client = MinecraftClient.getInstance();
        ClientPlayerEntity player = client.player;

        if (client.world == null || player == null || sampledPlayerId != player.getId()) {
            clear();
            return;
        }

        long now = System.nanoTime();
        long swingAge = now - swingStartedAtNanos;

        if (swingStartedAtNanos != Long.MIN_VALUE && swingAge <= TRAIL_LIFETIME_NANOS
                && (lastSampleAtNanos == Long.MIN_VALUE
                || now - lastSampleAtNanos >= MIN_SAMPLE_SPACING_NANOS)) {
            float progress = clamp01(swingAge / (float) TRAIL_LIFETIME_NANOS);
            POINTS.addLast(new TrailPoint(weaponTip(player, progress), now));
            lastSampleAtNanos = now;

            while (POINTS.size() > MAX_POINTS) {
                POINTS.removeFirst();
            }
        }

        while (!POINTS.isEmpty()
                && now - POINTS.peekFirst().createdAtNanos > TRAIL_LIFETIME_NANOS) {
            POINTS.removeFirst();
        }

        if (POINTS.size() < 2) {
            if (swingAge > TRAIL_LIFETIME_NANOS && POINTS.isEmpty()) {
                clear();
            }
            return;
        }

        Vec3d cameraPos = context.gameRenderer().getCamera().getCameraPos();
        MatrixStack matrices = context.matrices();
        VertexConsumer consumer = context.consumers().getBuffer(
                RenderLayersAccessor.shrink$getDebugFilledBox()
        );

        Iterator<TrailPoint> iterator = POINTS.iterator();
        TrailPoint previous = iterator.next();

        while (iterator.hasNext()) {
            TrailPoint current = iterator.next();
            drawSegment(consumer, matrices.peek(), previous, current, cameraPos, now);
            previous = current;
        }

        if (swingAge > TRAIL_LIFETIME_NANOS && POINTS.isEmpty()) {
            clear();
        }
    }

    private static Vec3d weaponTip(ClientPlayerEntity player, float progress) {
        Vec3d origin = player.getLerpedPos(1.0f);
        double yaw = Math.toRadians(player.getYaw());

        double armSign = player.getMainArm() == Arm.RIGHT ? 1.0 : -1.0;
        double angle = -1.18 + progress * 2.36;

        // A stylized sweeping path in front of the active hand, with a slight rise and fall.
        double localX = armSign * (0.30 + Math.sin(angle) * 0.62);
        double localY = 1.13 + Math.cos(angle) * 0.30
                + Math.sin(progress * Math.PI) * 0.08;
        double localZ = 0.43 + Math.sin(progress * Math.PI) * 0.10;

        double worldX = localX * Math.cos(yaw) - localZ * Math.sin(yaw);
        double worldZ = localX * Math.sin(yaw) + localZ * Math.cos(yaw);

        return origin.add(worldX, localY, worldZ);
    }

    private static void drawSegment(
            VertexConsumer consumer,
            MatrixStack.Entry matrix,
            TrailPoint from,
            TrailPoint to,
            Vec3d cameraPos,
            long now
    ) {
        Vec3d delta = to.position.subtract(from.position);
        if (delta.lengthSquared() < 1.0E-8) {
            return;
        }

        Vec3d side = new Vec3d(-delta.y, delta.x, 0.0);
        if (side.lengthSquared() < 1.0E-8) {
            side = new Vec3d(0.0, 0.0, 1.0);
        } else {
            side = side.normalize();
        }

        float fadeFrom = 1.0f - clamp01(
                (now - from.createdAtNanos) / (float) TRAIL_LIFETIME_NANOS
        );
        float fadeTo = 1.0f - clamp01(
                (now - to.createdAtNanos) / (float) TRAIL_LIFETIME_NANOS
        );
        float alpha = Math.min(fadeFrom, fadeTo);
        if (alpha <= 0.005f) {
            return;
        }

        float width = 0.012f + 0.038f * alpha;
        Vec3d offset = side.multiply(width);
        Vec3d p0 = from.position.subtract(cameraPos);
        Vec3d p1 = to.position.subtract(cameraPos);

        // Outer cyan-white aura, then the narrow near-white blade highlight.
        emitRibbon(consumer, matrix, p0, p1, offset.multiply(2.4),
                0.56f, 0.82f, 1.0f, alpha * 0.16f);
        emitRibbon(consumer, matrix, p0, p1, offset,
                0.80f, 0.93f, 1.0f, alpha * 0.58f);
        emitRibbon(consumer, matrix, p0, p1, offset.multiply(0.30),
                1.0f, 1.0f, 1.0f, alpha * 0.96f);
    }

    private static void emitRibbon(
            VertexConsumer consumer,
            MatrixStack.Entry matrix,
            Vec3d from,
            Vec3d to,
            Vec3d offset,
            float red,
            float green,
            float blue,
            float alpha
    ) {
        Vec3d a = from.add(offset);
        Vec3d b = to.add(offset);
        Vec3d c = to.subtract(offset);
        Vec3d d = from.subtract(offset);

        vertex(consumer, matrix, a, red, green, blue, alpha);
        vertex(consumer, matrix, b, red, green, blue, alpha);
        vertex(consumer, matrix, c, red, green, blue, alpha);
        vertex(consumer, matrix, d, red, green, blue, alpha);
    }

    private static void vertex(
            VertexConsumer consumer,
            MatrixStack.Entry matrix,
            Vec3d position,
            float red,
            float green,
            float blue,
            float alpha
    ) {
        consumer.vertex(matrix, (float) position.x, (float) position.y, (float) position.z)
                .color(red, green, blue, alpha);
    }

    private static float clamp01(float value) {
        return Math.max(0.0f, Math.min(1.0f, value));
    }

    private static void clear() {
        POINTS.clear();
        swingStartedAtNanos = Long.MIN_VALUE;
        lastSampleAtNanos = Long.MIN_VALUE;
        sampledPlayerId = -1;
    }

    private record TrailPoint(Vec3d position, long createdAtNanos) {
    }
}
