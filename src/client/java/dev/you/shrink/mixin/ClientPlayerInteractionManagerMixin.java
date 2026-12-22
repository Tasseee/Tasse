package dev.you.shrink.mixin;

import dev.you.shrink.ShrinkClient;
import dev.you.shrink.SwingTrail;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.entity.Entity;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerInteractionManager;
import net.minecraft.block.BlockState;
import net.minecraft.util.math.BlockPos;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Captures the block state around the local interaction manager's successful
 * breakBlock call. This is driven by the local player's interaction, not by
 * observing server block-update packets.
 */
@Mixin(ClientPlayerInteractionManager.class)
public abstract class ClientPlayerInteractionManagerMixin {
    @Shadow
    @Final
    private MinecraftClient client;

    @Unique
    private BlockPos shrink$capturedPos;

    @Unique
    private BlockState shrink$capturedState;

    @Inject(method = "breakBlock", at = @At("HEAD"))
    private void shrink$captureBeforeBreak(
            BlockPos pos,
            CallbackInfoReturnable<Boolean> cir
    ) {
        if (client.world == null) {
            shrink$capturedPos = null;
            shrink$capturedState = null;
            return;
        }

        shrink$capturedPos = new BlockPos(pos.getX(), pos.getY(), pos.getZ());
        shrink$capturedState = client.world.getBlockState(pos);
    }

    @Inject(method = "breakBlock", at = @At("RETURN"))
    private void shrink$recordSuccessfulBreak(
            BlockPos pos,
            CallbackInfoReturnable<Boolean> cir
    ) {
        if (Boolean.TRUE.equals(cir.getReturnValue())
                && client.world != null
                && shrink$capturedPos != null
                && shrink$capturedState != null) {
            ShrinkClient.BREAK_TRACKER.start(
                    shrink$capturedPos,
                    shrink$capturedState,
                    client.world
            );
        }

        shrink$capturedPos = null;
        shrink$capturedState = null;
    }

    // PRÜFEN: Yarn 1.21.11 ClientPlayerInteractionManager.attackEntity
    // is the client-side player attack hook; only the local player starts a trail.
    @Inject(method = "attackEntity", at = @At("HEAD"))
    private void shrink$onLocalAttack(
            net.minecraft.entity.player.PlayerEntity player,
            Entity target,
            CallbackInfo ci
    ) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (player == client.player && player instanceof ClientPlayerEntity localPlayer) {
            SwingTrail.start(localPlayer);
        }
    }

}
