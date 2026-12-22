package de.example.goldtrail.mixin;

import de.example.goldtrail.GoldenTrailManager;
import net.minecraft.client.MinecraftClient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(MinecraftClient.class)
public abstract class MinecraftClientMixin {

    /*
     * doAttack is entered for the left-click action before Minecraft decides
     * whether the crosshair points at an entity/block. Spawning at HEAD means
     * a swing into empty air gets the same cosmetic trail as a hit.
     */
    @Inject(method = "doAttack", at = @At("HEAD"))
    private void goldenswingtrail$onAttack(
            CallbackInfoReturnable<Boolean> cir) {

        MinecraftClient client = (MinecraftClient) (Object) this;
        float tickProgress = client.getRenderTickCounter().getTickProgress(false);
        GoldenTrailManager.spawn(client, tickProgress);
    }
}
