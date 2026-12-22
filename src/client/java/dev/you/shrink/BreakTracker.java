package dev.you.shrink;

import net.minecraft.block.BlockState;
import net.minecraft.block.MapColor;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.BlockView;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Tracks locally broken blocks for the short visual shrink animation.
 *
 * All timestamps use System.nanoTime(), so the animation duration is independent
 * of the client's tick rate and wall-clock changes.
 */
public final class BreakTracker {
    public static final long ANIMATION_DURATION_NANOS = 400_000_000L;

    private final Map<BlockPos, BreakAnimation> animations = new HashMap<>();

    /**
     * Starts an animation using the block's map color captured before it is
     * removed from the client world.
     */
    public synchronized void start(BlockPos pos, BlockState state, BlockView world) {
        if (state == null || state.isAir()) {
            return;
        }

        BlockPos immutablePos = new BlockPos(pos.getX(), pos.getY(), pos.getZ());
        int rgb = state.getMapColor(world, immutablePos)
                .getRenderColor(MapColor.Brightness.NORMAL);

        animations.put(
                immutablePos,
                new BreakAnimation(immutablePos, rgb, System.nanoTime())
        );
    }

    /**
     * Returns a stable snapshot and removes animations that have completed.
     */
    public synchronized List<BreakAnimation> getActiveAnimations(long nowNanos) {
        animations.entrySet().removeIf(entry ->
                nowNanos - entry.getValue().startedAtNanos() >= ANIMATION_DURATION_NANOS
        );

        return List.copyOf(new ArrayList<>(animations.values()));
    }

    public synchronized void clear() {
        animations.clear();
    }

    public record BreakAnimation(BlockPos pos, int rgb, long startedAtNanos) {
    }
}
