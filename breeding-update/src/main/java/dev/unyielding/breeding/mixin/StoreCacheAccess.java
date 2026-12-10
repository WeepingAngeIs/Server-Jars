package dev.unyielding.breeding.mixin;

import com.cobblemon.mod.common.api.storage.PokemonStore;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.Map;
import java.util.UUID;

@Mixin(targets = "com.cobblemon.mod.common.api.storage.factory.FileBackedPokemonStoreFactory$StoreCache", remap = false)
public interface StoreCacheAccess {
    @Accessor("cacheMap") Map<UUID, PokemonStore<?>> unyielding$getCacheMap();
}
