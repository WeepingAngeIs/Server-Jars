package dev.anya.enhancement.client.mixin;

import dev.anya.enhancement.client.WeaponEffects;
import dev.anya.enhancement.core.EnhancementData;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Listed in the client section only: never applied on a dedicated server. */
@Mixin(ItemStack.class)
abstract class EnhancedWeaponGlintMixin {
    @Inject(method = "hasFoil", at = @At("RETURN"), cancellable = true)
    private void enhancementforge$occasionalShine(CallbackInfoReturnable<Boolean> callback) {
        ItemStack stack = (ItemStack) (Object) this;
        if (EnhancementData.level(stack) >= 7) {
            callback.setReturnValue(WeaponEffects.shine(stack));
        }
    }
}
