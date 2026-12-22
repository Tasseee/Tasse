package dev.you.shrink;

import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderContext;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.RenderLayers;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.Heightmap;

import java.util.ArrayList;
import java.util.List;

/**
 * Soft client-side ground mist built from smoothly animated, translucent quads.
 * Terrain heights are cached and the four sheets drift continuously without
 * snapping their mesh every frame. No textures, particles, or server changes.
 */
public final class GroundMist {
    private static final int GRID_SIZE = 24;
    private static final int LAYER_COUNT = 4;
    private static final double BASE_RADIUS = 24.0;
    private static final long GRID_REFRESH_NANOS = 1_000_000_000L;
    private static final double REBUILD_DISTANCE_SQUARED = 25.0;

    private static final LayerStyle[] STYLES = {
            new LayerStyle(0.55, 0.052f, 0.018, 0.021, 0.2, 0.97f),
            new LayerStyle(0.82, 0.070f, 0.025, -0.016, 1.7, 0.99f),
            new LayerStyle(1.12, 0.088f, -0.019, 0.029, 3.1, 1.00f),
            new LayerStyle(1.43, 0.105f, 0.032, 0.012, 4.6, 0.96f)
    };

    private static final List<LayerMesh> MESHES = new ArrayList<>(LAYER_COUNT);

    private static ClientWorld trackedWorld;
    private static Vec3d meshAnchor;
    private static long lastBuildAtNanos;

    private GroundMist() {
    }

    /** Called once from ShrinkClient's existing END_MAIN callback. */
    public static void render(WorldRenderContext context) {
        MinecraftClient client = MinecraftClient.getInstance();

        if (client.world == null || client.player == null
                || !ShrinkConfig.groundMistEnabled || client.world.isRaining()) {
            clear();
            return;
        }

        ClientWorld world = client.world;
        Vec3d cameraPos = context.gameRenderer().getCamera().getCameraPos();
        long now = System.nanoTime();
        double seconds = now / 1_000_000_000.0;

        if (trackedWorld != world
                || meshAnchor == null
                || now - lastBuildAtNanos >= GRID_REFRESH_NANOS
                || meshAnchor.squaredDistanceTo(cameraPos) >= REBUILD_DISTANCE_SQUARED) {
            rebuild(world, cameraPos, now);
        }

        if (MESHES.isEmpty()) {
            return;
        }

        float night = getNightFactor(world);
        float nightVisibility = 0.025f + 0.975f * night;
        float intensity = ShrinkConfig.mistIntensity;

        // RenderLayers.debugQuads() is the untextured quad layer, rather than
        // the debug-box layer used by the earlier prototype.
        VertexConsumer consumer = context.consumers().getBuffer(RenderLayers.debugQuads());

        for (LayerMesh mesh : MESHES) {
            LayerStyle style = mesh.style;
            float layerAlpha = Math.min(0.15f,
                    style.baseAlpha * nightVisibility * intensity);

            double driftX = Math.sin(seconds * style.speedX + style.phase) * 1.9;
            double driftZ = Math.cos(seconds * style.speedZ + style.phase) * 1.5;

            for (int z = 0; z < GRID_SIZE; z++) {
                for (int x = 0; x < GRID_SIZE; x++) {
                    GridPoint p00 = mesh.points[x][z];
                    GridPoint p10 = mesh.points[x + 1][z];
                    GridPoint p11 = mesh.points[x + 1][z + 1];
                    GridPoint p01 = mesh.points[x][z + 1];

                    if (!p00.valid || !p10.valid || !p11.valid || !p01.valid) {
                        continue;
                    }

                    AnimatedPoint a = animate(p00, style, seconds, driftX, driftZ);
                    AnimatedPoint b = animate(p10, style, seconds, driftX, driftZ);
                    AnimatedPoint c = animate(p11, style, seconds, driftX, driftZ);
                    AnimatedPoint d = animate(p01, style, seconds, driftX, driftZ);

                    put(consumer, a, cameraPos, style.shade, layerAlpha);
                    put(consumer, b, cameraPos, style.shade, layerAlpha);
                    put(consumer, c, cameraPos, style.shade, layerAlpha);
                    put(consumer, d, cameraPos, style.shade, layerAlpha);
                }
            }
        }
    }

    private static void rebuild(ClientWorld world, Vec3d cameraPos, long now) {
        MESHES.clear();

        double radius = BASE_RADIUS * ShrinkConfig.mistRange;
        double cellSize = (radius * 2.0) / GRID_SIZE;

        // Anchor to the player's block coordinates to keep the grid stable.
        double anchorX = Math.floor(cameraPos.x);
        double anchorZ = Math.floor(cameraPos.z);

        for (LayerStyle style : STYLES) {
            GridPoint[][] points = new GridPoint[GRID_SIZE + 1][GRID_SIZE + 1];

            for (int x = 0; x <= GRID_SIZE; x++) {
                for (int z = 0; z <= GRID_SIZE; z++) {
                    double worldX = anchorX - radius + x * cellSize;
                    double worldZ = anchorZ - radius + z * cellSize;
                    points[x][z] = samplePoint(world, worldX, worldZ);
                }
            }

            MESHES.add(new LayerMesh(style, points));
        }

        trackedWorld = world;
        meshAnchor = new Vec3d(anchorX, cameraPos.y, anchorZ);
        lastBuildAtNanos = now;
    }

    private static GridPoint samplePoint(ClientWorld world, double worldX, double worldZ) {
        int blockX = (int) Math.floor(worldX);
        int blockZ = (int) Math.floor(worldZ);

        if (!world.isChunkLoaded(blockX >> 4, blockZ >> 4)) {
            return GridPoint.invalid(worldX, worldZ);
        }

        BlockPos column = new BlockPos(blockX, world.getBottomY(), blockZ);
        BlockPos topBlock = world.getTopPosition(
                Heightmap.Type.MOTION_BLOCKING_NO_LEAVES,
                column
        );

        // getTopPosition returns the topmost solid block position; +1 moves to
        // its upper face. The requested mist height is then 0.55–1.43 blocks.
        double groundY = topBlock.getY() + 1.0;
        return new GridPoint(worldX, worldZ, groundY, true);
    }

    private static AnimatedPoint animate(
            GridPoint point,
            LayerStyle style,
            double seconds,
            double driftX,
            double driftZ
    ) {
        double x = point.x + driftX;
        double z = point.z + driftZ;

        double waveA = Math.sin(x * 0.115 + z * 0.073 + seconds * 0.33 + style.phase);
        double waveB = Math.cos(z * 0.091 - x * 0.058 - seconds * 0.24 + style.phase * 1.4);
        double longWave = Math.sin(x * 0.045 - z * 0.035 + seconds * 0.16 + style.phase);
        double wave = waveA * 0.045 + waveB * 0.030 + longWave * 0.022;

        return new AnimatedPoint(x, point.groundY + style.height + wave, z);
    }

    private static void put(
            VertexConsumer consumer,
            AnimatedPoint point,
            Vec3d cameraPos,
            float shade,
            float baseAlpha
    ) {
        double dx = point.x - cameraPos.x;
        double dz = point.z - cameraPos.z;
        float distance = (float) Math.sqrt(dx * dx + dz * dz);

        // A broad radial envelope avoids a visible square mesh boundary.
        float edgeFade = 1.0f - smoothstep(
                15.0f,
                (float) (BASE_RADIUS * ShrinkConfig.mistRange),
                distance
        );

        // Very slight density modulation prevents the mist from looking like a flat sheet.
        float wisps = 0.90f + 0.10f * (float) Math.sin(
                point.x * 0.18 + point.z * 0.13 + point.y * 1.3
        );
        float alpha = baseAlpha * edgeFade * wisps;

        consumer.vertex(
                (float) dx,
                (float) (point.y - cameraPos.y),
                (float) dz
        ).color(
                0.824f * shade,
                0.882f * shade,
                0.941f * shade,
                alpha
        );
    }

    private static float getNightFactor(ClientWorld world) {
        // PRÜFEN: getSkyAngle(float) is unavailable in pinned Yarn 1.21.11.
        // World time provides a compatible day/night approximation instead.
        long dayTime = Math.floorMod(world.getTimeOfDay(), 24_000L);
        double skyPhase = (dayTime - 6_000.0) / 24_000.0 * Math.PI * 2.0;
        float daylight = Math.max(0.0f, (float) Math.cos(skyPhase));
        return 1.0f - daylight;
    }

    private static float smoothstep(float edge0, float edge1, float value) {
        float t = Math.max(0.0f, Math.min(1.0f, (value - edge0) / (edge1 - edge0)));
        return t * t * (3.0f - 2.0f * t);
    }

    private static void clear() {
        MESHES.clear();
        trackedWorld = null;
        meshAnchor = null;
        lastBuildAtNanos = 0L;
    }

    private record LayerStyle(
            double height,
            float baseAlpha,
            double speedX,
            double speedZ,
            double phase,
            float shade
    ) {
    }

    private record LayerMesh(LayerStyle style, GridPoint[][] points) {
    }

    private record GridPoint(double x, double z, double groundY, boolean valid) {
        private static GridPoint invalid(double x, double z) {
            return new GridPoint(x, z, 0.0, false);
        }
    }

    private record AnimatedPoint(double x, double y, double z) {
    }
}
