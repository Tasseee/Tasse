package dev.you.shrink;

import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderContext;
import net.minecraft.block.BlockState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.RenderLayers;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.Heightmap;
import net.minecraft.world.LightType;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.Random;

/**
 * Client-only rain puddles and expanding raindrop ripples.
 *
 * The renderer is called from ShrinkClient's existing END_MAIN callback, so
 * this class does not register a second world-render listener.
 */
public final class PuddleRenderer {
    private static final int MAX_PUDDLES = 40;
    private static final int SCAN_RADIUS = 16;
    private static final int SCAN_STEP = 2;
    private static final long REBUILD_INTERVAL_NANOS = 2_500_000_000L;
    private static final long RIPPLE_LIFETIME_NANOS = 600_000_000L;
    private static final int RIPPLE_SEGMENTS = 32;
    private static final int PUDDLE_SEGMENTS = 40;
    private static final int MAX_RIPPLES_PER_PUDDLE = 2;
    private static final double MAX_RENDER_DISTANCE = 16.0;

    private static final Random RANDOM = new Random();
    private static final List<Puddle> PUDDLES = new ArrayList<>();

    private static ClientWorld trackedWorld;
    private static BlockPos lastCenter;
    private static long nextRebuildAtNanos;

    private PuddleRenderer() {
    }

    /**
     * Called once by ShrinkClient from its already-registered END_MAIN event.
     */
    public static void render(WorldRenderContext context) {
        MinecraftClient client = MinecraftClient.getInstance();

        if (client.world == null || client.player == null) {
            clear();
            return;
        }

        ClientWorld world = client.world;
        if (!world.isRaining()) {
            clear();
            return;
        }

        long now = System.nanoTime();
        BlockPos playerPos = client.player.getBlockPos();

        if (trackedWorld != world || shouldRebuild(playerPos, now)) {
            rebuild(world, playerPos, now);
        }

        if (PUDDLES.isEmpty()) {
            return;
        }

        Vec3d cameraPos = context.gameRenderer().getCamera().getCameraPos();
        MatrixStack matrices = context.matrices();
        VertexConsumer consumer = context.consumers().getBuffer(
                RenderLayersAccessor.shrink$getDebugFilledBox()
        );

        SkyTint skyTint = makeSkyTint(world);

        for (Puddle puddle : PUDDLES) {
            puddle.updateRipples(now);

            double puddleX = puddle.surfacePos.getX() + 0.5;
            double puddleZ = puddle.surfacePos.getZ() + 0.5;
            double dx = puddleX - client.player.getX();
            double dz = puddleZ - client.player.getZ();
            double distance = Math.sqrt(dx * dx + dz * dz);

            if (distance >= MAX_RENDER_DISTANCE) {
                continue;
            }

            // Fade the puddle softly over the outer 4.5 blocks of the search area.
            float distanceAlpha = clamp01(
                    (float) ((MAX_RENDER_DISTANCE - distance) / 4.5)
                            * ShrinkConfig.puddleIntensity
            );
            if (distanceAlpha <= 0.0f) {
                continue;
            }

            int blockLight = world.getLightLevel(
                    LightType.BLOCK,
                    puddle.surfacePos.up()
            );
            float warmLight = clamp01(blockLight / 15.0f) * 0.42f;

            matrices.push();
            matrices.translate(
                    puddleX - cameraPos.x,
                    puddle.surfacePos.getY() + 1.01 - cameraPos.y,
                    puddleZ - cameraPos.z
            );

            MatrixStack.Entry matrix = matrices.peek();
            drawPuddle(consumer, matrix, puddle, skyTint, warmLight, distanceAlpha);
            drawRipples(consumer, matrix, puddle, now, distanceAlpha);

            matrices.pop();
        }
    }

    private static boolean shouldRebuild(BlockPos playerPos, long now) {
        if (lastCenter == null || now >= nextRebuildAtNanos) {
            return true;
        }

        int dx = playerPos.getX() - lastCenter.getX();
        int dz = playerPos.getZ() - lastCenter.getZ();
        return dx * dx + dz * dz >= 9;
    }

    private static void rebuild(ClientWorld world, BlockPos center, long now) {
        List<Puddle> candidates = new ArrayList<>();

        for (int dx = -SCAN_RADIUS; dx <= SCAN_RADIUS; dx += SCAN_STEP) {
            for (int dz = -SCAN_RADIUS; dz <= SCAN_RADIUS; dz += SCAN_STEP) {
                if (dx * dx + dz * dz > SCAN_RADIUS * SCAN_RADIUS) {
                    continue;
                }

                BlockPos column = new BlockPos(
                        center.getX() + dx,
                        center.getY(),
                        center.getZ() + dz
                );

                BlockPos surface = world.getTopPosition(Heightmap.Type.WORLD_SURFACE, column);
                if (!isSuitableSurface(world, surface)) {
                    continue;
                }

                candidates.add(new Puddle(
                        surface,
                        0.34f + RANDOM.nextFloat() * 0.24f,
                        now
                ));
            }
        }

        Collections.shuffle(candidates, RANDOM);
        PUDDLES.clear();

        int count = Math.min(MAX_PUDDLES, candidates.size());
        for (int i = 0; i < count; i++) {
            PUDDLES.add(candidates.get(i));
        }

        trackedWorld = world;
        lastCenter = new BlockPos(center.getX(), center.getY(), center.getZ());
        nextRebuildAtNanos = now + REBUILD_INTERVAL_NANOS;
    }

    private static boolean isSuitableSurface(ClientWorld world, BlockPos surface) {
        BlockState floor = world.getBlockState(surface);

        if (floor.isAir()
                || !floor.isSideSolidFullSquare(world, surface, Direction.UP)) {
            return false;
        }

        BlockPos above = surface.up();
        if (!world.isAir(above) || !world.hasRain(above)) {
            return false;
        }

        // All four adjacent heightmap samples must match: no slopes or ledges.
        for (Direction direction : Direction.Type.HORIZONTAL) {
            BlockPos neighborColumn = surface.offset(direction);
            BlockPos neighborSurface = world.getTopPosition(
                    Heightmap.Type.WORLD_SURFACE,
                    neighborColumn
            );

            if (neighborSurface.getY() != surface.getY()) {
                return false;
            }

            BlockState neighborFloor = world.getBlockState(neighborSurface);
            if (!neighborFloor.isSideSolidFullSquare(
                    world,
                    neighborSurface,
                    Direction.UP
            )) {
                return false;
            }
        }

        return true;
    }

    /**
     * Minecraft 1.21.11 no longer exposes the old ClientWorld.getSkyColor /
     * World.getSkyAngle API in Yarn. Approximate the sky tint from time-of-day
     * and the current rain gradient; this is a stylized color wash, not a
     * screen-space or physical reflection.
     */
    private static SkyTint makeSkyTint(ClientWorld world) {
        long dayTime = Math.floorMod(world.getTimeOfDay(), 24_000L);
        double dayPhase = dayTime / 24_000.0 * Math.PI * 2.0;
        float daylight = clamp01((float) Math.sin(dayPhase));

        float red = 0.055f + daylight * 0.15f;
        float green = 0.085f + daylight * 0.25f;
        float blue = 0.16f + daylight * 0.36f;

        float rain = clamp01(world.getRainGradient(1.0f)) * 0.45f;
        red = mix(red, 0.22f, rain);
        green = mix(green, 0.27f, rain);
        blue = mix(blue, 0.34f, rain);

        return new SkyTint(red, green, blue);
    }

    private static void drawPuddle(
            VertexConsumer consumer,
            MatrixStack.Entry matrix,
            Puddle puddle,
            SkyTint sky,
            float warmLight,
            float distanceAlpha
    ) {
        float red = mix(sky.red, 0.90f, warmLight * 0.16f);
        float green = mix(sky.green, 0.86f, warmLight * 0.13f);
        float blue = mix(sky.blue, 0.78f, warmLight * 0.10f);

        // Three overlapping radial shells create a soft water body instead of a square tile.
        drawPuddleDisc(consumer, matrix, puddle, 1.00f,
                red * 0.92f, green * 0.98f, blue, 0.135f * distanceAlpha, 0.003f * distanceAlpha);
        drawPuddleDisc(consumer, matrix, puddle, 0.72f,
                red * 1.03f, green * 1.02f, blue * 1.02f, 0.095f * distanceAlpha, 0.009f * distanceAlpha);
        drawPuddleDisc(consumer, matrix, puddle, 0.43f,
                0.78f, 0.88f, 0.97f, 0.062f * distanceAlpha, 0.006f * distanceAlpha);

        // A thin, skewed reflection gives each puddle a visible glancing highlight.
        float angle = puddle.rotation + 0.42f;
        float halfLength = puddle.radius * 0.58f;
        float halfWidth = puddle.radius * 0.10f;
        float dx = (float) Math.cos(angle) * halfLength;
        float dz = (float) Math.sin(angle) * halfLength;
        float nx = (float) -Math.sin(angle) * halfWidth;
        float nz = (float) Math.cos(angle) * halfWidth;
        vertex(consumer, matrix, -dx + nx, 0.0025f, -dz + nz,
                0.92f, 0.97f, 1.0f, 0.004f * distanceAlpha);
        vertex(consumer, matrix, dx + nx, 0.0025f, dz + nz,
                0.96f, 0.99f, 1.0f, 0.042f * distanceAlpha);
        vertex(consumer, matrix, dx - nx, 0.0025f, dz - nz,
                0.96f, 0.99f, 1.0f, 0.042f * distanceAlpha);
        vertex(consumer, matrix, -dx - nx, 0.0025f, -dz - nz,
                0.92f, 0.97f, 1.0f, 0.004f * distanceAlpha);
    }

    private static void drawPuddleDisc(
            VertexConsumer consumer,
            MatrixStack.Entry matrix,
            Puddle puddle,
            float scale,
            float red,
            float green,
            float blue,
            float centerAlpha,
            float edgeAlpha
    ) {
        float centerAlphaClamped = clamp01(centerAlpha);
        float edgeAlphaClamped = clamp01(edgeAlpha);

        for (int i = 0; i < PUDDLE_SEGMENTS; i++) {
            double a0 = i * (Math.PI * 2.0 / PUDDLE_SEGMENTS);
            double a1 = (i + 1) * (Math.PI * 2.0 / PUDDLE_SEGMENTS);
            float wobble0 = 0.94f + 0.045f * (float) Math.sin(a0 * 3.0 + puddle.rotation)
                    + 0.025f * (float) Math.cos(a0 * 5.0 - puddle.rotation);
            float wobble1 = 0.94f + 0.045f * (float) Math.sin(a1 * 3.0 + puddle.rotation)
                    + 0.025f * (float) Math.cos(a1 * 5.0 - puddle.rotation);

            float x0 = (float) Math.cos(a0) * puddle.radius * puddle.aspect * scale * wobble0;
            float z0 = (float) Math.sin(a0) * puddle.radius * scale * wobble0;
            float x1 = (float) Math.cos(a1) * puddle.radius * puddle.aspect * scale * wobble1;
            float z1 = (float) Math.sin(a1) * puddle.radius * scale * wobble1;

            float cos = (float) Math.cos(puddle.rotation);
            float sin = (float) Math.sin(puddle.rotation);
            float rx0 = x0 * cos - z0 * sin;
            float rz0 = x0 * sin + z0 * cos;
            float rx1 = x1 * cos - z1 * sin;
            float rz1 = x1 * sin + z1 * cos;

            // One fan triangle encoded as a QUADS-layer primitive.
            vertex(consumer, matrix, 0.0f, 0.001f, 0.0f,
                    red, green, blue, centerAlphaClamped);
            vertex(consumer, matrix, rx0, 0.001f, rz0,
                    red * 0.92f, green * 0.96f, blue, edgeAlphaClamped);
            vertex(consumer, matrix, rx1, 0.001f, rz1,
                    red * 0.92f, green * 0.96f, blue, edgeAlphaClamped);
            vertex(consumer, matrix, 0.0f, 0.001f, 0.0f,
                    red, green, blue, centerAlphaClamped);
        }
    }

    private static void drawRipples(
            VertexConsumer consumer,
            MatrixStack.Entry matrix,
            Puddle puddle,
            long now,
            float distanceAlpha
    ) {
        for (Ripple ripple : puddle.ripples) {
            float progress = clamp01(
                    (now - ripple.startedAtNanos) / (float) RIPPLE_LIFETIME_NANOS
            );

            float radius = 0.025f + progress * puddle.radius * 0.72f;
            float thickness = 0.008f + (1.0f - progress) * 0.008f;
            float alpha = (1.0f - progress) * 0.28f * distanceAlpha;

            if (alpha <= 0.001f) {
                continue;
            }

            for (int segment = 0; segment < RIPPLE_SEGMENTS; segment++) {
                double angle0 = segment * (Math.PI * 2.0 / RIPPLE_SEGMENTS);
                double angle1 = (segment + 1) * (Math.PI * 2.0 / RIPPLE_SEGMENTS);

                float outer0 = radius + thickness;
                float outer1 = radius + thickness;
                float inner0 = Math.max(0.002f, radius - thickness);
                float inner1 = Math.max(0.002f, radius - thickness);

                float xOuter0 = ripple.offsetX + (float) Math.cos(angle0) * outer0;
                float zOuter0 = ripple.offsetZ + (float) Math.sin(angle0) * outer0;
                float xOuter1 = ripple.offsetX + (float) Math.cos(angle1) * outer1;
                float zOuter1 = ripple.offsetZ + (float) Math.sin(angle1) * outer1;
                float xInner1 = ripple.offsetX + (float) Math.cos(angle1) * inner1;
                float zInner1 = ripple.offsetZ + (float) Math.sin(angle1) * inner1;
                float xInner0 = ripple.offsetX + (float) Math.cos(angle0) * inner0;
                float zInner0 = ripple.offsetZ + (float) Math.sin(angle0) * inner0;

                // Pale blue-white ripples sit just above the puddle plane.
                vertex(consumer, matrix, xOuter0, 0.003f, zOuter0,
                        0.70f, 0.83f, 0.94f, alpha);
                vertex(consumer, matrix, xOuter1, 0.003f, zOuter1,
                        0.70f, 0.83f, 0.94f, alpha);
                vertex(consumer, matrix, xInner1, 0.003f, zInner1,
                        0.70f, 0.83f, 0.94f, alpha);
                vertex(consumer, matrix, xInner0, 0.003f, zInner0,
                        0.70f, 0.83f, 0.94f, alpha);
            }
        }
    }

    private static void vertex(
            VertexConsumer consumer,
            MatrixStack.Entry matrix,
            float x,
            float y,
            float z,
            float red,
            float green,
            float blue,
            float alpha
    ) {
        consumer.vertex(matrix, x, y, z).color(red, green, blue, alpha);
    }

    private static float mix(float from, float to, float amount) {
        return from + (to - from) * clamp01(amount);
    }

    private static float clamp01(float value) {
        return Math.max(0.0f, Math.min(1.0f, value));
    }

    private static void clear() {
        PUDDLES.clear();
        trackedWorld = null;
        lastCenter = null;
        nextRebuildAtNanos = 0L;
    }

    private record SkyTint(float red, float green, float blue) {
    }

    private record Ripple(float offsetX, float offsetZ, long startedAtNanos) {
    }

    private static final class Puddle {
        private final BlockPos surfacePos;
        private final float radius;
        private final float aspect;
        private final float rotation;
        private final List<Ripple> ripples = new ArrayList<>();
        private long nextRippleAtNanos;

        private Puddle(BlockPos surfacePos, float radius, long now) {
            this.surfacePos = new BlockPos(
                    surfacePos.getX(),
                    surfacePos.getY(),
                    surfacePos.getZ()
            );
            this.radius = radius;
            this.aspect = 0.62f + RANDOM.nextFloat() * 0.33f;
            this.rotation = RANDOM.nextFloat() * (float) (Math.PI * 2.0);
            this.nextRippleAtNanos = now + randomRippleDelay();
        }

        private void updateRipples(long now) {
            Iterator<Ripple> iterator = ripples.iterator();
            while (iterator.hasNext()) {
                Ripple ripple = iterator.next();
                if (now - ripple.startedAtNanos >= RIPPLE_LIFETIME_NANOS) {
                    iterator.remove();
                }
            }

            if (now >= nextRippleAtNanos) {
                if (ripples.size() < MAX_RIPPLES_PER_PUDDLE) {
                    float spread = radius * 0.28f;
                    float offsetX = (RANDOM.nextFloat() * 2.0f - 1.0f) * spread;
                    float offsetZ = (RANDOM.nextFloat() * 2.0f - 1.0f) * spread;
                    ripples.add(new Ripple(offsetX, offsetZ, now));
                }
                nextRippleAtNanos = now + randomRippleDelay();
            }
        }

        private static long randomRippleDelay() {
            return (long) ((420.0 + RANDOM.nextDouble() * 680.0) * 1_000_000.0);
        }
    }
}
