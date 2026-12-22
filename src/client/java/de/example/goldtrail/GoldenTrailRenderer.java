package de.example.goldtrail;

import de.example.goldtrail.GoldenTrailManager.SlashTrail;
import dev.you.shrink.ShrinkConfig;

import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderContext;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.RenderLayers;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.util.math.Vec3d;

import java.util.Iterator;

public final class GoldenTrailRenderer {

    private static final int SEGMENTS = 32;

    private GoldenTrailRenderer() {}

    public static void render(WorldRenderContext context) {
        MinecraftClient client = MinecraftClient.getInstance();

        if (!ShrinkConfig.goldenSwingTrailEnabled
                || client.player == null
                || client.world == null) {
            GoldenTrailManager.activeTrails().clear();
            return;
        }

        long now = System.nanoTime();
        Vec3d camera = context.gameRenderer().getCamera().getCameraPos();
        VertexConsumerProvider consumers = context.consumers();

        if (consumers == null) {
            return;
        }

        float intensity = clamp(ShrinkConfig.goldenTrailIntensity, 0.35F, 1.8F);
        Iterator<SlashTrail> iterator =
                GoldenTrailManager.activeTrails().iterator();

        while (iterator.hasNext()) {
            SlashTrail trail = iterator.next();
            long ageNanos = now - trail.startedAtNanos();

            if (ageNanos >= GoldenTrailManager.LIFETIME_NANOS) {
                iterator.remove();
                continue;
            }

            float age = ageNanos / (float) GoldenTrailManager.LIFETIME_NANOS;
            float rawReveal = clamp(
                    ageNanos / (float) GoldenTrailManager.DRAW_GROW_NANOS,
                    0.0F,
                    1.0F
            );
            float reveal = rawReveal * rawReveal * (3.0F - 2.0F * rawReveal);
            float fade = (float) Math.pow(1.0F - age, 1.55F);

            if (reveal <= 0.001F || fade <= 0.001F) {
                continue;
            }

            // Broad amber aura.
            drawArc(consumers, camera, trail, reveal,
                    10.0F * intensity, 255, 116, 22,
                    0.12F * intensity * fade);

            // Saturated molten-gold body.
            drawArc(consumers, camera, trail, reveal,
                    6.0F * intensity, 255, 166, 35,
                    0.30F * intensity * fade);

            // Warm gold transition into the white-hot center.
            drawArc(consumers, camera, trail, reveal,
                    3.1F * intensity, 255, 211, 105,
                    0.68F * fade);

            // Fine ivory core keeps the slash crisp instead of muddy.
            drawArc(consumers, camera, trail, reveal,
                    1.35F * intensity, 255, 248, 216,
                    0.94F * fade);

            drawSparkles(consumers, camera, trail, reveal, fade, intensity, now);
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
                consumers.getBuffer(RenderLayers.linesTranslucent());

        for (int i = 0; i < SEGMENTS; i++) {
            double progress0 = i / (double) SEGMENTS;
            double progress1 = (i + 1) / (double) SEGMENTS;
            double t0 = reveal * progress0;
            double t1 = reveal * progress1;

            // The newest end is brighter, giving the slash a tapered light tail.
            float taper = 0.28F + 0.72F
                    * (float) Math.pow((i + 1.0) / SEGMENTS, 1.35);
            float alpha = clamp(opacity * taper, 0.0F, 1.0F);

            emitVertex(vertices, trail.point(t0).subtract(camera),
                    width, red, green, blue, alpha);
            emitVertex(vertices, trail.point(t1).subtract(camera),
                    width, red, green, blue, alpha);
        }
    }

    private static void drawSparkles(
            VertexConsumerProvider consumers,
            Vec3d camera,
            SlashTrail trail,
            float reveal,
            float fade,
            float intensity,
            long now
    ) {
        VertexConsumer vertices =
                consumers.getBuffer(RenderLayers.linesTranslucent());

        for (int i = 0; i < 5; i++) {
            double progress = (i + 1) / 6.0;
            if (progress > reveal) {
                continue;
            }

            double pulse = 0.55 + 0.45
                    * Math.sin(now / 78_000_000.0 + i * 1.73);
            double radius = (0.018 + 0.026 * pulse)
                    * trail.size() * intensity;

            Vec3d center = trail.point(progress).subtract(camera);
            Vec3d right = trail.right().multiply(radius);
            Vec3d up = trail.up().multiply(radius * 1.18);

            float alpha = clamp((float) (0.48 * pulse * fade), 0.0F, 1.0F);

            // Tiny four-point star glints that shimmer along the arc.
            emitVertex(vertices, center.subtract(right), 1.35F,
                    255, 248, 215, alpha);
            emitVertex(vertices, center.add(right), 1.35F,
                    255, 248, 215, alpha);
            emitVertex(vertices, center.subtract(up), 1.15F,
                    255, 226, 151, alpha * 0.88F);
            emitVertex(vertices, center.add(up), 1.15F,
                    255, 226, 151, alpha * 0.88F);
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

    private static float clamp(float value, float min, float max) {
        return Math.max(min, Math.min(max, value));
    }
}
