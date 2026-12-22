package dev.you.shrink;

import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderContext;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.render.RenderLayers;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.math.Vec3d;

/**
 * Client-side angel appearance for the local player.
 *
 * The wings are made from overlapping feather-shaped quads; the halo is a
 * layered gold ring with translucent glow bands. No textures or particles.
 */
public final class WingRenderer {
    private static final int FEATHER_COUNT = 10;
    private static final int RING_SEGMENTS = 64;

    private WingRenderer() {
    }

    public static void render(WorldRenderContext context) {
        MinecraftClient client = MinecraftClient.getInstance();
        ClientPlayerEntity player = client.player;

        if (client.world == null || player == null || player.isInvisible()
                || (!ShrinkConfig.wingsEnabled && !ShrinkConfig.haloEnabled)) {
            return;
        }

        long now = System.nanoTime();
        double seconds = now / 1_000_000_000.0;
        float pulse = 0.86f + 0.14f * (float) Math.sin(seconds * Math.PI * 2.0 * 0.72);
        float haloBob = (float) Math.sin(seconds * Math.PI * 2.0 * 0.55) * 0.018f;

        // PRÜFEN: Perspective.isFirstPerson() is the Yarn 1.21.11 check used
        // to hide the back-mounted wings while the local camera is in first person.
        boolean firstPerson = client.options.getPerspective().isFirstPerson();

        Vec3d cameraPos = context.gameRenderer().getCamera().getCameraPos();
        Vec3d playerPos = player.getLerpedPos(1.0f);
        double yaw = Math.toRadians(player.getYaw());

        MatrixStack matrices = context.matrices();
        VertexConsumer consumer = context.consumers().getBuffer(
                RenderLayers.debugQuads()
        );

        matrices.push();
        matrices.translate(
                playerPos.x - cameraPos.x,
                playerPos.y - cameraPos.y,
                playerPos.z - cameraPos.z
        );

        // Hide the complete angel accessory in first person so no feather or halo
        // can enter the player's view while looking down or turning quickly.
        if (firstPerson && ShrinkConfig.hideWingsInFirstPerson) {
            matrices.pop();
            return;
        }

        float flap = (float) Math.sin(seconds * Math.PI * 2.0 * 1.5);
        if (ShrinkConfig.wingsEnabled) {
            matrices.push();
            float wingScale = ShrinkConfig.wingScale;
            matrices.scale(wingScale, wingScale, wingScale);
            drawWingPair(consumer, matrices.peek(), yaw, flap);
            drawWingStreamers(consumer, matrices.peek(), yaw, seconds, flap);
            matrices.pop();
        }
        if (ShrinkConfig.haloEnabled) {
            drawHalo(consumer, matrices.peek(), yaw, pulse, haloBob);
        }

        matrices.pop();
    }

    private static void drawWingPair(
            VertexConsumer consumer,
            MatrixStack.Entry matrix,
            double yaw,
            float flap
    ) {
        for (int side : new int[]{-1, 1}) {
            for (int i = 0; i < FEATHER_COUNT; i++) {
                float fan = i / (float) (FEATHER_COUNT - 1);

                float rootX = side * (0.085f + fan * 0.145f);
                float rootY = 1.30f - fan * 0.040f;
                float tipX = side * (0.40f + fan * 0.52f);
                float tipY = 1.62f - fan * 0.47f + flap * (0.035f + fan * 0.11f);
                float rootZ = -0.16f - fan * 0.018f;
                float tipZ = rootZ - 0.045f;

                float width = 0.080f - fan * 0.019f;
                float tipWidth = 0.010f + (1.0f - fan) * 0.012f;
                float alpha = 0.39f - fan * 0.07f;

                // Cool shadow beneath each feather separates overlapping layers.
                drawFeather(
                        consumer, matrix, yaw,
                        rootX, rootY, rootZ + 0.006f,
                        tipX, tipY, tipZ + 0.006f,
                        width * 1.16f, tipWidth * 1.24f,
                        0.64f, 0.77f, 0.94f, alpha * 0.17f
                );

                // Main pearl-white feather with a faint blue edge.
                drawFeather(
                        consumer, matrix, yaw,
                        rootX, rootY, rootZ,
                        tipX, tipY, tipZ,
                        width, tipWidth,
                        0.88f, 0.94f, 1.0f, alpha
                );

                // Fine central vane, narrow enough to read as a highlight, not a stripe.
                drawFeather(
                        consumer, matrix, yaw,
                        rootX + side * 0.004f, rootY + 0.004f, rootZ - 0.004f,
                        tipX, tipY, tipZ - 0.004f,
                        width * 0.15f, tipWidth * 0.12f,
                        1.0f, 1.0f, 1.0f, alpha * 0.64f
                );
            }

            // Short inner coverts overlap the long feathers and soften the wing root.
            for (int i = 0; i < 5; i++) {
                float fan = i / 4.0f;
                drawFeather(
                        consumer, matrix, yaw,
                        side * (0.10f + fan * 0.045f),
                        1.32f - fan * 0.035f,
                        -0.17f,
                        side * (0.33f + fan * 0.10f),
                        1.48f - fan * 0.08f + flap * 0.055f,
                        -0.18f,
                        0.052f, 0.010f,
                        0.98f, 0.99f, 1.0f, 0.36f
                );
            }
        }
    }

    /**
     * Slow wing-tip streamers provide a separate ambient magic trail. They are
     * always tied to the angel wings and never to an attack input.
     */
    private static void drawWingStreamers(
            VertexConsumer consumer,
            MatrixStack.Entry matrix,
            double yaw,
            double seconds,
            float flap
    ) {
        final int segments = 18;

        for (int side : new int[]{-1, 1}) {
            for (int i = 0; i < segments; i++) {
                float t0 = i / (float) segments;
                float t1 = (i + 1.0f) / segments;

                float wave0 = (float) Math.sin(seconds * 1.15 + t0 * 4.4 + side * 1.7);
                float wave1 = (float) Math.sin(seconds * 1.15 + t1 * 4.4 + side * 1.7);

                float x0 = side * (0.78f + t0 * 0.16f);
                float x1 = side * (0.78f + t1 * 0.16f);
                float y0 = 1.26f - t0 * 0.38f + flap * 0.045f + wave0 * 0.045f;
                float y1 = 1.26f - t1 * 0.38f + flap * 0.045f + wave1 * 0.045f;
                float z0 = -0.22f - t0 * 0.32f + wave0 * 0.025f;
                float z1 = -0.22f - t1 * 0.32f + wave1 * 0.025f;

                float dx = x1 - x0;
                float dy = y1 - y0;
                float length = Math.max(0.0001f, (float) Math.sqrt(dx * dx + dy * dy));
                float nx = -dy / length;
                float ny = dx / length;

                float fade0 = (float) Math.pow(1.0f - t0, 1.25);
                float fade1 = (float) Math.pow(1.0f - t1, 1.25);
                float width0 = 0.018f * fade0;
                float width1 = 0.018f * fade1;

                drawStreamerBand(consumer, matrix, yaw,
                        x0, y0, z0, x1, y1, z1, nx, ny,
                        width0 * 3.0f, width1 * 3.0f,
                        1.0f, 0.68f, 0.25f, 0.035f * fade0);
                drawStreamerBand(consumer, matrix, yaw,
                        x0, y0, z0, x1, y1, z1, nx, ny,
                        width0 * 1.55f, width1 * 1.55f,
                        1.0f, 0.84f, 0.52f, 0.085f * fade0);
                drawStreamerBand(consumer, matrix, yaw,
                        x0, y0, z0, x1, y1, z1, nx, ny,
                        width0 * 0.38f, width1 * 0.38f,
                        1.0f, 0.98f, 0.86f, 0.16f * fade0);
            }
        }
    }

    private static void drawStreamerBand(
            VertexConsumer consumer,
            MatrixStack.Entry matrix,
            double yaw,
            float x0, float y0, float z0,
            float x1, float y1, float z1,
            float nx, float ny,
            float width0, float width1,
            float red, float green, float blue, float alpha
    ) {
        float[][] quad = {
                {x0 + nx * width0, y0 + ny * width0, z0},
                {x1 + nx * width1, y1 + ny * width1, z1},
                {x1 - nx * width1, y1 - ny * width1, z1},
                {x0 - nx * width0, y0 - ny * width0, z0}
        };
        emitLocalQuad(consumer, matrix, quad, yaw, red, green, blue, alpha);
    }

    private static void drawFeather(
            VertexConsumer consumer,
            MatrixStack.Entry matrix,
            double yaw,
            float rootX,
            float rootY,
            float rootZ,
            float tipX,
            float tipY,
            float tipZ,
            float baseWidth,
            float tipWidth,
            float red,
            float green,
            float blue,
            float alpha
    ) {
        float dx = tipX - rootX;
        float dy = tipY - rootY;
        float length = (float) Math.sqrt(dx * dx + dy * dy);
        if (length < 0.0001f) {
            return;
        }

        float normalX = -dy / length;
        float normalY = dx / length;

        float[][] quad = {
                {rootX + normalX * baseWidth, rootY + normalY * baseWidth, rootZ},
                {tipX + normalX * tipWidth, tipY + normalY * tipWidth, tipZ},
                {tipX - normalX * tipWidth, tipY - normalY * tipWidth, tipZ},
                {rootX - normalX * baseWidth, rootY - normalY * baseWidth, rootZ}
        };

        emitLocalQuad(consumer, matrix, quad, yaw,
                red, green, blue, alpha);

        // Render a reverse-facing copy so the feather remains visible from the front view too.
        float[][] reverse = {
                quad[0], quad[3], quad[2], quad[1]
        };
        emitLocalQuad(consumer, matrix, reverse, yaw,
                red, green, blue, alpha * 0.72f);
    }

    private static void drawHalo(
            VertexConsumer consumer,
            MatrixStack.Entry matrix,
            double yaw,
            float pulse,
            float bob
    ) {
        float centerY = 1.99f + bob;

        // Wide outer glow and a tighter middle glow, followed by two crisp gold bands.
        drawRing(consumer, matrix, yaw, centerY,
                0.232f, 0.105f, 1.0f, 0.78f, 0.28f, 0.055f * pulse);
        drawRing(consumer, matrix, yaw, centerY + 0.002f,
                0.232f, 0.060f, 1.0f, 0.84f, 0.38f, 0.13f * pulse);
        drawRing(consumer, matrix, yaw, centerY + 0.004f,
                0.232f, 0.022f, 1.0f, 0.79f, 0.24f, 0.86f * pulse);
        drawRing(consumer, matrix, yaw, centerY + 0.007f,
                0.232f, 0.007f, 1.0f, 0.98f, 0.68f, 0.92f * pulse);
    }

    private static void drawRing(
            VertexConsumer consumer,
            MatrixStack.Entry matrix,
            double yaw,
            float centerY,
            float radius,
            float halfWidth,
            float red,
            float green,
            float blue,
            float alpha
    ) {
        for (int i = 0; i < RING_SEGMENTS; i++) {
            double a0 = i * (Math.PI * 2.0 / RING_SEGMENTS);
            double a1 = (i + 1) * (Math.PI * 2.0 / RING_SEGMENTS);

            float inner = radius - halfWidth;
            float outer = radius + halfWidth;
            float[][] quad = {
                    {(float) Math.cos(a0) * outer, centerY, (float) Math.sin(a0) * outer},
                    {(float) Math.cos(a1) * outer, centerY, (float) Math.sin(a1) * outer},
                    {(float) Math.cos(a1) * inner, centerY, (float) Math.sin(a1) * inner},
                    {(float) Math.cos(a0) * inner, centerY, (float) Math.sin(a0) * inner}
            };

            emitLocalQuad(consumer, matrix, quad, yaw,
                    red, green, blue, alpha);
        }
    }

    private static void emitLocalQuad(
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
