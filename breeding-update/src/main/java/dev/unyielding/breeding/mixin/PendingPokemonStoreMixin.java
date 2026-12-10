package dev.unyielding.breeding.mixin;

import com.cobblemon.mod.common.api.storage.BottomlessPosition;
import com.cobblemon.mod.common.api.storage.BottomlessStore;
import com.cobblemon.mod.common.api.storage.PokemonStore;
import com.cobblemon.mod.common.api.storage.StorePosition;
import com.cobblemon.mod.common.api.storage.party.PartyPosition;
import com.cobblemon.mod.common.api.storage.party.PartyStore;
import com.cobblemon.mod.common.api.storage.party.PlayerPartyStore;
import com.cobblemon.mod.common.api.storage.pc.PCBox;
import com.cobblemon.mod.common.api.storage.pc.PCPosition;
import com.cobblemon.mod.common.api.storage.pc.PCStore;
import com.cobblemon.mod.common.api.pokemon.PokemonSortMode;
import com.cobblemon.mod.common.pokemon.Pokemon;
import dev.unyielding.breeding.egg.EggService;
import dev.unyielding.breeding.PendingGuards;
import kotlin.Unit;
import kotlin.jvm.functions.Function1;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

/** Keep only an unacknowledged hatchling in its recorded native storage destination. */
@Mixin(value = PokemonStore.class, remap = false)
public abstract class PendingPokemonStoreMixin {
    @Inject(method = "add(Lcom/cobblemon/mod/common/pokemon/Pokemon;)Z", at = @At("HEAD"), cancellable = true, require = 1)
    private void unyielding$breeding$add(Pokemon pokemon, CallbackInfoReturnable<Boolean> ci) {
        if (EggService.blocksMutation(pokemon)) ci.setReturnValue(false);
    }

    @Inject(method = "set(Lcom/cobblemon/mod/common/api/storage/StorePosition;Lcom/cobblemon/mod/common/pokemon/Pokemon;)V",
            at = @At("HEAD"), cancellable = true, require = 1)
    private void unyielding$breeding$set(StorePosition position, Pokemon pokemon, CallbackInfo ci) {
        if (EggService.blocksMutation(pokemon) || EggService.blocksPosition((PokemonStore<?>)(Object)this, position)) ci.cancel();
    }

    @Inject(method = "swap(Lcom/cobblemon/mod/common/api/storage/StorePosition;Lcom/cobblemon/mod/common/api/storage/StorePosition;)V",
            at = @At("HEAD"), cancellable = true, require = 1)
    private void unyielding$breeding$swap(StorePosition first, StorePosition second, CallbackInfo ci) {
        PokemonStore<?> store = (PokemonStore<?>)(Object)this;
        if (EggService.blocksPosition(store, first) || EggService.blocksPosition(store, second)) ci.cancel();
    }

    @Inject(method = "move(Lcom/cobblemon/mod/common/pokemon/Pokemon;Lcom/cobblemon/mod/common/api/storage/StorePosition;)V",
            at = @At("HEAD"), cancellable = true, require = 1)
    private void unyielding$breeding$move(Pokemon pokemon, StorePosition position, CallbackInfo ci) {
        if (EggService.blocksMutation(pokemon) || EggService.blocksPosition((PokemonStore<?>)(Object)this, position)) ci.cancel();
    }

    @Inject(method = "remove(Lcom/cobblemon/mod/common/api/storage/StorePosition;)Z", at = @At("HEAD"), cancellable = true, require = 1)
    private void unyielding$breeding$removePosition(StorePosition position, CallbackInfoReturnable<Boolean> ci) {
        if (EggService.blocksPosition((PokemonStore<?>)(Object)this, position)) ci.setReturnValue(false);
    }

    @Inject(method = "remove(Lcom/cobblemon/mod/common/pokemon/Pokemon;)Z", at = @At("HEAD"), cancellable = true, require = 1)
    private void unyielding$breeding$remove(Pokemon pokemon, CallbackInfoReturnable<Boolean> ci) {
        if (EggService.blocksMutation(pokemon)) ci.setReturnValue(false);
    }
}

/** These overrides can do work before delegating to PokemonStore; guard them at entry. */
@Mixin(value = PartyStore.class, remap = false)
abstract class PendingPartyStoreMixin {
    @Inject(method = {
            "set(Lcom/cobblemon/mod/common/api/storage/party/PartyPosition;Lcom/cobblemon/mod/common/pokemon/Pokemon;)V",
            "setAtPosition(Lcom/cobblemon/mod/common/api/storage/party/PartyPosition;Lcom/cobblemon/mod/common/pokemon/Pokemon;)V"},
            at = @At("HEAD"), cancellable = true, require = 2)
    private void unyielding$breeding$set(PartyPosition position, Pokemon pokemon, CallbackInfo ci) {
        if (EggService.blocksMutation(pokemon) || EggService.blocksPosition((PartyStore)(Object)this, position)) ci.cancel();
    }

    @Inject(method = "swap(Lcom/cobblemon/mod/common/api/storage/party/PartyPosition;Lcom/cobblemon/mod/common/api/storage/party/PartyPosition;)V",
            at = @At("HEAD"), cancellable = true, require = 1)
    private void unyielding$breeding$swap(PartyPosition first, PartyPosition second, CallbackInfo ci) {
        PartyStore store = (PartyStore)(Object)this;
        if (EggService.blocksPosition(store, first) || EggService.blocksPosition(store, second)) ci.cancel();
    }

    @Inject(method = "remove(Lcom/cobblemon/mod/common/pokemon/Pokemon;)Z", at = @At("HEAD"), cancellable = true, require = 1)
    private void unyielding$breeding$remove(Pokemon pokemon, CallbackInfoReturnable<Boolean> ci) {
        if (EggService.blocksMutation(pokemon)) ci.setReturnValue(false);
    }

    @Inject(method = "clearParty", at = @At("HEAD"), cancellable = true, require = 1)
    private void unyielding$breeding$clear(CallbackInfo ci) {
        if (PendingGuards.any((PartyStore)(Object)this)) ci.cancel();
    }
}

@Mixin(value = PlayerPartyStore.class, remap = false)
abstract class PendingPlayerPartyStoreMixin {
    @Inject(method = "add(Lcom/cobblemon/mod/common/pokemon/Pokemon;)Z", at = @At("HEAD"), cancellable = true, require = 1)
    private void unyielding$breeding$add(Pokemon pokemon, CallbackInfoReturnable<Boolean> ci) {
        if (EggService.blocksMutation(pokemon)) ci.setReturnValue(false);
    }

    @Inject(method = "set(Lcom/cobblemon/mod/common/api/storage/party/PartyPosition;Lcom/cobblemon/mod/common/pokemon/Pokemon;)V",
            at = @At("HEAD"), cancellable = true, require = 1)
    private void unyielding$breeding$set(PartyPosition position, Pokemon pokemon, CallbackInfo ci) {
        if (EggService.blocksMutation(pokemon) || EggService.blocksPosition((PlayerPartyStore)(Object)this, position)) ci.cancel();
    }

    @Inject(method = "swap(Lcom/cobblemon/mod/common/api/storage/party/PartyPosition;Lcom/cobblemon/mod/common/api/storage/party/PartyPosition;)V",
            at = @At("HEAD"), cancellable = true, require = 1)
    private void unyielding$breeding$swap(PartyPosition first, PartyPosition second, CallbackInfo ci) {
        PlayerPartyStore store = (PlayerPartyStore)(Object)this;
        if (EggService.blocksPosition(store, first) || EggService.blocksPosition(store, second)) ci.cancel();
    }
}

@Mixin(value = PCStore.class, remap = false)
abstract class PendingPCStoreMixin {
    @Inject(method = {
            "set(Lcom/cobblemon/mod/common/api/storage/pc/PCPosition;Lcom/cobblemon/mod/common/pokemon/Pokemon;)V",
            "setAtPosition(Lcom/cobblemon/mod/common/api/storage/pc/PCPosition;Lcom/cobblemon/mod/common/pokemon/Pokemon;)V"},
            at = @At("HEAD"), cancellable = true, require = 2)
    private void unyielding$breeding$set(PCPosition position, Pokemon pokemon, CallbackInfo ci) {
        if (EggService.blocksMutation(pokemon) || EggService.blocksPosition((PCStore)(Object)this, position)) ci.cancel();
    }

    @Inject(method = "swap(Lcom/cobblemon/mod/common/api/storage/pc/PCPosition;Lcom/cobblemon/mod/common/api/storage/pc/PCPosition;)V",
            at = @At("HEAD"), cancellable = true, require = 1)
    private void unyielding$breeding$swap(PCPosition first, PCPosition second, CallbackInfo ci) {
        PCStore store = (PCStore)(Object)this;
        if (EggService.blocksPosition(store, first) || EggService.blocksPosition(store, second)) ci.cancel();
    }

    @Inject(method = "remove(Lcom/cobblemon/mod/common/pokemon/Pokemon;)Z", at = @At("HEAD"), cancellable = true, require = 1)
    private void unyielding$breeding$remove(Pokemon pokemon, CallbackInfoReturnable<Boolean> ci) {
        if (EggService.blocksMutation(pokemon)) ci.setReturnValue(false);
    }

    @Inject(method = "relocateEvictedBoxPokemon", at = @At("HEAD"), cancellable = true, require = 1)
    private void unyielding$breeding$relocate(Pokemon pokemon, CallbackInfo ci) {
        if (EggService.blocksMutation(pokemon)) ci.cancel();
    }

    @Inject(method = "resize", at = @At("HEAD"), cancellable = true, require = 1)
    private void unyielding$breeding$resize(int size, boolean emit,
                                          Function1<? super Pokemon, Unit> onEvicted, CallbackInfo ci) {
        if (PendingGuards.any((PCStore)(Object)this)) ci.cancel();
    }

    @Inject(method = "removeListOfBoxes", at = @At("HEAD"), cancellable = true, require = 1)
    private void unyielding$breeding$removeBoxes(List<? extends PCBox> boxes, boolean emit,
                                               Function1<? super Pokemon, Unit> onEvicted, CallbackInfo ci) {
        for (PCBox box : boxes) if (PendingGuards.any(box)) { ci.cancel(); return; }
    }

    @Inject(method = "clearPC", at = @At("HEAD"), cancellable = true, require = 1)
    private void unyielding$breeding$clear(CallbackInfo ci) {
        PCStore store = (PCStore)(Object)this;
        if (PendingGuards.any(store) || PendingGuards.any(store.getBackupStore())) ci.cancel();
    }
}

@Mixin(value = PCBox.class, remap = false)
abstract class PendingPCBoxMixin {
    @Inject(method = "set(ILcom/cobblemon/mod/common/pokemon/Pokemon;)V", at = @At("HEAD"), cancellable = true, require = 1)
    private void unyielding$breeding$set(int slot, Pokemon pokemon, CallbackInfo ci) {
        PCBox box = (PCBox)(Object)this;
        if (EggService.blocksMutation(pokemon) || (slot >= 0 && slot < 30 && EggService.blocksMutation(box.get(slot)))) ci.cancel();
    }

    @Inject(method = "sort", at = @At("HEAD"), cancellable = true, require = 1)
    private void unyielding$breeding$sort(PokemonSortMode mode, boolean descending, CallbackInfo ci) {
        if (PendingGuards.any((PCBox)(Object)this)) ci.cancel();
    }
}

@Mixin(value = BottomlessStore.class, remap = false)
abstract class PendingBottomlessStoreMixin {
    @Inject(method = "setAtPosition(Lcom/cobblemon/mod/common/api/storage/BottomlessPosition;Lcom/cobblemon/mod/common/pokemon/Pokemon;)V",
            at = @At("HEAD"), cancellable = true, require = 1)
    private void unyielding$breeding$set(BottomlessPosition position, Pokemon pokemon, CallbackInfo ci) {
        if (EggService.blocksMutation(pokemon) || EggService.blocksPosition((BottomlessStore)(Object)this, position)) ci.cancel();
    }
}

