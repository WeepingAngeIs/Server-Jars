package dev.unyielding.breedingreview.mixin;

import dev.unyielding.breedingreview.ServerChecks;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import net.minecraft.core.RegistryAccess;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Test mod only: preserve real native writes, hold one delivery acknowledgement until process restart. */
@Mixin(targets = "dev.unyielding.breeding.egg.NativeStoreReceipt", remap = false)
public abstract class ReceiptGap {
    @Inject(method = "saveAndRead", at = @At("RETURN"), cancellable = true, require = 1)
    private static void holdCompletion(List<?> handles, RegistryAccess registries,
                                       CallbackInfoReturnable<CompletableFuture<?>> returned) {
        if (!ServerChecks.holdThisReceipt()) return;
        CompletableFuture<?> original = returned.getReturnValue();
        CompletableFuture<Object> held = new CompletableFuture<>();
        original.whenComplete((receipt, failure) -> {
            if (failure != null) {
                ServerChecks.receiptFailure = failure;
                held.completeExceptionally(failure);
            } else ServerChecks.nativeSaveCompleted = true;
        });
        // No raw store writes, no alternative child, no production fault flag.
        // The original future finishes native save/readback; only its caller's acknowledgement is withheld.
        returned.setReturnValue(held);
    }
}
