package dev.you.shrink;

import dev.you.shrink.mixin.RenderLayersAccessor;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderContext;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.Heightmap;

import java.util.ArrayList;
import java.util.List;

/**
 * Client-only low ground mist rendered as a soft, untextured quad grid.
 *
 * Four independent sheets drift slowly in different directions. Their vertex
 * heights ripple over time and their alpha fades radially toward the 24-block
 * boundary. No particles, textures, or server changes are used.
 */
public final class GroundMist {
    private static final int GRID_SIZE = 16;
    private static final int LAYER_COUNT = 4;
    private static final double BASE_RADIUS = 24.0;
    private static final long GRID_REFRESH_NANOS = 300_000_000L;

    private static final LayerStyle[] STYLES = {
            // The height values include the solid floor block's top face (+1),
            // leaving the four mist bands 0.55 to 1.43 blocks above the ground.
            new LayerStyle(1.55, 0.050f, 0.018, 0.021, 0.2),
            new LayerStyle(1.82, 0.068f, 0.025, -0.016, 1.7),
            new LayerStyle(2.12, 0.086f, -0.019, 0.029, 3.1),
            new LayerStyle(2.43, 0.108f, 0.032, 0.012, 4.6)
    };

    private static final List<LayerMesh> MESHES = new ArrayList<>(LAYER_COUNT);
    private static ClientWorld trackedWorld;
    private static Vec3d lastBuildCamera;
    private static long lastBuildAtNanos;

    private GroundMist() {
    }

    /** Called from ShrinkClient's existing END_MAIN callback. */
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
                || lastBuildCamera == null
                || now - lastBuildAtNanos >= GRID_REFRESH_NANOS
                || lastBuildCamera.squaredDistanceTo(cameraPos) >= 2.25) {
            rebuild(world, cameraPos, seconds, now);
        }

        if (MESHES.isEmpty()) {
            return;
        }

        float night = getNightFactor(world);
        float nightVisibility = 0.16f + 0.84f * night;
        float intensity = ShrinkConfig.mistIntensity;

        // PRÜFEN: The color-only debug layer uses the supplied vertex alpha.
        // It is standard translucent blending, not additive blending.
        VertexConsumer consumer = context.consumers().getBuffer(
                RenderLayersAccessor.shrink$getDebugFilledBox()
        );

        for (LayerMesh mesh : MESHES) {
            float layerAlpha = Math.min(
                    0.15f,
                    mesh.style.baseAlpha * nightVisibility * intensity
            );

            for (int z = 0; z < GRID_SIZE; z++) {
                for (int x = 0; x < GRID_SIZE; x++) {
                    GridPoint p00 = mesh.points[x][z];
                    GridPoint p10 = mesh.points[x + 1][z];
                    GridPoint p11 = mesh.points[x + 1][z + 1];
                    GridPoint p01 = mesh.points[x][z + 1];

                    if (!p00.valid || !p10.valid || !p11.valid || !p01.valid) {
                        continue;
                    }

                    float a00 = vertexAlpha(layerAlpha, p00, cameraPos);
                    float a10 = vertexAlpha(layerAlpha, p10, cameraPos);
                    float a11 = vertexAlpha(layerAlpha, p11, cameraPos);
                    float a01 = vertexAlpha(layerAlpha, p01, cameraPos);

                    // Slightly cool layer-to-layer color variation gives the sheets depth.
                    float shade = mesh.style.shade;
                    put(consumer, p00, cameraPos, 0.824f * shade,
                            0.882f * shade, 0.941f, a00);
                    put(consumer, p10, cameraPos, 0.824f * shade,
                            0.882f * shade, 0.941f, a10);
                    put(consumer, p11, cameraPos, 0.824f * shade,
                            0.882f * shade, 0.941f, a11);
                    put(consumer, p01, cameraPos, 0.824f * shade,
                            0.882f * shade, 0.941f, a01);
                }
            }
        }
    }

    private static void rebuild(
            ClientWorld world,
            Vec3d cameraPos,
            double seconds,
            long now
    ) {
        MESHES.clear();

        double radius = BASE_RADIUS * ShrinkConfig.mistRange;
        double cellSize = (radius * 2.0) / GRID_SIZE;

        for (LayerStyle style : STYLES) {
            double driftX = Math.sin(seconds * style.speedX + style.phase) * 2.25;
            double driftZ = Math.cos(seconds * style.speedZ + style.phase) * 1.75;
            GridPoint[][] points = new GridPoint[GRID_SIZE + 1][GRID_SIZE + 1];

            for (int x = 0; x <= GRID_SIZE; x++) {
                for (int z = 0; z <= GRID_SIZE; z++) {
                    double worldX = cameraPos.x - radius + x * cellSize + driftX;
                    double worldZ = cameraPos.z - radius + z * cellSize + driftZ;

                    points[x][z] = samplePoint(
                            world,
                            worldX,
                            worldZ,
                            style.height,
                            seconds,
                            style.phase
                    );
                }
            }

            MESHES.add(new LayerMesh(style, points));
        }

        trackedWorld = world;
        lastBuildCamera = cameraPos;
        lastBuildAtNanos = now;
    }

    private static GridPoint samplePoint(
            ClientWorld world,
            double worldX,
            double worldZ,
            double baseHeight,
            double seconds,
            double phase
    ) {
        int blockX = (int) Math.floor(worldX);
        int blockZ = (int) Math.floor(worldZ);

        // Only sample already-loaded chunks; this visual never requests chunk loads.
        if (!world.isChunkLoaded(blockX >> 4, blockZ >> 4)) {
            return GridPoint.invalid(worldX, worldZ);
        }

        // PRÜFEN: MOTION_BLOCKING_NO_LEAVES finds a stable ground surface beneath the mist.
        BlockPos column = new BlockPos(blockX, world.getBottomY(), blockZ);
        BlockPos surface = world.getTopPosition(
                Heightmap.Type.MOTION_BLOCKING_NO_LEAVES,
                column
        );

        double waveA = Math.sin(worldX * 0.115 + worldZ * 0.073 + seconds * 0.33 + phase);
        double waveB = Math.cos(worldZ * 0.091 - worldX * 0.058 - seconds * 0.24 + phase * 1.4);
        double wave = waveA * 0.075 + waveB * 0.045;

        double y = surface.getY() + baseHeight + wave;
        return new GridPoint(worldX, y, worldZ, true);
    }

    private static float vertexAlpha(float baseAlpha, GridPoint point, Vec3d cameraPos) {
        double dx = point.x - cameraPos.x;
        double dz = point.z - cameraPos.z;
        double distance = Math.sqrt(dx * dx + dz * dz);

        // Fullest around the player, then a smooth fade through the outside 10 blocks.
        float edgeFade = 1.0f - smoothstep(13.5f, 24.0f * ShrinkConfig.mistRange, (float) distance);
        return baseAlpha * Math.max(0.0f, edgeFade);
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
        if (edge1 <= edge0) {
            return value < edge0 ? 1.0f : 0.0f;
        }

        float t = Math.max(0.0f, Math.min(1.0f, (value - edge0) / (edge1 - edge0)));
        return t * t * (3.0f - 2.0f * t);
    }

    private static void put(
            VertexConsumer consumer,
            GridPoint point,
            Vec3d cameraPos,
            float red,
            float green,
            float blue,
            float alpha
    ) {
        consumer.vertex(
                (float) (point.x - cameraPos.x),
                (float) (point.y - cameraPos.y),
                (float) (point.z - cameraPos.z)
        ).color(red, green, blue, alpha);
    }

    private static void clear() {
        MESHES.clear();
        trackedWorld = null;
        lastBuildCamera = null;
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
        private LayerStyle(
                double height,
                float baseAlpha,
                double speedX,
                double speedZ,
                double phase
        ) {
            this(height, baseAlpha, speedX, speedZ, phase, 0.98f + (float) Math.sin(phase) * 0.02f);
        }
    }

    private record LayerMesh(LayerStyle style, GridPoint[][] points) {
    }

    private record GridPoint(double x, double y, double z, boolean valid) {
        private static GridPoint invalid(double x, double z) {
            return new GridPoint(x, 0.0, z, false);
        }
    }
}
