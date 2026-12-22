package de.example.goldtrail.mixin;

import de.example.goldtrail.GoldenTrailManager;
import net.minecraft.client.MinecraftClient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(MinecraftClient.class)
public abstract class MinecraftClientMixin {

    @Inject(method = "doAttack", at = @At("RETURN"))
    private void goldenswingtrail$onAttack(
            CallbackInfoReturnable<Boolean> cir) {

        if (Boolean.TRUE.equals(cir.getReturnValue())) {
            MinecraftClient client = (MinecraftClient) (Object) this;
            GoldenTrailManager.spawn(client);
        }
    }
}
