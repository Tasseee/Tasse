package dev.you.shrink.mixin;

import dev.you.shrink.KillAnimation;
import dev.you.shrink.MilkyGlassSkin;
import dev.you.shrink.ShrinkConfig;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.entity.PlayerEntityRenderer;
import net.minecraft.client.render.entity.state.PlayerEntityRenderState;
import net.minecraft.entity.PlayerLikeEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Replaces the local player's skin material with frosted glass while leaving
 * vanilla player geometry, pose, movement and animations intact.
 */
@Mixin(PlayerEntityRenderer.class)
public abstract class PlayerEntityRendererMixin {
    @Inject(method = "updateRenderState", at = @At("TAIL"))
    private void shrink$hideShatteredPlayer(
            PlayerLikeEntity player,
            PlayerEntityRenderState state,
            float tickProgress,
            CallbackInfo ci
    ) {
        if (player instanceof PlayerEntity playerEntity
                && KillAnimation.isAnimatingPlayer(playerEntity.getId())) {
            state.invisible = true;
        }
    }

    @Inject(method = "updateRenderState", at = @At("TAIL"))
    private void shrink$hideOwnSkinLayers(
            PlayerLikeEntity player,
            PlayerEntityRenderState state,
            float tickProgress,
            CallbackInfo ci
    ) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (!ShrinkConfig.milkyGlassSelfEnabled || player != client.player) {
            return;
        }

        // Keep the player's vanilla 3D body and animations, but remove every
        // extra skin overlay so no original clothing/face pixels are recognizable.
        state.hatVisible = false;
        state.jacketVisible = false;
        state.leftSleeveVisible = false;
        state.rightSleeveVisible = false;
        state.leftPantsLegVisible = false;
        state.rightPantsLegVisible = false;
        state.capeVisible = false;
    }

    @Inject(method = "getTexture", at = @At("HEAD"), cancellable = true)
    private void shrink$replaceOwnSkin(
            PlayerEntityRenderState state,
            CallbackInfoReturnable<Identifier> cir
    ) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (ShrinkConfig.milkyGlassSelfEnabled
                && client.player != null
                && state.id == client.player.getId()) {
            cir.setReturnValue(MilkyGlassSkin.TEXTURE);
        }
    }

    @Inject(method = "shouldRenderFeatures", at = @At("HEAD"), cancellable = true)
    private void shrink$hideLocalEquipmentAndCape(
            PlayerEntityRenderState state,
            CallbackInfoReturnable<Boolean> cir
    ) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (ShrinkConfig.milkyGlassSelfEnabled
                && client.player != null
                && state.id == client.player.getId()) {
            // The glass silhouette stays clean: no armor, cape or skin accessories
            // are drawn over it. Custom wings and halo are rendered separately.
            cir.setReturnValue(false);
        }
    }

    @ModifyVariable(
            method = "renderRightArm",
            at = @At("HEAD"),
            argsOnly = true,
            ordinal = 0
    )
    private Identifier shrink$replaceFirstPersonRightArm(Identifier original) {
        return ShrinkConfig.milkyGlassSelfEnabled ? MilkyGlassSkin.TEXTURE : original;
    }

    @ModifyVariable(
            method = "renderLeftArm",
            at = @At("HEAD"),
            argsOnly = true,
            ordinal = 0
    )
    private Identifier shrink$replaceFirstPersonLeftArm(Identifier original) {
        return ShrinkConfig.milkyGlassSelfEnabled ? MilkyGlassSkin.TEXTURE : original;
    }
}
