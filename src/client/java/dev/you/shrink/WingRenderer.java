package dev.you.shrink;

import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderContext;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.render.RenderLayers;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.math.Vec3d;

/**
 * Celestial butterfly wings built from layered translucent crystal petals,
 * animated luminous veins and independent floating aurora streamers.
 */
public final class WingRenderer {
    private static final int PETAL_STEPS = 18;
    private static final int RING_SEGMENTS = 144;

    private WingRenderer() {
    }

    public static void render(WorldRenderContext context) {
        MinecraftClient client = MinecraftClient.getInstance();
        ClientPlayerEntity player = client.player;

        if (client.world == null || player == null || player.isInvisible()
                || (!ShrinkConfig.wingsEnabled && !ShrinkConfig.haloEnabled)) {
            return;
        }

        if (client.options.getPerspective().isFirstPerson() && ShrinkConfig.hideWingsInFirstPerson) {
            return;
        }

        long now = System.nanoTime();
        double seconds = now / 1_000_000_000.0;
        float flap = (float) Math.sin(seconds * Math.PI * 2.0 * 0.58);
        float breathing = (float) Math.sin(seconds * Math.PI * 2.0 * 0.24);
        float haloPulse = 0.93f + 0.07f * (float) Math.sin(seconds * Math.PI * 2.0 * 0.42);
        float haloBob = (float) Math.sin(seconds * Math.PI * 2.0 * 0.31) * 0.018f;

        // Render interpolation is sampled every frame, not locked to the last tick.
        float tickProgress = client.getRenderTickCounter().getTickProgress(false);
        Vec3d cameraPos = context.gameRenderer().getCamera().getCameraPos();
        Vec3d playerPos = player.getLerpedPos(tickProgress);
        double yaw = Math.toRadians(player.getLerpedYaw(tickProgress));

        MatrixStack matrices = context.matrices();
        VertexConsumer consumer = context.consumers().getBuffer(RenderLayers.debugQuads());

        matrices.push();
        matrices.translate(
                playerPos.x - cameraPos.x,
                playerPos.y - cameraPos.y,
                playerPos.z - cameraPos.z
        );

        if (ShrinkConfig.wingsEnabled) {
            matrices.push();
            float wingScale = ShrinkConfig.wingScale;
            matrices.scale(wingScale, wingScale, wingScale);

            // A soft, slow-drifting veil sits behind the wings, not around the player.
            drawAngelAura(consumer, matrices.peek(), yaw, seconds, haloPulse);
            drawWingPair(consumer, matrices.peek(), yaw, flap, breathing, seconds);
            matrices.pop();
        }

        if (ShrinkConfig.haloEnabled) {
            drawHalo(consumer, matrices.peek(), yaw, haloPulse, haloBob, seconds);
        }

        matrices.pop();
    }

    /**
     * A restrained oval of ivory and warm-gold haze behind the feather wings.
     * It is built from a small radial mesh, so there are no spawned particles.
     */
    private static void drawAngelAura(
            VertexConsumer consumer,
            MatrixStack.Entry matrix,
            double yaw,
            double seconds,
            float pulse
    ) {
        final int segments = 32;
        final int rings = 7;

        // Outer warm rim, then a smaller pearly center. Both stay behind the body.
        for (int layer = 0; layer < 2; layer++) {
            float radiusX = layer == 0 ? 1.58f : 1.22f;
            float radiusY = layer == 0 ? 1.20f : 0.91f;
            float baseZ = layer == 0 ? -0.405f : -0.432f;
            float red = layer == 0 ? 1.0f : 0.91f;
            float green = layer == 0 ? 0.79f : 0.94f;
            float blue = layer == 0 ? 0.49f : 1.0f;
            float strength = layer == 0 ? 0.052f : 0.047f;

            float driftX = (float) Math.sin(seconds * 0.42) * 0.035f;
            float driftY = (float) Math.sin(seconds * 0.68 + layer * 0.7) * 0.028f;
            float rotation = (float) Math.sin(seconds * 0.19) * 0.045f;
            float centerY = 1.43f + driftY;

            for (int ring = 0; ring < rings; ring++) {
                float inner = ring / (float) rings;
                float outer = (ring + 1) / (float) rings;
                float mid = (inner + outer) * 0.5f;
                float falloff = 1.0f - mid;
                float alpha = strength * falloff * falloff * pulse;

                for (int segment = 0; segment < segments; segment++) {
                    double a0 = segment * (Math.PI * 2.0 / segments) + rotation;
                    double a1 = (segment + 1) * (Math.PI * 2.0 / segments) + rotation;

                    float[][] quad = {
                            angelAuraPoint(inner, a0, radiusX, radiusY, driftX, centerY, baseZ),
                            angelAuraPoint(outer, a0, radiusX, radiusY, driftX, centerY, baseZ),
                            angelAuraPoint(outer, a1, radiusX, radiusY, driftX, centerY, baseZ),
                            angelAuraPoint(inner, a1, radiusX, radiusY, driftX, centerY, baseZ)
                    };

                    emitQuad(consumer, matrix, quad, yaw, red, green, blue, alpha);
                    emitQuad(consumer, matrix,
                            new float[][]{quad[0], quad[3], quad[2], quad[1]},
                            yaw, red, green, blue, alpha);
                }
            }
        }
    }

    private static float[] angelAuraPoint(
            float radius,
            double angle,
            float radiusX,
            float radiusY,
            float driftX,
            float centerY,
            float baseZ
    ) {
        float x = driftX + (float) Math.cos(angle) * radiusX * radius;
        float y = centerY + (float) Math.sin(angle) * radiusY * radius;
        float z = baseZ - 0.045f * radius
                + (float) Math.sin(angle * 2.0) * 0.012f * radius;
        return new float[]{x, y, z};
    }

    private static void drawWingPair(
            VertexConsumer consumer,
            MatrixStack.Entry matrix,
            double yaw,
            float flap,
            float breathing,
            double seconds
    ) {
        for (int side : new int[]{-1, 1}) {
            float lift = flap * 0.055f;
            float pulse = 0.94f + 0.06f * (float) Math.sin(seconds * 1.45 + side);
            float shoulder = 1.34f + breathing * 0.012f;

            // Long flight feathers form the unmistakable swept angel-wing outline.
            // Draw the farthest feathers first so the shorter coverts overlap their roots.
            drawAngelFeather(consumer, matrix, yaw, side,
                    0.22f, shoulder, 0.30f, 1.98f + lift, 0.43f, 2.48f + lift,
                    0.145f, -0.205f, 0.82f, 0.88f, 0.96f, 0.78f * pulse, seconds, 0.2);
            drawAngelFeather(consumer, matrix, yaw, side,
                    0.23f, shoulder, 0.55f, 2.00f + lift, 0.82f, 2.43f + lift,
                    0.155f, -0.210f, 0.91f, 0.94f, 1.0f, 0.80f * pulse, seconds, 0.8);
            drawAngelFeather(consumer, matrix, yaw, side,
                    0.25f, shoulder, 0.83f, 1.91f + lift, 1.20f, 2.23f + lift,
                    0.165f, -0.215f, 0.96f, 0.97f, 1.0f, 0.82f * pulse, seconds, 1.4);
            drawAngelFeather(consumer, matrix, yaw, side,
                    0.28f, shoulder - 0.015f, 1.08f, 1.76f + lift * 0.8f, 1.54f, 1.94f + lift,
                    0.170f, -0.220f, 0.92f, 0.95f, 1.0f, 0.82f * pulse, seconds, 2.0);
            drawAngelFeather(consumer, matrix, yaw, side,
                    0.30f, shoulder - 0.025f, 1.22f, 1.52f + lift * 0.6f, 1.70f, 1.62f + lift,
                    0.175f, -0.225f, 0.88f, 0.92f, 0.99f, 0.80f * pulse, seconds, 2.6);
            drawAngelFeather(consumer, matrix, yaw, side,
                    0.30f, shoulder - 0.04f, 1.20f, 1.25f + lift * 0.4f, 1.66f, 1.28f + lift,
                    0.168f, -0.230f, 0.84f, 0.89f, 0.97f, 0.77f * pulse, seconds, 3.2);
            drawAngelFeather(consumer, matrix, yaw, side,
                    0.28f, shoulder - 0.07f, 1.04f, 0.99f, 1.48f, 0.98f - lift * 0.4f,
                    0.150f, -0.235f, 0.82f, 0.87f, 0.95f, 0.72f * pulse, seconds, 3.8);

            // Soft secondary feathers fill the inner wing without making it look bulky.
            drawAngelFeather(consumer, matrix, yaw, side,
                    0.18f, 1.31f, 0.36f, 1.73f, 0.60f, 1.91f + lift * 0.35f,
                    0.112f, -0.255f, 0.95f, 0.96f, 1.0f, 0.66f, seconds, 4.2);
            drawAngelFeather(consumer, matrix, yaw, side,
                    0.22f, 1.30f, 0.57f, 1.72f, 0.87f, 1.88f + lift * 0.30f,
                    0.118f, -0.260f, 0.96f, 0.97f, 1.0f, 0.70f, seconds, 4.8);
            drawAngelFeather(consumer, matrix, yaw, side,
                    0.27f, 1.28f, 0.78f, 1.61f, 1.12f, 1.76f + lift * 0.25f,
                    0.124f, -0.265f, 0.96f, 0.95f, 0.98f, 0.69f, seconds, 5.4);
            drawAngelFeather(consumer, matrix, yaw, side,
                    0.29f, 1.25f, 0.92f, 1.45f, 1.30f, 1.56f + lift * 0.2f,
                    0.120f, -0.270f, 0.93f, 0.94f, 0.98f, 0.66f, seconds, 6.0);

            // Short downy feathers create a soft transition from the back to the flight feathers.
            drawAngelFeather(consumer, matrix, yaw, side,
                    0.12f, 1.33f, 0.28f, 1.54f, 0.48f, 1.64f,
                    0.090f, -0.285f, 1.0f, 0.97f, 0.88f, 0.62f, seconds, 6.6);
            drawAngelFeather(consumer, matrix, yaw, side,
                    0.19f, 1.31f, 0.44f, 1.48f, 0.69f, 1.58f,
                    0.092f, -0.290f, 1.0f, 0.98f, 0.91f, 0.64f, seconds, 7.2);
            drawAngelFeather(consumer, matrix, yaw, side,
                    0.24f, 1.29f, 0.60f, 1.42f, 0.85f, 1.50f,
                    0.095f, -0.295f, 1.0f, 0.98f, 0.92f, 0.63f, seconds, 7.8);

            // A restrained warm rim and a few soft glints tie the feathers to the halo.
            drawCurve(consumer, matrix, yaw, side,
                    0.26f, 1.40f, 0.91f, 2.16f + lift, 1.50f, 1.92f + lift,
                    -0.315f, 0.009f, 1.0f, 0.86f, 0.58f, 0.34f, seconds, 0.4);
            drawWingSparkle(consumer, matrix, yaw, side * 0.72f, 2.02f + lift, -0.330f, 0.038f, 0.55f);
            drawWingSparkle(consumer, matrix, yaw, side * 1.30f, 1.69f + lift, -0.325f, 0.030f, 0.48f);
        }
    }

    /**
     * A layered feather: soft white silhouette, narrow vane, central rachis and
     * a few fine barbs. Every feather is individually tapered rather than a
     * single butterfly-shaped membrane.
     */
    private static void drawAngelFeather(
            VertexConsumer consumer,
            MatrixStack.Entry matrix,
            double yaw,
            int side,
            float x0, float y0,
            float cx, float cy,
            float x1, float y1,
            float width,
            float z,
            float red, float green, float blue, float alpha,
            double seconds,
            double phase
    ) {
        drawCrystalPetal(consumer, matrix, yaw, side,
                x0, y0, cx, cy, x1, y1,
                width, z, red, green, blue, alpha,
                (float) Math.sin(seconds * 0.55 + phase) * 0.35f,
                seconds, phase);

        // Central shaft catches a fine ivory highlight.
        drawCurve(consumer, matrix, yaw, side,
                x0, y0, cx, cy, x1, y1,
                z - 0.018f, 0.0045f,
                1.0f, 0.97f, 0.88f, alpha * 0.74f,
                seconds, phase);

        // Small paired barbs make the surface read as feathers, not leaves.
        for (int barb = 1; barb <= 3; barb++) {
            float t = 0.25f + barb * 0.17f;
            float inverse = 1.0f - t;
            float x = inverse * inverse * x0 + 2.0f * inverse * t * cx + t * t * x1;
            float y = inverse * inverse * y0 + 2.0f * inverse * t * cy + t * t * y1;
            float dx = 2.0f * inverse * (cx - x0) + 2.0f * t * (x1 - cx);
            float dy = 2.0f * inverse * (cy - y0) + 2.0f * t * (y1 - cy);
            float length = Math.max(0.0001f, (float) Math.sqrt(dx * dx + dy * dy));
            float nx = -dy / length;
            float ny = dx / length;
            float half = width * (float) Math.pow(Math.sin(Math.PI * t), 0.72) * 0.72f;

            for (int direction : new int[]{-1, 1}) {
                float ex = x + nx * half * direction;
                float ey = y + ny * half * direction;
                float mx = (x + ex) * 0.5f + dx / length * 0.018f;
                float my = (y + ey) * 0.5f + dy / length * 0.018f;
                drawCurve(consumer, matrix, yaw, side,
                        x, y, mx, my, ex, ey,
                        z - 0.020f, 0.0028f,
                        0.86f, 0.90f, 0.98f, alpha * 0.36f,
                        seconds, phase + barb * 0.11 + direction * 0.03);
            }
        }
    }

    /** Draws a tapered, curved crystal petal as a softly glowing layered mesh. */
    private static void drawCrystalPetal(
            VertexConsumer consumer,
            MatrixStack.Entry matrix,
            double yaw,
            int side,
            float x0, float y0,
            float cx, float cy,
            float x1, float y1,
            float width,
            float z,
            float red, float green, float blue, float alpha,
            float breathing,
            double seconds,
            double phase
    ) {
        drawPetalLayer(consumer, matrix, yaw, side, x0, y0, cx, cy, x1, y1,
                width * 1.38f, z + 0.012f, red, green, blue, alpha * 0.18f,
                breathing, seconds, phase);
        drawPetalLayer(consumer, matrix, yaw, side, x0, y0, cx, cy, x1, y1,
                width, z, red, green, blue, alpha,
                breathing, seconds, phase);
        drawPetalLayer(consumer, matrix, yaw, side, x0, y0, cx, cy, x1, y1,
                width * 0.075f, z - 0.012f, 0.92f, 0.98f, 1.0f, alpha * 0.82f,
                breathing, seconds, phase);
    }

    private static void drawPetalLayer(
            VertexConsumer consumer,
            MatrixStack.Entry matrix,
            double yaw,
            int side,
            float x0, float y0,
            float cx, float cy,
            float x1, float y1,
            float maxWidth,
            float z,
            float red, float green, float blue, float alpha,
            float breathing,
            double seconds,
            double phase
    ) {
        float previousLeftX = 0.0f;
        float previousLeftY = 0.0f;
        float previousRightX = 0.0f;
        float previousRightY = 0.0f;
        float previousZ = z;

        for (int i = 0; i <= PETAL_STEPS; i++) {
            float t = i / (float) PETAL_STEPS;
            float inverse = 1.0f - t;
            float x = inverse * inverse * x0 + 2.0f * inverse * t * cx + t * t * x1;
            float y = inverse * inverse * y0 + 2.0f * inverse * t * cy + t * t * y1;
            y += breathing * 0.018f * t + (float) Math.sin(seconds * 1.1 + phase + t * 2.0) * 0.008f;

            float dx = 2.0f * inverse * (cx - x0) + 2.0f * t * (x1 - cx);
            float dy = 2.0f * inverse * (cy - y0) + 2.0f * t * (y1 - cy);
            float length = Math.max(0.0001f, (float) Math.sqrt(dx * dx + dy * dy));
            float nx = -dy / length;
            float ny = dx / length;
            float envelope = (float) Math.pow(Math.sin(Math.PI * t), 0.72);
            float halfWidth = maxWidth * (0.055f + 0.945f * envelope);

            float leftX = x + nx * halfWidth;
            float leftY = y + ny * halfWidth;
            float rightX = x - nx * halfWidth;
            float rightY = y - ny * halfWidth;

            if (i > 0) {
                float fade = 0.26f + 0.74f * envelope;
                float a = alpha * fade;
                float[][] strip = {
                        {side * previousLeftX, previousLeftY, previousZ},
                        {side * leftX, leftY, z},
                        {side * rightX, rightY, z},
                        {side * previousRightX, previousRightY, previousZ}
                };
                emitQuad(consumer, matrix, strip, yaw, red, green, blue, a);
                emitQuad(consumer, matrix, new float[][]{strip[0], strip[3], strip[2], strip[1]},
                        yaw, red, green, blue, a * 0.88f);
            }

            previousLeftX = leftX;
            previousLeftY = leftY;
            previousRightX = rightX;
            previousRightY = rightY;
            previousZ = z;
        }
    }

    /** A thin animated curved ribbon used for veins and the non-combat wing streamers. */
    private static void drawCurve(
            VertexConsumer consumer,
            MatrixStack.Entry matrix,
            double yaw,
            int side,
            float x0, float y0,
            float cx, float cy,
            float x1, float y1,
            float z,
            float width,
            float red, float green, float blue, float alpha,
            double seconds,
            double phase
    ) {
        float oldLeftX = 0.0f;
        float oldLeftY = 0.0f;
        float oldRightX = 0.0f;
        float oldRightY = 0.0f;

        for (int i = 0; i <= PETAL_STEPS; i++) {
            float t = i / (float) PETAL_STEPS;
            float inverse = 1.0f - t;
            float x = inverse * inverse * x0 + 2.0f * inverse * t * cx + t * t * x1;
            float y = inverse * inverse * y0 + 2.0f * inverse * t * cy + t * t * y1;
            float wave = (float) Math.sin(seconds * 1.7 + phase + t * 4.0) * 0.018f;
            y += wave * t;

            float dx = 2.0f * inverse * (cx - x0) + 2.0f * t * (x1 - cx);
            float dy = 2.0f * inverse * (cy - y0) + 2.0f * t * (y1 - cy);
            float length = Math.max(0.0001f, (float) Math.sqrt(dx * dx + dy * dy));
            float nx = -dy / length;
            float ny = dx / length;
            float taper = (float) Math.pow(Math.sin(Math.PI * t), 0.55);
            float halfWidth = width * (0.08f + 0.92f * taper);
            float leftX = x + nx * halfWidth;
            float leftY = y + ny * halfWidth;
            float rightX = x - nx * halfWidth;
            float rightY = y - ny * halfWidth;

            if (i > 0) {
                float a = alpha * (0.20f + 0.80f * taper);
                float[][] strip = {
                        {side * oldLeftX, oldLeftY, z},
                        {side * leftX, leftY, z},
                        {side * rightX, rightY, z},
                        {side * oldRightX, oldRightY, z}
                };
                emitQuad(consumer, matrix, strip, yaw, red, green, blue, a);
                emitQuad(consumer, matrix, new float[][]{strip[0], strip[3], strip[2], strip[1]},
                        yaw, red, green, blue, a * 0.82f);
            }

            oldLeftX = leftX;
            oldLeftY = leftY;
            oldRightX = rightX;
            oldRightY = rightY;
        }
    }

    private static void drawWingSparkle(
            VertexConsumer consumer,
            MatrixStack.Entry matrix,
            double yaw,
            float x,
            float y,
            float z,
            float size,
            float alpha
    ) {
        float[][] vertical = {
                {x, y - size, z},
                {x + size * 0.18f, y, z},
                {x, y + size, z},
                {x - size * 0.18f, y, z}
        };
        float[][] horizontal = {
                {x - size * 0.60f, y, z - 0.002f},
                {x, y + size * 0.16f, z - 0.002f},
                {x + size * 0.60f, y, z - 0.002f},
                {x, y - size * 0.16f, z - 0.002f}
        };
        emitQuad(consumer, matrix, vertical, yaw, 0.94f, 0.99f, 1.0f, alpha);
        emitQuad(consumer, matrix, horizontal, yaw, 1.0f, 0.92f, 0.78f, alpha * 0.78f);
    }

    private static void drawHalo(
            VertexConsumer consumer,
            MatrixStack.Entry matrix,
            double yaw,
            float pulse,
            float bob,
            double seconds
    ) {
        // Raised well clear of the head, with a broader luminous outer ring.
        float y = 2.48f + bob;
        float rotation = (float) (seconds * 0.21);

        drawRing(consumer, matrix, yaw, y, 0.315f, 0.225f, rotation,
                1.0f, 0.62f, 0.16f, 0.045f * pulse);
        drawRing(consumer, matrix, yaw, y + 0.004f, 0.315f, 0.225f, rotation,
                1.0f, 0.76f, 0.28f, 0.16f * pulse);
        drawRing(consumer, matrix, yaw, y + 0.008f, 0.306f, 0.216f, rotation,
                1.0f, 0.88f, 0.50f, 0.72f * pulse);
        drawRing(consumer, matrix, yaw, y + 0.012f, 0.296f, 0.207f, rotation,
                1.0f, 0.99f, 0.82f, 0.94f * pulse);

        for (int i = 0; i < 8; i++) {
            double angle = i * (Math.PI * 2.0 / 8.0) + seconds * 0.31;
            float x = (float) Math.cos(angle) * 0.315f;
            float z = (float) Math.sin(angle) * 0.225f;
            drawHaloGlint(consumer, matrix, yaw, x, y + 0.018f, z,
                    0.022f * pulse, 0.95f * pulse);
        }

        // A tiny floating jewel above the ring makes the extra height intentional.
        drawWingSparkle(consumer, matrix, yaw, 0.0f, y + 0.095f, 0.0f, 0.055f, 0.72f * pulse);
    }

    private static void drawRing(
            VertexConsumer consumer,
            MatrixStack.Entry matrix,
            double yaw,
            float y,
            float radiusX,
            float radiusZ,
            float rotation,
            float red,
            float green,
            float blue,
            float alpha
    ) {
        float thickness = 0.004f + alpha * 0.020f;

        for (int i = 0; i < RING_SEGMENTS; i++) {
            double a0 = i * (Math.PI * 2.0 / RING_SEGMENTS) + rotation;
            double a1 = (i + 1) * (Math.PI * 2.0 / RING_SEGMENTS) + rotation;
            float cos0 = (float) Math.cos(a0);
            float sin0 = (float) Math.sin(a0);
            float cos1 = (float) Math.cos(a1);
            float sin1 = (float) Math.sin(a1);

            float[][] quad = {
                    {cos0 * (radiusX + thickness), y, sin0 * (radiusZ + thickness)},
                    {cos1 * (radiusX + thickness), y, sin1 * (radiusZ + thickness)},
                    {cos1 * (radiusX - thickness), y, sin1 * (radiusZ - thickness)},
                    {cos0 * (radiusX - thickness), y, sin0 * (radiusZ - thickness)}
            };
            emitQuad(consumer, matrix, quad, yaw, red, green, blue, alpha);
        }
    }

    private static void drawHaloGlint(
            VertexConsumer consumer,
            MatrixStack.Entry matrix,
            double yaw,
            float x,
            float y,
            float z,
            float size,
            float alpha
    ) {
        float[][] quad = {
                {x, y, z - size * 0.18f},
                {x + size * 0.16f, y, z},
                {x, y, z + size * 0.18f},
                {x - size * 0.16f, y, z}
        };
        emitQuad(consumer, matrix, quad, yaw, 1.0f, 0.98f, 0.85f, alpha);
    }

    private static void emitQuad(
            VertexConsumer consumer,
            MatrixStack.Entry matrix,
            float[][] quad,
            double yaw,
            float red,
            float green,
            float blue,
            float alpha
    ) {
        double cos = Math.cos(yaw);
        double sin = Math.sin(yaw);

        for (float[] point : quad) {
            float worldX = (float) (point[0] * cos - point[2] * sin);
            float worldZ = (float) (point[0] * sin + point[2] * cos);
            consumer.vertex(matrix, worldX, point[1], worldZ)
                    .color(red, green, blue, alpha);
        }
    }
}
