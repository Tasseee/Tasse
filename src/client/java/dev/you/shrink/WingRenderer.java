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

        Vec3d cameraPos = context.gameRenderer().getCamera().getCameraPos();
        Vec3d playerPos = player.getLerpedPos(1.0f);
        double yaw = Math.toRadians(player.getYaw());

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
            drawWingPair(consumer, matrices.peek(), yaw, flap, breathing, seconds);
            matrices.pop();
        }

        if (ShrinkConfig.haloEnabled) {
            drawHalo(consumer, matrices.peek(), yaw, haloPulse, haloBob, seconds);
        }

        matrices.pop();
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
            float lift = flap * 0.075f;
            float pulse = 0.92f + 0.08f * (float) Math.sin(seconds * 1.6 + side);

            // Upper crown: broad, swept crystal petal.
            drawCrystalPetal(consumer, matrix, yaw, side,
                    0.13f, 1.34f,
                    0.54f, 2.22f + lift,
                    1.16f, 2.02f + lift,
                    0.305f, -0.245f,
                    0.32f, 0.78f, 1.0f, 0.52f * pulse,
                    breathing, seconds, 0.2);

            // Outer lobe gives the silhouette a sharp butterfly-like sweep.
            drawCrystalPetal(consumer, matrix, yaw, side,
                    0.26f, 1.30f,
                    1.06f, 1.92f + lift * 0.55f,
                    1.56f, 1.48f + lift,
                    0.255f, -0.255f,
                    0.62f, 0.49f, 1.0f, 0.43f * pulse,
                    breathing, seconds, 1.4);

            // Lower lobe curves down and out instead of repeating feather shapes.
            drawCrystalPetal(consumer, matrix, yaw, side,
                    0.22f, 1.25f,
                    0.91f, 0.91f - lift * 0.35f,
                    1.33f, 0.58f - lift,
                    0.285f, -0.225f,
                    0.43f, 0.66f, 1.0f, 0.40f * pulse,
                    breathing, seconds, 2.7);

            // Small inner lobe creates a layered stained-glass transition at the shoulder.
            drawCrystalPetal(consumer, matrix, yaw, side,
                    0.12f, 1.29f,
                    0.47f, 1.05f - lift * 0.2f,
                    0.72f, 0.83f - lift * 0.45f,
                    0.165f, -0.292f,
                    0.45f, 0.96f, 0.94f, 0.48f,
                    breathing, seconds, 3.8);

            // Bright curved veins trace the crystal structure.
            drawCurve(consumer, matrix, yaw, side,
                    0.14f, 1.32f, 0.48f, 1.86f + lift, 1.13f, 2.02f + lift,
                    -0.315f, 0.010f, 0.85f, 0.98f, 1.0f, 0.76f, seconds, 0.5);
            drawCurve(consumer, matrix, yaw, side,
                    0.20f, 1.28f, 0.90f, 1.46f, 1.49f, 1.49f + lift,
                    -0.322f, 0.008f, 0.94f, 0.78f, 1.0f, 0.62f, seconds, 2.0);
            drawCurve(consumer, matrix, yaw, side,
                    0.22f, 1.22f, 0.85f, 0.94f, 1.28f, 0.62f - lift,
                    -0.300f, 0.009f, 0.64f, 0.91f, 1.0f, 0.68f, seconds, 3.1);

            // Fine luminous streamers drift from the wing tips continuously.
            drawCurve(consumer, matrix, yaw, side,
                    1.22f, 1.78f + lift, 1.82f, 1.88f + (float) Math.sin(seconds * 0.8 + side) * 0.12f,
                    2.02f, 1.36f + (float) Math.sin(seconds * 0.7 + side) * 0.10f,
                    -0.205f, 0.018f, 0.42f, 0.86f, 1.0f, 0.34f, seconds, 0.8 + side);
            drawCurve(consumer, matrix, yaw, side,
                    1.27f, 1.02f - lift * 0.4f, 1.68f, 0.88f,
                    1.92f, 0.70f + (float) Math.sin(seconds * 0.65 + side * 2.0) * 0.09f,
                    -0.190f, 0.012f, 0.70f, 0.58f, 1.0f, 0.29f, seconds, 2.3 + side);

            // Tiny four-point crystal glints on the wing surface.
            drawWingSparkle(consumer, matrix, yaw, side * 0.83f, 1.82f + lift, -0.345f, 0.052f, 0.78f);
            drawWingSparkle(consumer, matrix, yaw, side * 1.28f, 1.42f + lift, -0.328f, 0.039f, 0.66f);
            drawWingSparkle(consumer, matrix, yaw, side * 0.87f, 0.91f - lift, -0.315f, 0.045f, 0.72f);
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
