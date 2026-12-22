package de.example.goldtrail;

import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.util.math.Vec3d;

import java.util.ArrayDeque;
import java.util.Deque;

public final class GoldenTrailManager {

    public static final long LIFETIME_NANOS = 720_000_000L;
    public static final long DRAW_GROW_NANOS = 185_000_000L;

    private static final int MAX_TRAILS = 5;
    private static final Deque<SlashTrail> ACTIVE =
            new ArrayDeque<>();

    private GoldenTrailManager() {}

    public static void spawn(MinecraftClient client, float tickProgress) {

        PlayerEntity player = client.player;

        if (player == null || client.world == null) {
            return;
        }

        ItemStack held = player.getMainHandStack();

        // Use the same between-tick position and rotation as the world renderer.
        Vec3d forward = player.getRotationVec(tickProgress).normalize();

        Vec3d worldUp = new Vec3d(0, 1, 0);
        Vec3d right = forward.crossProduct(worldUp);

        if (right.lengthSquared() < 1.0E-6) {
            right = new Vec3d(1, 0, 0);
        } else {
            right = right.normalize();
        }

        Vec3d up = right.crossProduct(forward).normalize();

        Vec3d currentPos = new Vec3d(player.getX(), player.getY(), player.getZ());
        Vec3d interpolatedOffset = player.getLerpedPos(tickProgress).subtract(currentPos);
        Vec3d origin = player.getEyePos()
                .add(interpolatedOffset)
                .add(forward.multiply(0.78))
                .add(up.multiply(-0.12));

        float size = ItemSizeResolver.resolve(held);

        SlashTrail trail = new SlashTrail(
                System.nanoTime(),
                origin,
                forward,
                right,
                up,
                size
        );

        while (ACTIVE.size() >= MAX_TRAILS) {
            ACTIVE.removeFirst();
        }

        ACTIVE.addLast(trail);
    }

    static Deque<SlashTrail> activeTrails() {
        return ACTIVE;
    }

    public record SlashTrail(
            long startedAtNanos,
            Vec3d origin,
            Vec3d forward,
            Vec3d right,
            Vec3d up,
            float size
    ) {

        Vec3d point(double progress) {

            double angle =
                    (progress - 0.5) * Math.PI * 0.98;

            double radius = 0.70 * size;

            double side = Math.sin(angle) * radius * 1.05;

            double height =
                    (Math.cos(angle) - 0.44) * radius;

            double slant = side * 0.18;

            return origin
                    .add(right.multiply(side))
                    .add(up.multiply(height + slant))
                    .add(forward.multiply(
                            Math.sin(angle) * 0.035
                    ));
        }
    }
}
