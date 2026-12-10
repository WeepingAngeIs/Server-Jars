package dev.unyielding.breeding.mixin;

import com.cobblemon.mod.common.api.events.pokemon.HatchEggEvent;
import dev.unyielding.breeding.egg.HatchScope;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Preserve the old handlers for every event except this service's exact scoped object. */
@Mixin(targets = "com.uwustudio.ivrebalance.EggIvHandler", remap = false)
public abstract class FinalizedEggIvMixin {
    @Inject(method = "lambda$register$0", at = @At("HEAD"), cancellable = true, require = 1)
    private static void unyielding$preserveFinalizedPre(HatchEggEvent.Pre event, CallbackInfo ci) {
        if (HatchScope.isFinalizedEvent(event)) ci.cancel();
    }
    @Inject(method = "lambda$register$1", at = @At("HEAD"), cancellable = true, require = 1)
    private static void unyielding$preserveFinalizedPost(HatchEggEvent.Post event, CallbackInfo ci) {
        if (HatchScope.isFinalizedEvent(event)) ci.cancel();
    }
}
