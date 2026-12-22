package dev.you.shrink;

import dev.you.shrink.mixin.RenderLayersAccessor;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderContext;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.render.RenderTickCounter;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.player.SkinTextures;
import net.minecraft.util.AssetInfo.SkinAssetInfo;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

import java.io.InputStream;
import java.net.URL;
import java.net.URLConnection;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * A custom skin-shatter effect for remote players.
 *
 * It uses irregular, folded splinters rather than a regular voxel grid:
 * fragments are sampled from anatomical skin regions and launch in a
 * chest-first radial wave. All state is client-only.
 */
public final class KillAnimation {
    private static final long FADE_START_NANOS = 1_200_000_000L;
    private static final long LIFETIME_NANOS = 2_500_000_000L;
    private static final long FLASH_NANOS = 150_000_000L;

    private static final int MAX_ACTIVE_SHARDS = 200;
    private static final int SHARDS_PER_PLAYER = 88;
    private static final float GRAVITY = 8.6f;
    private static final float BOUNCE_DAMPING = 0.34f;

    private static final List<Animation> ACTIVE = new ArrayList<>();
    private static final Map<UUID, CompletableFuture<SkinPixels>> SKIN_CACHE =
            new ConcurrentHashMap<>();

    private static final ExecutorService SKIN_IO = Executors.newSingleThreadExecutor(task -> {
        Thread thread = new Thread(task, "Shrink-Skin-Pixel-Reader");
        thread.setDaemon(true);
        return thread;
    });

    private static long flashStartedAtNanos = Long.MIN_VALUE;
    private static World trackedWorld;

    private KillAnimation() {
    }

    /**
     * Registers only the HUD overlay. The world effect is called from the
     * existing ShrinkClient END_MAIN listener, so no second world listener
     * is created.
     */
    @SuppressWarnings("removal")
    public static void initializeHud() {
        // HudRenderCallback is deprecated in newer Fabric versions, but its
        // DrawContext signature is available in the pinned 0.141.1 API.
        HudRenderCallback.EVENT.register(KillAnimation::renderFlash);
    }

    /**
     * Called by the client packet mixin when a remote PlayerEntity receives
     * the death entity-status packet.
     */
    public static void start(PlayerEntity player) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (!ShrinkConfig.killAnimationEnabled
                || client.world == null || client.player == null || player == client.player) {
            return;
        }

        if (!(player instanceof AbstractClientPlayerEntity skinPlayer)) {
            return;
        }

        if (isAnimatingPlayer(player.getId())) {
            return;
        }

        long now = System.nanoTime();
        CompletableFuture<SkinPixels> skin = requestSkinPixels(skinPlayer);
        List<Shard> shards = createShards(player, now);

        while (activeShardCount() + shards.size() > MAX_ACTIVE_SHARDS && !ACTIVE.isEmpty()) {
            ACTIVE.removeFirst();
        }

        if (shards.size() > MAX_ACTIVE_SHARDS) {
            shards = new ArrayList<>(shards.subList(0, MAX_ACTIVE_SHARDS));
        }

        ACTIVE.add(new Animation(
                player.getId(),
                new Vec3d(player.getX(), player.getY(), player.getZ()),
                now,
                skin,
                shards
        ));

        flashStartedAtNanos = now;
        trackedWorld = client.world;
    }

    public static boolean isAnimatingPlayer(int entityId) {
        long now = System.nanoTime();
        for (Animation animation : ACTIVE) {
            if (animation.entityId == entityId && now - animation.startedAtNanos < LIFETIME_NANOS) {
                return true;
            }
        }
        return false;
    }

    /**
     * Rendered from ShrinkClient's existing END_MAIN callback.
     */
    public static void render(WorldRenderContext context) {
        MinecraftClient client = MinecraftClient.getInstance();

        if (!ShrinkConfig.killAnimationEnabled) {
            ACTIVE.clear();
            flashStartedAtNanos = Long.MIN_VALUE;
            trackedWorld = client.world;
            return;
        }

        if (client.world == null || client.world != trackedWorld) {
            ACTIVE.clear();
            trackedWorld = client.world;
            return;
        }

        if (ACTIVE.isEmpty()) {
            return;
        }

        long now = System.nanoTime();
        Vec3d cameraPos = context.gameRenderer().getCamera().getCameraPos();
        MatrixStack matrices = context.matrices();
        VertexConsumer consumer = context.consumers().getBuffer(
                RenderLayersAccessor.shrink$getDebugFilledBox()
        );

        Iterator<Animation> animationIterator = ACTIVE.iterator();
        while (animationIterator.hasNext()) {
            Animation animation = animationIterator.next();
            long ageNanos = now - animation.startedAtNanos;

            if (ageNanos >= LIFETIME_NANOS) {
                animationIterator.remove();
                continue;
            }

            animation.step(client.world, now);

            SkinPixels pixels = animation.skinPixels.getNow(null);
            float elapsed = ageNanos / 1_000_000_000.0f;

            for (Shard shard : animation.shards) {
                float shardAge = elapsed - shard.delaySeconds;
                if (shardAge < 0.0f) {
                    continue;
                }

                float alpha = Math.min(1.0f, shardAlpha(ageNanos) * ShrinkConfig.killIntensity);
                if (alpha <= 0.005f) {
                    continue;
                }

                int argb = pixels == null
                        ? shard.fallbackArgb
                        : pixels.colorAt(shard.skinU, shard.skinV, shard.fallbackArgb);

                double distanceSquared =
                        square(shard.x - cameraPos.x)
                        + square(shard.y - cameraPos.y)
                        + square(shard.z - cameraPos.z);

                if (distanceSquared > 48.0 * 48.0) {
                    continue;
                }

                matrices.push();
                matrices.translate(
                        shard.x - cameraPos.x,
                        shard.y - cameraPos.y,
                        shard.z - cameraPos.z
                );

                drawSplinter(consumer, matrices.peek(), shard, argb, alpha);
                matrices.pop();
            }
        }
    }

    private static float shardAlpha(long ageNanos) {
        if (ageNanos <= FADE_START_NANOS) {
            return 1.0f;
        }

        float progress = (ageNanos - FADE_START_NANOS)
                / (float) (LIFETIME_NANOS - FADE_START_NANOS);
        progress = clamp01(progress);
        // Smoothstep fade feels softer than a linear cut-off.
        float smooth = progress * progress * (3.0f - 2.0f * progress);
        return 1.0f - smooth;
    }

    private static int activeShardCount() {
        int count = 0;
        for (Animation animation : ACTIVE) {
            count += animation.shards.size();
        }
        return count;
    }

    private static List<Shard> createShards(PlayerEntity player, long now) {
        List<Shard> shards = new ArrayList<>(SHARDS_PER_PLAYER);
        Random random = new Random(
                player.getUuid().getMostSignificantBits()
                        ^ player.getUuid().getLeastSignificantBits()
                        ^ now
        );

        float yaw = (float) Math.toRadians(player.getYaw());

        // Head: compact shards, with a higher chance of long, pointed facets.
        addPatch(shards, random, yaw,
                14, 0.0f, 1.67f, 0.49f, 0.46f, 0.50f,
                8, 8, 8, 8, 0.80f);

        // Torso: the central burst begins here and drives the outward wave.
        addPatch(shards, random, yaw,
                22, 0.0f, 1.12f, 0.47f, 0.68f, 0.25f,
                20, 20, 8, 12, 0.58f);

        // Arms and legs use their own skin atlas locations.
        addPatch(shards, random, yaw,
                12, -0.365f, 1.12f, 0.23f, 0.66f, 0.23f,
                36, 52, 4, 12, 0.45f);
        addPatch(shards, random, yaw,
                12,  0.365f, 1.12f, 0.23f, 0.66f, 0.23f,
                44, 20, 4, 12, 0.45f);

        addPatch(shards, random, yaw,
                14, -0.125f, 0.40f, 0.24f, 0.76f, 0.24f,
                20, 52, 4, 12, 0.42f);
        addPatch(shards, random, yaw,
                14,  0.125f, 0.40f, 0.24f, 0.76f, 0.24f,
                4, 20, 4, 12, 0.42f);

        return shards;
    }

    /**
     * Fills an anatomical surface with unequal, irregular fragments. This is
     * deliberately not a lattice: each center, facet angle, silhouette and
     * launch delay varies while remaining anchored to a body region.
     */
    private static void addPatch(
            List<Shard> output,
            Random random,
            float yaw,
            int count,
            float centerX,
            float centerY,
            float patchWidth,
            float patchHeight,
            float depth,
            int skinU,
            int skinV,
            int skinWidth,
            int skinHeight,
            float sizeBias
    ) {
        for (int i = 0; i < count; i++) {
            float u = 0.06f + random.nextFloat() * 0.88f;
            float v = 0.06f + random.nextFloat() * 0.88f;

            float localX = centerX + (u - 0.5f) * patchWidth;
            float localY = centerY + (v - 0.5f) * patchHeight;
            float side = random.nextBoolean() ? 1.0f : -1.0f;
            float localZ = side * depth * (0.5f + random.nextFloat() * 0.035f);

            double worldX = localX * Math.cos(yaw) - localZ * Math.sin(yaw);
            double worldZ = localX * Math.sin(yaw) + localZ * Math.cos(yaw);

            float size = sizeBias * (0.72f + random.nextFloat() * 0.78f);
            float width = 0.035f + size * (0.035f + random.nextFloat() * 0.045f);
            float length = 0.075f + size * (0.075f + random.nextFloat() * 0.095f);
            float thickness = 0.006f + random.nextFloat() * 0.014f;

            // Launch vector combines radial lift with a controlled sideways curl.
            float radialX = localX * 1.35f + localZ * 0.36f;
            float radialY = (localY - 0.94f) * 0.78f + 0.34f;
            float radialZ = localZ * 1.30f - localX * 0.36f;

            double launchX = radialX * Math.cos(yaw) - radialZ * Math.sin(yaw);
            double launchZ = radialX * Math.sin(yaw) + radialZ * Math.cos(yaw);
            double magnitude = Math.sqrt(launchX * launchX + radialY * radialY + launchZ * launchZ);
            if (magnitude < 0.001) {
                magnitude = 1.0;
            }

            double speed = 0.82 + random.nextDouble() * 1.25;
            double vx = launchX / magnitude * speed + (random.nextDouble() - 0.5) * 0.30;
            double vy = radialY / magnitude * speed + 0.45 + random.nextDouble() * 0.62;
            double vz = launchZ / magnitude * speed + (random.nextDouble() - 0.5) * 0.30;

            float delay = 0.018f
                    + (float) (Math.abs(localY - 1.10f) * 0.040)
                    + (float) (Math.abs(localX) * 0.018)
                    + random.nextFloat() * 0.024f;

            int sampleU = skinU + Math.min(skinWidth - 1, (int) (u * skinWidth));
            int sampleV = skinV + Math.min(skinHeight - 1, (int) (v * skinHeight));
            int fallback = fallbackSkinTone(sampleU, sampleV, skinU, skinV);

            float spin = 2.8f + random.nextFloat() * 9.0f;
            float spinSign = random.nextBoolean() ? 1.0f : -1.0f;

            output.add(new Shard(
                    worldX, playerYOffset(localY), worldZ,
                    vx, vy, vz,
                    width, length, thickness,
                    random.nextFloat() * 6.28318f,
                    random.nextFloat() * 6.28318f,
                    random.nextFloat() * 6.28318f,
                    spin * spinSign,
                    spin * (random.nextBoolean() ? 0.72f : -0.72f),
                    spin * (random.nextBoolean() ? 0.54f : -0.54f),
                    delay,
                    sampleU, sampleV, fallback
            ));
        }
    }

    /*
     * Positions are stored world-relative at creation. The player's Y origin
     * is added by start() after each shard is generated.
     */
    private static double playerYOffset(float localY) {
        return localY;
    }

    private static int fallbackSkinTone(int u, int v, int regionU, int regionV) {
        int shade = 0xFF;
        int base = (u + v + regionU + regionV) & 7;
        int r = 95 + base * 7;
        int g = 105 + base * 6;
        int b = 125 + base * 5;
        return (shade << 24) | (r << 16) | (g << 8) | b;
    }

    private static CompletableFuture<SkinPixels> requestSkinPixels(AbstractClientPlayerEntity player) {
        UUID uuid = player.getUuid();
        SkinTextures skin = player.getSkin();

        // PRÜFEN: 1.21.11 exposes the remote skin through SkinAssetInfo.url().
        // The downloaded image is read asynchronously and only pixel data is cached.
        if (!(skin.body() instanceof SkinAssetInfo asset)) {
            return CompletableFuture.completedFuture(null);
        }

        return SKIN_CACHE.computeIfAbsent(uuid, ignored ->
                CompletableFuture.supplyAsync(() -> loadSkinPixels(asset.url()), SKIN_IO)
        );
    }

    private static SkinPixels loadSkinPixels(String skinUrl) {
        try {
            URLConnection connection = new URL(skinUrl).openConnection();
            connection.setConnectTimeout(2500);
            connection.setReadTimeout(2500);
            connection.setUseCaches(true);

            try (InputStream stream = connection.getInputStream();
                 NativeImage image = NativeImage.read(stream)) {
                int width = image.getWidth();
                int height = image.getHeight();
                int[] argb = new int[width * height];

                for (int y = 0; y < height; y++) {
                    for (int x = 0; x < width; x++) {
                        argb[y * width + x] = image.getColorArgb(x, y);
                    }
                }

                return new SkinPixels(width, height, argb);
            }
        } catch (Exception exception) {
            return null;
        }
    }

    private static void drawSplinter(
            VertexConsumer consumer,
            MatrixStack.Entry matrix,
            Shard shard,
            int argb,
            float alpha
    ) {
        float red = ((argb >>> 16) & 0xFF) / 255.0f;
        float green = ((argb >>> 8) & 0xFF) / 255.0f;
        float blue = (argb & 0xFF) / 255.0f;

        // A folded, tapered four-point shard with a raised ridge and beveled sides.
        float[][] front = {
                {-0.14f * shard.width, -0.50f * shard.length, -0.42f * shard.thickness},
                { 0.50f * shard.width, -0.10f * shard.length,  0.00f},
                { 0.08f * shard.width,  0.50f * shard.length,  0.34f * shard.thickness},
                {-0.46f * shard.width,  0.15f * shard.length,  0.00f}
        };
        float[] ridgeFront = {0.015f * shard.width, 0.025f * shard.length, 0.92f * shard.thickness};
        float[] ridgeBack  = {0.015f * shard.width, 0.025f * shard.length, -0.86f * shard.thickness};

        float[][] back = new float[4][3];
        for (int i = 0; i < 4; i++) {
            back[i][0] = front[i][0];
            back[i][1] = front[i][1];
            back[i][2] = front[i][2] - shard.thickness * 0.88f;
        }

        // Front facets catch different amounts of light, preserving the skin color.
        for (int i = 0; i < 4; i++) {
            float[][] triangle = {
                    rotate(front[i], shard),
                    rotate(front[(i + 1) & 3], shard),
                    rotate(ridgeFront, shard)
            };
            float facet = switch (i) {
                case 0 -> 0.84f;
                case 1 -> 1.18f;
                case 2 -> 0.96f;
                default -> 0.76f;
            };
            emitTriangle(consumer, matrix, triangle, red * facet, green * facet, blue * facet, alpha);
        }

        // Reverse faces keep thin fragments visible from either side.
        for (int i = 0; i < 4; i++) {
            float[][] triangle = {
                    rotate(back[i], shard),
                    rotate(ridgeBack, shard),
                    rotate(back[(i + 1) & 3], shard)
            };
            emitTriangle(consumer, matrix, triangle,
                    red * 0.58f, green * 0.60f, blue * 0.66f, alpha);
        }

        // The narrow bevels are deliberately cooler and brighter at the tips.
        for (int i = 0; i < 4; i++) {
            float[][] quad = {
                    rotate(front[i], shard),
                    rotate(front[(i + 1) & 3], shard),
                    rotate(back[(i + 1) & 3], shard),
                    rotate(back[i], shard)
            };
            emitQuad(consumer, matrix, quad,
                    Math.min(1.0f, red * 0.72f + 0.12f),
                    Math.min(1.0f, green * 0.78f + 0.14f),
                    Math.min(1.0f, blue * 0.90f + 0.18f),
                    alpha * 0.88f);
        }
    }

    private static float[] rotate(float[] point, Shard shard) {
        float x = point[0];
        float y = point[1];
        float z = point[2];

        float cx = (float) Math.cos(shard.rotationX);
        float sx = (float) Math.sin(shard.rotationX);
        float y1 = y * cx - z * sx;
        float z1 = y * sx + z * cx;

        float cy = (float) Math.cos(shard.rotationY);
        float sy = (float) Math.sin(shard.rotationY);
        float x2 = x * cy + z1 * sy;
        float z2 = -x * sy + z1 * cy;

        float cz = (float) Math.cos(shard.rotationZ);
        float sz = (float) Math.sin(shard.rotationZ);
        float x3 = x2 * cz - y1 * sz;
        float y3 = x2 * sz + y1 * cz;

        return new float[]{x3, y3, z2};
    }

    private static void emitTriangle(
            VertexConsumer consumer,
            MatrixStack.Entry matrix,
            float[][] vertices,
            float red,
            float green,
            float blue,
            float alpha
    ) {
        put(consumer, matrix, vertices[0], red, green, blue, alpha);
        put(consumer, matrix, vertices[1], red, green, blue, alpha);
        put(consumer, matrix, vertices[2], red, green, blue, alpha);
        put(consumer, matrix, vertices[2], red, green, blue, alpha);
    }

    private static void emitQuad(
            VertexConsumer consumer,
            MatrixStack.Entry matrix,
            float[][] vertices,
            float red,
            float green,
            float blue,
            float alpha
    ) {
        for (float[] vertex : vertices) {
            put(consumer, matrix, vertex, red, green, blue, alpha);
        }
    }

    private static void put(
            VertexConsumer consumer,
            MatrixStack.Entry matrix,
            float[] position,
            float red,
            float green,
            float blue,
            float alpha
    ) {
        consumer.vertex(matrix, position[0], position[1], position[2])
                .color(red, green, blue, alpha);
    }

    private static void renderFlash(DrawContext context, RenderTickCounter tickCounter) {
        if (!ShrinkConfig.killAnimationEnabled) {
            flashStartedAtNanos = Long.MIN_VALUE;
            return;
        }
        if (flashStartedAtNanos == Long.MIN_VALUE) {
            return;
        }

        long age = System.nanoTime() - flashStartedAtNanos;
        if (age < 0L || age >= FLASH_NANOS) {
            return;
        }

        float progress = age / (float) FLASH_NANOS;
        float alpha = Math.min(0.7f,
                0.46f * (1.0f - progress) * (1.0f - progress) * ShrinkConfig.killIntensity);
        int color = (Math.round(alpha * 255.0f) << 24) | 0x00FFFFFF;

        context.fill(
                0,
                0,
                context.getScaledWindowWidth(),
                context.getScaledWindowHeight(),
                color
        );
    }

    private static float clamp01(float value) {
        return Math.max(0.0f, Math.min(1.0f, value));
    }

    private static double square(double value) {
        return value * value;
    }

    private static final class Animation {
        private final int entityId;
        private final Vec3d origin;
        private final long startedAtNanos;
        private final CompletableFuture<SkinPixels> skinPixels;
        private final List<Shard> shards;
        private long lastPhysicsAtNanos;

        private Animation(
                int entityId,
                Vec3d origin,
                long startedAtNanos,
                CompletableFuture<SkinPixels> skinPixels,
                List<Shard> shards
        ) {
            this.entityId = entityId;
            this.origin = origin;
            this.startedAtNanos = startedAtNanos;
            this.skinPixels = skinPixels;
            this.shards = shards;

            // Move each anatomically placed shard from player-local to world position.
            for (Shard shard : shards) {
                shard.y += origin.y;
                shard.x += origin.x;
                shard.z += origin.z;
            }

            this.lastPhysicsAtNanos = startedAtNanos;
        }

        private void step(World world, long now) {
            double elapsed = Math.max(0.0, Math.min(0.10,
                    (now - lastPhysicsAtNanos) / 1_000_000_000.0));
            lastPhysicsAtNanos = now;

            if (elapsed <= 0.0) {
                return;
            }

            int substeps = Math.max(1, (int) Math.ceil(elapsed / (1.0 / 120.0)));
            float dt = (float) (elapsed / substeps);

            for (int step = 0; step < substeps; step++) {
                float age = (now - startedAtNanos) / 1_000_000_000.0f;
                for (Shard shard : shards) {
                    if (age >= shard.delaySeconds) {
                        shard.integrate(world, dt);
                    }
                }
            }
        }
    }

    private static final class Shard {
        private double x;
        private double y;
        private double z;
        private double velocityX;
        private double velocityY;
        private double velocityZ;

        private final float width;
        private final float length;
        private final float thickness;

        private float rotationX;
        private float rotationY;
        private float rotationZ;
        private final float angularX;
        private final float angularY;
        private final float angularZ;

        private final float delaySeconds;
        private final int skinU;
        private final int skinV;
        private final int fallbackArgb;

        private Shard(
                double x, double y, double z,
                double velocityX, double velocityY, double velocityZ,
                float width, float length, float thickness,
                float rotationX, float rotationY, float rotationZ,
                float angularX, float angularY, float angularZ,
                float delaySeconds,
                int skinU, int skinV,
                int fallbackArgb
        ) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.velocityX = velocityX;
            this.velocityY = velocityY;
            this.velocityZ = velocityZ;
            this.width = width;
            this.length = length;
            this.thickness = thickness;
            this.rotationX = rotationX;
            this.rotationY = rotationY;
            this.rotationZ = rotationZ;
            this.angularX = angularX;
            this.angularY = angularY;
            this.angularZ = angularZ;
            this.delaySeconds = delaySeconds;
            this.skinU = skinU;
            this.skinV = skinV;
            this.fallbackArgb = fallbackArgb;
        }

        private void integrate(World world, float dt) {
            velocityY -= GRAVITY * dt;

            x += velocityX * dt;
            y += velocityY * dt;
            z += velocityZ * dt;

            rotationX += angularX * dt;
            rotationY += angularY * dt;
            rotationZ += angularZ * dt;

            // Exponential drag keeps the motion consistent across frame rates.
            float airDrag = (float) Math.pow(0.985, dt * 60.0);
            velocityX *= airDrag;
            velocityZ *= airDrag;

            float shardBottom = 0.025f;
            BlockPos below = BlockPos.ofFloored(x, y - shardBottom, z);

            // Test the actual block underneath the fragment, not the column's
            // highest heightmap point. This also behaves correctly in caves.
            if (velocityY < 0.0 && !world.getBlockState(below).isAir()) {
                double floorY = below.getY() + 1.0;
                if (y - shardBottom <= floorY) {
                    y = floorY + shardBottom;
                    velocityY = -velocityY * BOUNCE_DAMPING;
                    velocityX *= 0.70;
                    velocityZ *= 0.70;

                    if (Math.abs(velocityY) < 0.22) {
                        velocityY = 0.0;
                        velocityX *= 0.92;
                        velocityZ *= 0.92;
                    }
                }
            }

            // Rotations lose energy after landing, but keep a visible final wobble.
            if (velocityY == 0.0) {
                rotationX += angularX * dt * 0.18f;
                rotationZ += angularZ * dt * 0.18f;
            }
        }
    }

    private record SkinPixels(int width, int height, int[] argb) {
        private int colorAt(int x, int y, int fallback) {
            if (x < 0 || y < 0 || x >= width || y >= height) {
                return fallback;
            }

            int color = argb[y * width + x];
            return (color >>> 24) == 0 ? fallback : color;
        }
    }
}
