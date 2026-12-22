package dev.you.shrink;

import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderContext;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import net.minecraft.client.render.RenderLayers;
import net.minecraft.client.render.VertexConsumer;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Random;

/**
 * A small client-side constellation of golden, camera-facing stars.
 *
 * Stars float upward and orbit along small ellipses. Each has a short,
 * 13-segment ribbon tail. The effect only places stars in loaded chunks and
 * avoids solid blocks. It does not create Minecraft particles or alter the
 * world.
 */
public final class WorldSparks {
    private static final int MAX_STARS = 35;
    private static final int TRAIL_SEGMENTS = 13;
    private static final double TRAIL_SECONDS = 0.78;
    private static final double MAX_RADIUS = 32.0;
    private static final double TOP_OFFSET = 17.0;
    private static final long MAX_LIFETIME_NANOS = 95_000_000_000L;

    private static final Random RANDOM = new Random();
    private static final List<Star> STARS = new ArrayList<>(MAX_STARS);

    private static ClientWorld trackedWorld;

    private WorldSparks() {
    }

    /**
     * Called from ShrinkClient's existing END_MAIN callback.
     * Fabric API 0.141.1+1.21.11 exposes END_MAIN rather than AFTER_TRANSLUCENT.
     */
    public static void render(WorldRenderContext context) {
        MinecraftClient client = MinecraftClient.getInstance();

        if (client.world == null || client.player == null || !ShrinkConfig.worldSparksEnabled) {
            clear();
            return;
        }

        ClientWorld world = client.world;
        Vec3d cameraPos = context.gameRenderer().getCamera().getCameraPos();
        long now = System.nanoTime();

        if (trackedWorld != world) {
            STARS.clear();
            trackedWorld = world;
        }

        // Fill gradually if some candidate spots were inside unloaded chunks or blocks.
        int desiredStars = Math.max(1, Math.min(
                MAX_STARS,
                Math.round(MAX_STARS * ShrinkConfig.starDensity)
        ));
        while (STARS.size() > desiredStars) {
            STARS.remove(STARS.size() - 1);
        }
        while (STARS.size() < desiredStars) {
            Star star = createStar(world, cameraPos, now);
            if (star == null) {
                break;
            }
            STARS.add(star);
        }

        if (STARS.isEmpty()) {
            return;
        }

        float night = getNightFactor(world);
        Quaternionf cameraRotation = new Quaternionf(
                context.gameRenderer().getCamera().getRotation()
        );

        Vector3f rightVector = cameraRotation.transform(new Vector3f(1.0f, 0.0f, 0.0f));
        Vector3f upVector = cameraRotation.transform(new Vector3f(0.0f, 1.0f, 0.0f));
        Vec3d cameraRight = new Vec3d(rightVector.x, rightVector.y, rightVector.z);
        Vec3d cameraUp = new Vec3d(upVector.x, upVector.y, upVector.z);

        // PRÜFEN: The built-in untextured layer provides alpha blending, not
        // additive blending. Layered low-alpha quads keep the stars understated.
        VertexConsumer consumer = context.consumers().getBuffer(
                RenderLayers.debugQuads()
        );

        Iterator<Star> iterator = STARS.iterator();
        while (iterator.hasNext()) {
            Star star = iterator.next();
            double ageSeconds = (now - star.startedAtNanos) / 1_000_000_000.0;
            Vec3d position = star.positionAt(ageSeconds);

            if (now - star.startedAtNanos >= MAX_LIFETIME_NANOS
                    || position.distanceTo(cameraPos) > MAX_RADIUS
                    || position.y > cameraPos.y + TOP_OFFSET
                    || !isSafeLoadedPosition(world, position)) {
                iterator.remove();
                continue;
            }

            float twinkle = 0.76f + 0.24f * (float) Math.sin(
                    ageSeconds * star.twinkleSpeed + star.phase
            );
            float sizePulse = 0.84f + 0.16f * (float) Math.sin(
                    ageSeconds * star.twinkleSpeed * 0.83 + star.phase * 1.7
            );
            float size = star.size * sizePulse * ShrinkConfig.starSize;

            // At noon the sparkles nearly disappear; after sunset they glow softly.
            float alpha = (0.012f + 0.36f * night) * twinkle * ShrinkConfig.starIntensity;
            alpha = Math.min(0.46f, alpha);

            Vec3d relative = position.subtract(cameraPos);

            drawTrail(
                    consumer,
                    relative,
                    cameraPos,
                    cameraRight,
                    star,
                    ageSeconds,
                    alpha
            );

            // Nested eight-point silhouettes make a luminous body with a broad, soft corona.
            drawStar(consumer, relative, cameraRight, cameraUp,
                    size * 3.15f, star, alpha * 0.035f, 1.0f, 0.56f, 0.17f);
            drawStar(consumer, relative, cameraRight, cameraUp,
                    size * 2.20f, star, alpha * 0.10f, 1.0f, 0.72f, 0.31f);
            drawStar(consumer, relative, cameraRight, cameraUp,
                    size * 1.36f, star, alpha * 0.30f, 1.0f, 0.86f, 0.54f);
            drawStar(consumer, relative, cameraRight, cameraUp,
                    size * 0.72f, star, alpha * 0.78f, 1.0f, 0.98f, 0.88f);

            // Fine cross-glints are kept narrow so the sparkle stays delicate.
            drawRibbon(
                    consumer,
                    relative.add(cameraUp.multiply(-size * 2.05)),
                    relative.add(cameraUp.multiply(size * 2.05)),
                    cameraRight.multiply(size * 0.035),
                    1.0f, 0.97f, 0.82f, alpha * 0.18f
            );
            drawRibbon(
                    consumer,
                    relative.add(cameraRight.multiply(-size * 1.55)),
                    relative.add(cameraRight.multiply(size * 1.55)),
                    cameraUp.multiply(size * 0.035),
                    1.0f, 0.97f, 0.82f, alpha * 0.14f
            );
        }
    }

    private static Star createStar(ClientWorld world, Vec3d cameraPos, long now) {
        for (int attempt = 0; attempt < 28; attempt++) {
            double angle = RANDOM.nextDouble() * Math.PI * 2.0;
            double radius = 7.0 + RANDOM.nextDouble() * 24.0;
            double x = cameraPos.x + Math.cos(angle) * radius;
            double z = cameraPos.z + Math.sin(angle) * radius;
            double y = cameraPos.y - 7.0 + RANDOM.nextDouble() * 18.0;

            Vec3d origin = new Vec3d(x, y, z);
            if (!isSafeLoadedPosition(world, origin)) {
                continue;
            }

            // Both ellipse axes stay within the requested 0.3–1.2 block range.
            double orbitRadiusX = 0.30 + RANDOM.nextDouble() * 0.90;
            double orbitRadiusZ = 0.30 + RANDOM.nextDouble() * 0.90;
            double orbitSpeed = 0.28 + RANDOM.nextDouble() * 0.55;
            double riseSpeed = 0.075 + RANDOM.nextDouble() * 0.10;
            float size = 0.030f + RANDOM.nextFloat() * 0.050f;

            return new Star(
                    origin,
                    now,
                    RANDOM.nextDouble() * Math.PI * 2.0,
                    orbitRadiusX,
                    orbitRadiusZ,
                    orbitSpeed,
                    riseSpeed,
                    1.3 + RANDOM.nextDouble() * 2.8,
                    size,
                    RANDOM.nextFloat() * 6.28318f
            );
        }

        return null;
    }

    private static boolean isSafeLoadedPosition(ClientWorld world, Vec3d position) {
        BlockPos blockPos = BlockPos.ofFloored(position);

        // Yarn 1.21.11 method: ClientWorld.isChunkLoaded(chunkX, chunkZ).
        if (!world.isChunkLoaded(blockPos.getX() >> 4, blockPos.getZ() >> 4)) {
            return false;
        }

        // PRÜFEN: Keeping the star point and the block above it clear prevents sparks
        // from being embedded in walls while avoiding any chunk loads.
        return world.getBlockState(blockPos).isAir()
                && world.getBlockState(blockPos.up()).isAir();
    }

    private static float getNightFactor(ClientWorld world) {
        // PRÜFEN: World.getSkyAngle(float) is not present in the pinned Yarn 1.21.11
        // World API. Use getTimeOfDay() to derive an equivalent daylight/night factor.
        long dayTime = Math.floorMod(world.getTimeOfDay(), 24_000L);
        double daylightAngle = (dayTime - 6_000.0) / 24_000.0 * Math.PI * 2.0;
        float daylight = Math.max(0.0f, (float) Math.cos(daylightAngle));
        return 1.0f - daylight;
    }

    private static void drawTrail(
            VertexConsumer consumer,
            Vec3d currentRelative,
            Vec3d cameraPos,
            Vec3d cameraRight,
            Star star,
            double ageSeconds,
            float baseAlpha
    ) {
        for (int i = 0; i < TRAIL_SEGMENTS; i++) {
            double fromAge = Math.max(0.0, ageSeconds - (i / (double) TRAIL_SEGMENTS) * TRAIL_SECONDS);
            double toAge = Math.max(0.0, ageSeconds - ((i + 1.0) / TRAIL_SEGMENTS) * TRAIL_SECONDS);

            Vec3d from = star.positionAt(fromAge).subtract(cameraPos);
            Vec3d to = star.positionAt(toAge).subtract(cameraPos);

            float progress = 1.0f - i / (float) TRAIL_SEGMENTS;
            float envelope = progress * progress;
            float width = 0.004f + progress * 0.0065f;

            if (envelope <= 0.001f || from.distanceTo(to) < 0.0001) {
                continue;
            }

            // Three continuous translucent bands blend into a gold-white filament.
            drawRibbon(consumer, from, to, cameraRight.multiply(width * 3.2f),
                    1.0f, 0.58f, 0.16f, baseAlpha * envelope * 0.075f);
            drawRibbon(consumer, from, to, cameraRight.multiply(width * 1.8f),
                    1.0f, 0.77f, 0.34f, baseAlpha * envelope * 0.18f);
            drawRibbon(consumer, from, to, cameraRight.multiply(width * 0.48f),
                    1.0f, 0.96f, 0.76f, baseAlpha * envelope * 0.48f);
        }
    }

    private static void drawStar(
            VertexConsumer consumer,
            Vec3d center,
            Vec3d right,
            Vec3d up,
            float radius,
            Star star,
            float alpha,
            float red,
            float green,
            float blue
    ) {
        final int points = 16;
        Vec3d[] perimeter = new Vec3d[points];

        for (int i = 0; i < points; i++) {
            double angle = -Math.PI / 2.0 + i * (Math.PI * 2.0 / points) + star.rotation;
            float pointRadius = (i & 1) == 0 ? radius : radius * 0.38f;
            perimeter[i] = center
                    .add(right.multiply(Math.cos(angle) * pointRadius))
                    .add(up.multiply(Math.sin(angle) * pointRadius));
        }

        for (int i = 0; i < points; i++) {
            Vec3d a = perimeter[i];
            Vec3d b = perimeter[(i + 1) % points];

            // A triangle encoded as a quad for the untextured filled-color layer.
            float edgeAlpha = alpha * 0.24f;
            vertex(consumer, center, red, green, blue, alpha);
            vertex(consumer, a, red, green, blue, edgeAlpha);
            vertex(consumer, b, red, green, blue, edgeAlpha);
            vertex(consumer, b, red, green, blue, edgeAlpha);
        }
    }

    private static void drawRibbon(
            VertexConsumer consumer,
            Vec3d from,
            Vec3d to,
            Vec3d halfWidth,
            float red,
            float green,
            float blue,
            float alpha
    ) {
        Vec3d a = from.add(halfWidth);
        Vec3d b = to.add(halfWidth);
        Vec3d c = to.subtract(halfWidth);
        Vec3d d = from.subtract(halfWidth);

        vertex(consumer, a, red, green, blue, alpha);
        vertex(consumer, b, red, green, blue, alpha);
        vertex(consumer, c, red, green, blue, alpha);
        vertex(consumer, d, red, green, blue, alpha);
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

    private static void clear() {
        STARS.clear();
        trackedWorld = null;
    }

    private static final class Star {
        private final Vec3d origin;
        private final long startedAtNanos;
        private final double phase;
        private final double orbitX;
        private final double orbitZ;
        private final double orbitSpeed;
        private final double riseSpeed;
        private final double twinkleSpeed;
        private final float size;
        private final float rotation;

        private Star(
                Vec3d origin,
                long startedAtNanos,
                double phase,
                double orbitX,
                double orbitZ,
                double orbitSpeed,
                double riseSpeed,
                double twinkleSpeed,
                float size,
                float rotation
        ) {
            this.origin = origin;
            this.startedAtNanos = startedAtNanos;
            this.phase = phase;
            this.orbitX = orbitX;
            this.orbitZ = orbitZ;
            this.orbitSpeed = orbitSpeed;
            this.riseSpeed = riseSpeed;
            this.twinkleSpeed = twinkleSpeed;
            this.size = size;
            this.rotation = rotation;
        }

        private Vec3d positionAt(double ageSeconds) {
            double angle = phase + ageSeconds * orbitSpeed;
            double x = origin.x + Math.cos(angle) * orbitX;
            double z = origin.z + Math.sin(angle) * orbitZ;
            double y = origin.y + ageSeconds * riseSpeed
                    + Math.sin(angle * 0.63) * 0.12;
            return new Vec3d(x, y, z);
        }
    }
}
