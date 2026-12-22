package dev.you.shrink;

import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderContext;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.RenderLayers;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.math.Vec3d;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * Short-lived aurora ribbon shown when the local player swings in Minecraft.
 * This is a client-side cosmetic only; it does not change hit detection or damage.
 */
public final class SwingTrail {
    private static final long LIFETIME_NANOS = 520_000_000L;
    private static final int SEGMENTS = 30;
    private static final List<Swing> ACTIVE = new ArrayList<>();

    private SwingTrail() {
    }

    public static void trigger(PlayerEntity player) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (!ShrinkConfig.swingTrailEnabled || client.world == null || client.player != player) {
            return;
        }

        ACTIVE.add(new Swing(player.getPos(), player.getYaw(), player.getPitch(), System.nanoTime()));
        while (ACTIVE.size() > 8) {
            ACTIVE.remove(0);
        }
    }

    public static void render(WorldRenderContext context) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (!ShrinkConfig.swingTrailEnabled || client.world == null || client.player == null) {
            clear();
            return;
        }

        long now = System.nanoTime();
        Iterator<Swing> iterator = ACTIVE.iterator();
        while (iterator.hasNext()) {
            if (now - iterator.next().startedAtNanos() >= LIFETIME_NANOS) {
                iterator.remove();
            }
        }

        if (ACTIVE.isEmpty()) {
            return;
        }

        Vec3d camera = context.gameRenderer().getCamera().getCameraPos();
        MatrixStack matrices = context.matrices();
        VertexConsumer consumer = context.consumers().getBuffer(RenderLayers.debugQuads());

        for (Swing swing : List.copyOf(ACTIVE)) {
            float age = Math.max(0.0f,
                    (now - swing.startedAtNanos()) / (float) LIFETIME_NANOS);
            float reveal = Math.min(1.0f, age / 0.24f);
            float remaining = 1.0f - age;
            float fade = remaining * remaining * (3.0f - 2.0f * remaining);

            Basis basis = createBasis(swing.yaw(), swing.pitch());
            matrices.push();
            matrices.translate(
                    swing.position().x - camera.x,
                    swing.position().y - camera.y,
                    swing.position().z - camera.z
            );

            // Three layered ribbons create a soft violet glow, cyan body and bright core.
            drawRibbon(consumer, matrices.peek(), basis, reveal,
                    0.155f, 0.19f * fade, 0.34f, 0.30f, 1.0f);
            drawRibbon(consumer, matrices.peek(), basis, reveal,
                    0.078f, 0.62f * fade, 0.10f, 0.72f, 1.0f);
            drawRibbon(consumer, matrices.peek(), basis, reveal,
                    0.018f, 0.96f * fade, 0.82f, 0.98f, 1.0f);

            if (reveal > 0.35f && fade > 0.12f) {
                drawSpark(consumer, matrices.peek(), basis, 0.24f, reveal,
                        0.043f, 0.86f * fade);
                drawSpark(consumer, matrices.peek(), basis, 0.56f, reveal,
                        0.052f, 0.96f * fade);
                drawSpark(consumer, matrices.peek(), basis, 0.82f, reveal,
                        0.036f, 0.78f * fade);
            }

            matrices.pop();
        }
    }

    public static void clear() {
        ACTIVE.clear();
    }

    private static Basis createBasis(float yawDegrees, float pitchDegrees) {
        double yaw = Math.toRadians(yawDegrees);
        double pitch = Math.toRadians(pitchDegrees);

        Vec3d right = new Vec3d(Math.cos(yaw), 0.0, Math.sin(yaw));
        Vec3d forward = new Vec3d(
                -Math.sin(yaw) * Math.cos(pitch),
                -Math.sin(pitch),
                Math.cos(yaw) * Math.cos(pitch)
        );
        Vec3d up = forward.crossProduct(right).normalize();
        return new Basis(right, up, forward);
    }

    private static void drawRibbon(
            VertexConsumer consumer,
            MatrixStack.Entry matrix,
            Basis basis,
            float reveal,
            float width,
            float alpha,
            float red,
            float green,
            float blue
    ) {
        if (reveal <= 0.005f || alpha <= 0.005f) {
            return;
        }

        int steps = Math.max(2, Math.round(SEGMENTS * reveal));
        Vec3d previousLeft = null;
        Vec3d previousRight = null;
        float previousT = 0.0f;

        for (int i = 0; i <= steps; i++) {
            float t = reveal * i / steps;
            ArcSample sample = sample(basis, t);
            float taper = (float) Math.pow(Math.max(0.0, Math.sin(Math.PI * t)), 0.48);
            float halfWidth = width * (0.12f + 0.88f * taper);
            Vec3d left = sample.center().add(sample.normal().multiply(halfWidth));
            Vec3d right = sample.center().subtract(sample.normal().multiply(halfWidth));

            if (i > 0) {
                float middle = (previousT + t) * 0.5f;
                float middleTaper = (float) Math.pow(
                        Math.max(0.0, Math.sin(Math.PI * middle)), 0.48);
                float segmentAlpha = alpha * (0.22f + 0.78f * middleTaper);
                float colorShift = middle * 0.12f;
                float r = Math.min(1.0f, red + colorShift);
                float g = Math.min(1.0f, green + colorShift * 0.6f);

                Vec3d[] quad = {previousLeft, left, right, previousRight};
                emitQuad(consumer, matrix, quad, r, g, blue, segmentAlpha);
                emitQuad(consumer, matrix,
                        new Vec3d[]{quad[0], quad[3], quad[2], quad[1]},
                        r, g, blue, segmentAlpha * 0.88f);
            }

            previousLeft = left;
            previousRight = right;
            previousT = t;
        }
    }

    private static ArcSample sample(Basis basis, float t) {
        double angle = -1.12 + 2.24 * t;
        double x = Math.sin(angle) * 0.92;
        double y = 1.10 + Math.cos(angle) * 0.43;
        double z = 0.58 + Math.cos(angle * 0.5) * 0.035;

        double dx = Math.cos(angle) * 0.92 * 2.24;
        double dy = -Math.sin(angle) * 0.43 * 2.24;
        double length = Math.max(0.0001, Math.sqrt(dx * dx + dy * dy));
        Vec3d normal = basis.right().multiply(-dy / length)
                .add(basis.up().multiply(dx / length))
                .normalize();

        Vec3d center = basis.right().multiply(x)
                .add(basis.up().multiply(y))
                .add(basis.forward().multiply(z));
        return new ArcSample(center, normal);
    }

    private static void drawSpark(
            VertexConsumer consumer,
            MatrixStack.Entry matrix,
            Basis basis,
            float t,
            float reveal,
            float size,
            float alpha
    ) {
        if (t > reveal) {
            return;
        }

        Vec3d center = sample(basis, t).center();
        Vec3d right = basis.right();
        Vec3d up = basis.up();

        Vec3d[] vertical = {
                center.subtract(up.multiply(size)),
                center.add(right.multiply(size * 0.18)),
                center.add(up.multiply(size)),
                center.subtract(right.multiply(size * 0.18))
        };
        Vec3d[] horizontal = {
                center.subtract(right.multiply(size * 0.62)),
                center.add(up.multiply(size * 0.15)),
                center.add(right.multiply(size * 0.62)),
                center.subtract(up.multiply(size * 0.15))
        };

        emitQuad(consumer, matrix, vertical, 0.92f, 0.99f, 1.0f, alpha);
        emitQuad(consumer, matrix, horizontal, 0.70f, 0.94f, 1.0f, alpha * 0.72f);
    }

    private static void emitQuad(
            VertexConsumer consumer,
            MatrixStack.Entry matrix,
            Vec3d[] points,
            float red,
            float green,
            float blue,
            float alpha
    ) {
        for (Vec3d point : points) {
            consumer.vertex(matrix, (float) point.x, (float) point.y, (float) point.z)
                    .color(red, green, blue, alpha);
        }
    }

    private record Swing(Vec3d position, float yaw, float pitch, long startedAtNanos) {
    }

    private record Basis(Vec3d right, Vec3d up, Vec3d forward) {
    }

    private record ArcSample(Vec3d center, Vec3d normal) {
    }
}
