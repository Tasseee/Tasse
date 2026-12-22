package dev.you.shrink;

import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderContext;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.RenderLayers;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.Heightmap;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Random;

/**
 * Visible client-only gold star motes. They spawn above loaded terrain rather
 * than inside random underground blocks, face the camera, and carry a soft
 * layered glow plus a 13-part fading tail.
 */
public final class WorldSparks {
    private static final int MAX_STARS = 35;
    private static final int TRAIL_SEGMENTS = 13;
    private static final double TRAIL_SECONDS = 1.05;
    private static final double MAX_RADIUS = 32.0;
    private static final double TOP_OFFSET = 16.0;
    private static final double BOTTOM_OFFSET = 10.0;
    private static final long MAX_LIFETIME_NANOS = 82_000_000_000L;

    private static final Random RANDOM = new Random();
    private static final List<Star> STARS = new ArrayList<>(MAX_STARS);

    private static ClientWorld trackedWorld;

    private WorldSparks() {
    }

    /** Called once from ShrinkClient's existing END_MAIN callback. */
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

        int desiredStars = Math.max(1, Math.min(
                MAX_STARS,
                Math.round(MAX_STARS * ShrinkConfig.starDensity)
        ));

        while (STARS.size() > desiredStars) {
            STARS.remove(STARS.size() - 1);
        }

        // Try harder to fill the target count when the player enters a new area.
        int spawnAttempts = 0;
        while (STARS.size() < desiredStars && spawnAttempts++ < 4) {
            Star star = createStar(world, cameraPos, now);
            if (star != null) {
                STARS.add(star);
            }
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

        // PRÜFEN: debugQuads uses ordinary alpha blending. It is not additive;
        // the overlapping amber/ivory layers simulate a soft luminous bloom.
        VertexConsumer consumer = context.consumers().getBuffer(RenderLayers.debugQuads());

        Iterator<Star> iterator = STARS.iterator();
        while (iterator.hasNext()) {
            Star star = iterator.next();
            double ageSeconds = (now - star.startedAtNanos) / 1_000_000_000.0;
            Vec3d position = star.positionAt(ageSeconds);

            if (now - star.startedAtNanos >= MAX_LIFETIME_NANOS
                    || position.distanceTo(cameraPos) > MAX_RADIUS
                    || position.y > cameraPos.y + TOP_OFFSET
                    || position.y < cameraPos.y - BOTTOM_OFFSET
                    || !isSafeLoadedPosition(world, position)) {
                iterator.remove();
                continue;
            }

            float twinkle = 0.78f + 0.22f * (float) Math.sin(
                    ageSeconds * star.twinkleSpeed + star.phase
            );
            float sizePulse = 0.87f + 0.13f * (float) Math.sin(
                    ageSeconds * star.twinkleSpeed * 0.79 + star.phase * 1.6
            );
            float size = star.size * sizePulse * ShrinkConfig.starSize;

            // Still legible in daylight, but distinctly brighter after sunset.
            float alpha = (0.105f + 0.34f * night) * twinkle * ShrinkConfig.starIntensity;
            alpha = Math.min(0.49f, alpha);

            Vec3d relative = position.subtract(cameraPos);

            drawTrail(consumer, cameraPos, cameraRight, star, ageSeconds, alpha);

            // Four concentric, eight-point silhouettes give a readable core and a soft aura.
            drawStar(consumer, relative, cameraRight, cameraUp,
                    size * 3.25f, star, alpha * 0.045f, 1.0f, 0.54f, 0.13f);
            drawStar(consumer, relative, cameraRight, cameraUp,
                    size * 2.35f, star, alpha * 0.13f, 1.0f, 0.70f, 0.24f);
            drawStar(consumer, relative, cameraRight, cameraUp,
                    size * 1.40f, star, alpha * 0.38f, 1.0f, 0.84f, 0.48f);
            drawStar(consumer, relative, cameraRight, cameraUp,
                    size * 0.56f, star, alpha * 0.94f, 1.0f, 0.99f, 0.90f);

            // A slim white vertical glint creates the characteristic star sparkle.
            drawRibbon(
                    consumer,
                    relative.add(cameraUp.multiply(-size * 1.85)),
                    relative.add(cameraUp.multiply(size * 1.85)),
                    cameraRight.multiply(size * 0.045),
                    1.0f, 0.98f, 0.86f, alpha * 0.38f
            );
            drawRibbon(
                    consumer,
                    relative.add(cameraRight.multiply(-size * 1.25)),
                    relative.add(cameraRight.multiply(size * 1.25)),
                    cameraUp.multiply(size * 0.045),
                    1.0f, 0.98f, 0.86f, alpha * 0.26f
            );
        }
    }

    private static Star createStar(ClientWorld world, Vec3d cameraPos, long now) {
        for (int attempt = 0; attempt < 64; attempt++) {
            double angle = RANDOM.nextDouble() * Math.PI * 2.0;
            double radius = 4.5 + RANDOM.nextDouble() * 25.0;
            double x = cameraPos.x + Math.cos(angle) * radius;
            double z = cameraPos.z + Math.sin(angle) * radius;
            int blockX = (int) Math.floor(x);
            int blockZ = (int) Math.floor(z);

            if (!world.isChunkLoaded(blockX >> 4, blockZ >> 4)) {
                continue;
            }

            BlockPos column = new BlockPos(blockX, world.getBottomY(), blockZ);
            BlockPos ground = world.getTopPosition(
                    Heightmap.Type.MOTION_BLOCKING_NO_LEAVES,
                    column
            );

            // Keep the motes in open air above the terrain, not at arbitrary underground Y levels.
            double y = ground.getY() + 1.20 + RANDOM.nextDouble() * 3.2;
            Vec3d origin = new Vec3d(x, y, z);

            if (!isSafeLoadedPosition(world, origin)) {
                continue;
            }

            double orbitRadiusX = 0.30 + RANDOM.nextDouble() * 0.90;
            double orbitRadiusZ = 0.30 + RANDOM.nextDouble() * 0.90;
            double orbitSpeed = 0.24 + RANDOM.nextDouble() * 0.46;
            double riseSpeed = 0.026 + RANDOM.nextDouble() * 0.034;

            // Larger than the previous 0.03–0.08 block motes so they survive normal view distance.
            float size = 0.085f + RANDOM.nextFloat() * 0.065f;

            return new Star(
                    origin,
                    now,
                    RANDOM.nextDouble() * Math.PI * 2.0,
                    orbitRadiusX,
                    orbitRadiusZ,
                    orbitSpeed,
                    riseSpeed,
                    1.25 + RANDOM.nextDouble() * 1.7,
                    size,
                    RANDOM.nextFloat() * (float) (Math.PI * 2.0)
            );
        }

        return null;
    }

    private static boolean isSafeLoadedPosition(ClientWorld world, Vec3d position) {
        BlockPos blockPos = BlockPos.ofFloored(position);

        if (!world.isChunkLoaded(blockPos.getX() >> 4, blockPos.getZ() >> 4)) {
            return false;
        }

        // Never place a star inside a solid block or directly under a low ceiling.
        return world.getBlockState(blockPos).isAir()
                && world.getBlockState(blockPos.up()).isAir();
    }

    private static float getNightFactor(ClientWorld world) {
        // PRÜFEN: getSkyAngle(float) is unavailable in pinned Yarn 1.21.11.
        // Derive the daylight amount from the world's time-of-day instead.
        long dayTime = Math.floorMod(world.getTimeOfDay(), 24_000L);
        double daylightAngle = (dayTime - 6_000.0) / 24_000.0 * Math.PI * 2.0;
        float daylight = Math.max(0.0f, (float) Math.cos(daylightAngle));
        return 1.0f - daylight;
    }

    private static void drawTrail(
            VertexConsumer consumer,
            Vec3d cameraPos,
            Vec3d cameraRight,
            Star star,
            double ageSeconds,
            float baseAlpha
    ) {
        for (int i = 0; i < TRAIL_SEGMENTS; i++) {
            double newerAge = Math.max(0.0,
                    ageSeconds - (i / (double) TRAIL_SEGMENTS) * TRAIL_SECONDS);
            double olderAge = Math.max(0.0,
                    ageSeconds - ((i + 1.0) / TRAIL_SEGMENTS) * TRAIL_SECONDS);

            Vec3d from = star.positionAt(newerAge).subtract(cameraPos);
            Vec3d to = star.positionAt(olderAge).subtract(cameraPos);

            float progress = 1.0f - i / (float) TRAIL_SEGMENTS;
            float envelope = progress * progress;
            float width = 0.008f + progress * 0.010f;

            if (envelope <= 0.001f || from.distanceTo(to) < 0.0001) {
                continue;
            }

            drawRibbon(consumer, from, to, cameraRight.multiply(width * 3.0f),
                    1.0f, 0.54f, 0.12f, baseAlpha * envelope * 0.10f);
            drawRibbon(consumer, from, to, cameraRight.multiply(width * 1.65f),
                    1.0f, 0.76f, 0.30f, baseAlpha * envelope * 0.22f);
            drawRibbon(consumer, from, to, cameraRight.multiply(width * 0.48f),
                    1.0f, 0.96f, 0.78f, baseAlpha * envelope * 0.55f);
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
            float pointRadius = (i & 1) == 0 ? radius : radius * 0.34f;
            perimeter[i] = center
                    .add(right.multiply(Math.cos(angle) * pointRadius))
                    .add(up.multiply(Math.sin(angle) * pointRadius));
        }

        for (int i = 0; i < points; i++) {
            Vec3d a = perimeter[i];
            Vec3d b = perimeter[(i + 1) % points];
            float edgeAlpha = alpha * 0.20f;

            // Each triangle is encoded as a degenerate quad for the untextured quad layer.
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
                    + Math.sin(angle * 0.63) * 0.10;
            return new Vec3d(x, y, z);
        }
    }
}
