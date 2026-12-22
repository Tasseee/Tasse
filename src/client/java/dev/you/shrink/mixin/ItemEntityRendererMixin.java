package dev.you.shrink.mixin;

import dev.you.shrink.ShrinkConfig;
import net.minecraft.client.render.entity.ItemEntityRenderer;
import net.minecraft.client.render.entity.state.ItemEntityRenderState;
import net.minecraft.entity.ItemEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Gives dropped item models a fine white silhouette outline.
 *
 * This uses the vanilla item model outline path, so the border follows the
 * actual baked item geometry rather than the item's rectangular entity box.
 */
@Mixin(ItemEntityRenderer.class)
public abstract class ItemEntityRendererMixin {
    @Inject(method = "updateRenderState", at = @At("TAIL"))
    private void shrink$addDroppedItemOutline(
            ItemEntity itemEntity,
            ItemEntityRenderState state,
            float tickProgress,
            CallbackInfo ci
    ) {
        if (ShrinkConfig.droppedItemOutlineEnabled && !state.invisible) {
            // Opaque white; the vanilla outline post-process keeps the edge thin.
            state.outlineColor = 0xFFFFFFFF;
        }
    }
}
