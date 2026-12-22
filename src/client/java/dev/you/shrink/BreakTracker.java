package dev.you.shrink;

import net.minecraft.block.BlockState;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.BlockView;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Captures the exact block state before the client removes it.
 * The state is kept for the animation so the block renderer can draw its
 * original baked model and atlas texture after the world block is gone.
 */
public final class BreakTracker {
    public static final long ANIMATION_DURATION_NANOS = 720_000_000L;

    private final Map<BlockPos, BreakAnimation> animations = new HashMap<>();

    public synchronized void start(BlockPos pos, BlockState state, BlockView world) {
        if (state == null || state.isAir()) {
            return;
        }

        BlockPos immutablePos = new BlockPos(pos.getX(), pos.getY(), pos.getZ());
        animations.put(
                immutablePos,
                new BreakAnimation(immutablePos, state, System.nanoTime())
        );
    }

    public synchronized List<BreakAnimation> getActiveAnimations(long nowNanos) {
        animations.entrySet().removeIf(entry ->
                nowNanos - entry.getValue().startedAtNanos() >= ANIMATION_DURATION_NANOS
        );

        return List.copyOf(new ArrayList<>(animations.values()));
    }

    public synchronized void clear() {
        animations.clear();
    }

    public record BreakAnimation(BlockPos pos, BlockState state, long startedAtNanos) {
    }
}
