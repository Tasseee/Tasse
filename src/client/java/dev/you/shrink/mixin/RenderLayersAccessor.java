package dev.you.shrink.mixin;

import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.RenderLayers;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * The debug filled-box layer is the built-in untextured position/color layer.
 * Its field is private in Yarn 1.21.11, so expose it through a Mixin accessor.
 */
@Mixin(RenderLayers.class)
public interface RenderLayersAccessor {
    @Accessor("DEBUG_FILLED_BOX")
    static RenderLayer shrink$getDebugFilledBox() {
        throw new AssertionError("Mixin accessor was not transformed");
    }
}
