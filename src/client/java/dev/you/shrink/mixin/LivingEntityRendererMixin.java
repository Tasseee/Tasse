package dev.you.shrink.mixin;

import dev.you.shrink.MilkyGlassSkin;
import dev.you.shrink.ShrinkConfig;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.RenderLayers;
import net.minecraft.client.render.entity.state.LivingEntityRenderState;
import net.minecraft.client.render.entity.state.PlayerEntityRenderState;
import net.minecraft.client.render.entity.LivingEntityRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Uses a translucent render layer only for the local player's frosted-glass skin.
 */
@Mixin(LivingEntityRenderer.class)
public abstract class LivingEntityRendererMixin {
    @Inject(method = "getRenderLayer", at = @At("HEAD"), cancellable = true)
    private void shrink$useMilkyGlassLayer(
            LivingEntityRenderState state,
            boolean showBody,
            boolean translucent,
            boolean showOutline,
            CallbackInfoReturnable<RenderLayer> cir
    ) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (ShrinkConfig.milkyGlassSelfEnabled
                && client.player != null
                && state instanceof PlayerEntityRenderState playerState
                && playerState.id == client.player.getId()) {
            cir.setReturnValue(RenderLayers.entityTranslucent(MilkyGlassSkin.TEXTURE));
        }
    }
}
