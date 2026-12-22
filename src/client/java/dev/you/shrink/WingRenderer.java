package dev.you.shrink;

import dev.you.shrink.mixin.RenderLayersAccessor;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderContext;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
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
    private static final int FEATHER_COUNT = 8;
    private static final int RING_SEGMENTS = 48;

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
                RenderLayersAccessor.shrink$getDebugFilledBox()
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

                float rootX = side * (0.105f + fan * 0.145f);
                float rootY = 1.31f - fan * 0.045f;
                float tipX = side * (0.40f + fan * 0.48f);
                float tipY = 1.57f - fan * 0.42f + flap * (0.035f + fan * 0.105f);
                float rootZ = -0.145f - fan * 0.022f;
                float tipZ = rootZ - 0.035f;

                float width = 0.074f - fan * 0.017f;
                float tipWidth = 0.012f + (1.0f - fan) * 0.009f;
                float alpha = 0.48f - fan * 0.10f;

                drawFeather(
                        consumer, matrix, yaw,
                        rootX, rootY, rootZ,
                        tipX, tipY, tipZ,
                        width, tipWidth,
                        0.91f, 0.96f, 1.0f, alpha
                );

                // A narrower luminous spine gives each feather a soft silk-like highlight.
                drawFeather(
                        consumer, matrix, yaw,
                        rootX + side * 0.006f, rootY + 0.006f, rootZ + 0.004f,
                        tipX, tipY, tipZ + 0.004f,
                        width * 0.20f, tipWidth * 0.18f,
                        1.0f, 1.0f, 1.0f, alpha * 0.70f
                );
            }

            // Short inner coverts overlap the long feathers and soften the wing root.
            for (int i = 0; i < 4; i++) {
                float fan = i / 3.0f;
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
