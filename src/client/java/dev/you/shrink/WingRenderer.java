package dev.you.shrink;

import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderContext;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.render.RenderLayers;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.math.Vec3d;

/** Rebuilt angel cosmetic with curved feather layers and an elliptical gold halo. */
public final class WingRenderer {
    private static final int FEATHER_STEPS = 12;
    private static final int RING_SEGMENTS = 128;

    private WingRenderer() {
    }

    public static void render(WorldRenderContext context) {
        MinecraftClient client = MinecraftClient.getInstance();
        ClientPlayerEntity player = client.player;

        if (client.world == null || player == null || player.isInvisible()
                || (!ShrinkConfig.wingsEnabled && !ShrinkConfig.haloEnabled)) {
            return;
        }

        boolean firstPerson = client.options.getPerspective().isFirstPerson();
        if (firstPerson && ShrinkConfig.hideWingsInFirstPerson) {
            return;
        }

        long now = System.nanoTime();
        double seconds = now / 1_000_000_000.0;
        float flap = (float) Math.sin(seconds * Math.PI * 2.0 * 0.86);
        float haloPulse = 0.92f + 0.08f * (float) Math.sin(seconds * Math.PI * 2.0 * 0.42);
        float haloBob = (float) Math.sin(seconds * Math.PI * 2.0 * 0.31) * 0.020f;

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
            drawWingPair(consumer, matrices.peek(), yaw, flap, seconds);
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
            double seconds
    ) {
        for (int side : new int[]{-1, 1}) {
            drawWingMembrane(consumer, matrix, yaw, side, flap);

            // Long outer flight feathers form the scalloped outside edge.
            for (int i = 0; i < 10; i++) {
                float fan = i / 9.0f;
                float rootX = side * (0.145f + fan * 0.025f);
                float rootY = 1.34f - fan * 0.035f;
                float rootZ = -0.19f - fan * 0.008f;

                float tipX = side * (0.52f + fan * 0.82f);
                float tipY = 1.82f - fan * 0.74f + flap * (0.045f + fan * 0.12f);
                float tipZ = rootZ - 0.055f - fan * 0.018f;

                float controlX = (rootX + tipX) * 0.48f;
                float controlY = rootY + (tipY - rootY) * 0.62f + 0.15f;
                float controlZ = rootZ - 0.065f;

                float width = 0.092f - fan * 0.016f;
                float featherAlpha = 0.76f - fan * 0.12f;

                drawFeather(consumer, matrix, yaw,
                        rootX, rootY, rootZ,
                        controlX, controlY, controlZ,
                        tipX, tipY, tipZ,
                        width * 1.35f,
                        0.63f, 0.77f, 0.96f, featherAlpha * 0.14f);
                drawFeather(consumer, matrix, yaw,
                        rootX, rootY, rootZ - 0.004f,
                        controlX, controlY, controlZ - 0.004f,
                        tipX, tipY, tipZ - 0.004f,
                        width,
                        0.93f, 0.97f, 1.0f, featherAlpha);
                drawFeather(consumer, matrix, yaw,
                        rootX, rootY, rootZ - 0.010f,
                        controlX, controlY, controlZ - 0.010f,
                        tipX, tipY, tipZ - 0.010f,
                        width * 0.19f,
                        1.0f, 1.0f, 1.0f, featherAlpha * 0.78f);
            }

            // Shorter overlapping coverts fill the inner half and hide hard joins.
            for (int i = 0; i < 9; i++) {
                float fan = i / 8.0f;
                float rootX = side * (0.12f + fan * 0.12f);
                float rootY = 1.31f - fan * 0.045f;
                float tipX = side * (0.36f + fan * 0.56f);
                float tipY = 1.52f - fan * 0.31f + flap * 0.045f;
                float rootZ = -0.225f - fan * 0.01f;
                float tipZ = rootZ - 0.025f;

                drawFeather(consumer, matrix, yaw,
                        rootX, rootY, rootZ,
                        (rootX + tipX) * 0.5f,
                        rootY + (tipY - rootY) * 0.60f + 0.09f,
                        rootZ - 0.015f,
                        tipX, tipY, tipZ,
                        0.072f - fan * 0.010f,
                        0.92f, 0.97f, 1.0f, 0.54f);
            }

            drawQuill(consumer, matrix, yaw, side, flap, seconds);
        }
    }

    private static void drawWingMembrane(
            VertexConsumer consumer,
            MatrixStack.Entry matrix,
            double yaw,
            int side,
            float flap
    ) {
        float[][] quad = {
                {side * 0.10f, 1.33f, -0.18f},
                {side * 0.49f, 1.74f + flap * 0.035f, -0.245f},
                {side * 1.18f, 1.05f + flap * 0.12f, -0.27f},
                {side * 0.57f, 0.92f + flap * 0.045f, -0.21f}
        };
        emitQuad(consumer, matrix, quad, yaw, 0.77f, 0.86f, 0.98f, 0.085f);
        float[][] reverse = {quad[0], quad[3], quad[2], quad[1]};
        emitQuad(consumer, matrix, reverse, yaw, 0.77f, 0.86f, 0.98f, 0.05f);
    }

    /** Curved tapered feather made from short quad strips along a quadratic Bezier centreline. */
    private static void drawFeather(
            VertexConsumer consumer,
            MatrixStack.Entry matrix,
            double yaw,
            float x0, float y0, float z0,
            float cx, float cy, float cz,
            float x1, float y1, float z1,
            float maxWidth,
            float red, float green, float blue, float alpha
    ) {
        float lastLeftX = 0.0f;
        float lastLeftY = 0.0f;
        float lastLeftZ = 0.0f;
        float lastRightX = 0.0f;
        float lastRightY = 0.0f;
        float lastRightZ = 0.0f;

        for (int step = 0; step <= FEATHER_STEPS; step++) {
            float t = step / (float) FEATHER_STEPS;
            float oneMinus = 1.0f - t;

            float x = oneMinus * oneMinus * x0 + 2.0f * oneMinus * t * cx + t * t * x1;
            float y = oneMinus * oneMinus * y0 + 2.0f * oneMinus * t * cy + t * t * y1;
            float z = oneMinus * oneMinus * z0 + 2.0f * oneMinus * t * cz + t * t * z1;

            float tangentX = 2.0f * oneMinus * (cx - x0) + 2.0f * t * (x1 - cx);
            float tangentY = 2.0f * oneMinus * (cy - y0) + 2.0f * t * (y1 - cy);
            float tangentLength = Math.max(0.0001f,
                    (float) Math.sqrt(tangentX * tangentX + tangentY * tangentY));
            float normalX = -tangentY / tangentLength;
            float normalY = tangentX / tangentLength;

            float envelope = (float) Math.pow(Math.sin(Math.PI * t), 0.62);
            float width = maxWidth * (0.035f + 0.965f * envelope) * (0.82f + 0.18f * t);

            float leftX = x + normalX * width;
            float leftY = y + normalY * width;
            float rightX = x - normalX * width;
            float rightY = y - normalY * width;

            if (step > 0) {
                float fade = Math.max(0.06f, (float) Math.sin(Math.PI * (t - 0.5f / FEATHER_STEPS)));
                float a = alpha * fade;
                float[][] strip = {
                        {lastLeftX, lastLeftY, lastLeftZ},
                        {leftX, leftY, z},
                        {rightX, rightY, z},
                        {lastRightX, lastRightY, lastRightZ}
                };
                emitQuad(consumer, matrix, strip, yaw, red, green, blue, a);
                float[][] reverse = {strip[0], strip[3], strip[2], strip[1]};
                emitQuad(consumer, matrix, reverse, yaw, red, green, blue, a * 0.82f);
            }

            lastLeftX = leftX;
            lastLeftY = leftY;
            lastLeftZ = z;
            lastRightX = rightX;
            lastRightY = rightY;
            lastRightZ = z;
        }
    }

    private static void drawQuill(
            VertexConsumer consumer,
            MatrixStack.Entry matrix,
            double yaw,
            int side,
            float flap,
            double seconds
    ) {
        for (int i = 0; i < 8; i++) {
            float t0 = i / 8.0f;
            float t1 = (i + 1.0f) / 8.0f;
            float x0 = side * (0.16f + t0 * 0.73f);
            float x1 = side * (0.16f + t1 * 0.73f);
            float y0 = 1.36f + (float) Math.sin(t0 * Math.PI) * 0.12f + flap * (0.03f + t0 * 0.05f);
            float y1 = 1.36f + (float) Math.sin(t1 * Math.PI) * 0.12f + flap * (0.03f + t1 * 0.05f);
            float z = -0.255f - (float) Math.sin(seconds * 0.7 + t0 * 2.0) * 0.002f;
            float width = 0.0065f * (1.0f - t0 * 0.45f);
            float[][] quad = {
                    {x0, y0 - width, z},
                    {x1, y1 - width, z},
                    {x1, y1 + width, z},
                    {x0, y0 + width, z}
            };
            emitQuad(consumer, matrix, quad, yaw, 1.0f, 0.91f, 0.68f, 0.55f);
        }
    }

    private static void drawHalo(
            VertexConsumer consumer,
            MatrixStack.Entry matrix,
            double yaw,
            float pulse,
            float bob,
            double seconds
    ) {
        float y = 2.08f + bob;
        float rotation = (float) (seconds * 0.16);

        drawRing(consumer, matrix, yaw, y, 0.285f, 0.205f, rotation,
                1.0f, 0.72f, 0.25f, 0.030f * pulse);
        drawRing(consumer, matrix, yaw, y + 0.003f, 0.285f, 0.205f, rotation,
                1.0f, 0.78f, 0.34f, 0.095f * pulse);
        drawRing(consumer, matrix, yaw, y + 0.006f, 0.285f, 0.205f, rotation,
                1.0f, 0.88f, 0.54f, 0.58f * pulse);
        drawRing(consumer, matrix, yaw, y + 0.009f, 0.276f, 0.196f, rotation,
                1.0f, 0.98f, 0.79f, 0.88f * pulse);

        for (int i = 0; i < 6; i++) {
            double angle = i * (Math.PI * 2.0 / 6.0) + seconds * 0.23;
            float x = (float) Math.cos(angle) * 0.285f;
            float z = (float) Math.sin(angle) * 0.205f;
            drawHaloGlint(consumer, matrix, yaw, x, y + 0.013f, z,
                    0.026f * pulse, 0.98f * pulse);
        }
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
        float thickness = 0.0035f + alpha * 0.018f;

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
