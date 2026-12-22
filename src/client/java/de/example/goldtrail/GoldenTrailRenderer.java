package de.example.goldtrail;

import de.example.goldtrail.GoldenTrailManager.SlashTrail;

import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderContext;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.RenderLayers;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.util.math.Vec3d;

import java.util.Iterator;

public final class GoldenTrailRenderer {

    private static final int SEGMENTS = 24;

    private GoldenTrailRenderer() {}

    public static void render(WorldRenderContext context) {

        MinecraftClient client =
                MinecraftClient.getInstance();

        if (client.player == null || client.world == null) {
            GoldenTrailManager.activeTrails().clear();
            return;
        }

        long now = System.nanoTime();

        Vec3d camera =
                client.gameRenderer.getCamera().getPos();

        VertexConsumerProvider consumers =
                context.consumers();

        Iterator<SlashTrail> iterator =
                GoldenTrailManager.activeTrails().iterator();

        while (iterator.hasNext()) {

            SlashTrail trail = iterator.next();

            long ageNanos =
                    now - trail.startedAtNanos();

            if (ageNanos >=
                    GoldenTrailManager.LIFETIME_NANOS) {

                iterator.remove();
                continue;
            }

            float age = ageNanos /
                    (float) GoldenTrailManager.LIFETIME_NANOS;

            float reveal = clamp(
                    ageNanos /
                    (float) GoldenTrailManager.DRAW_GROW_NANOS,
                    0.0F,
                    1.0F
            );

            float fade = (float)
                    Math.pow(1.0F - age, 1.25);

            if (reveal <= 0.001F || fade <= 0.001F) {
                continue;
            }

            // Äußerer goldener Glow
            drawArc(consumers, camera, trail,
                    reveal, 7.0F,
                    255, 142, 30,
                    0.22F * fade);

            // Goldener Hauptkörper
            drawArc(consumers, camera, trail,
                    reveal, 3.2F,
                    255, 190, 48,
                    0.76F * fade);

            // Heller Kern
            drawArc(consumers, camera, trail,
                    reveal, 1.25F,
                    255, 245, 196,
                    0.98F * fade);
        }
    }

    private static void drawArc(
            VertexConsumerProvider consumers,
            Vec3d camera,
            SlashTrail trail,
            float reveal,
            float width,
            int red,
            int green,
            int blue,
            float opacity
    ) {

        VertexConsumer vertices =
                consumers.getBuffer(
                        RenderLayers.linesTranslucent()
                );

        float alpha = clamp(opacity, 0.0F, 1.0F);

        for (int i = 0; i < SEGMENTS; i++) {

            double t0 =
                    reveal * i / (double) SEGMENTS;

            double t1 =
                    reveal * (i + 1) / (double) SEGMENTS;

            emitVertex(vertices,
                    trail.point(t0).subtract(camera),
                    width, red, green, blue, alpha);

            emitVertex(vertices,
                    trail.point(t1).subtract(camera),
                    width, red, green, blue, alpha);
        }
    }

    private static void emitVertex(
            VertexConsumer vertices,
            Vec3d position,
            float width,
            int red,
            int green,
            int blue,
            float alpha
    ) {

        vertices.vertex(
                (float) position.x,
                (float) position.y,
                (float) position.z
        )
        .color(
                red / 255.0F,
                green / 255.0F,
                blue / 255.0F,
                alpha
        )
        .lineWidth(width)
        .normal(0.0F, 1.0F, 0.0F);
    }

    private static float clamp(
            float value, float min, float max) {

        return Math.max(min, Math.min(max, value));
    }
}
