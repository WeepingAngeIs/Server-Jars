package dev.unyielding.breeding.mixin;

import com.cobblemon.mod.common.api.storage.adapter.flatfile.FileStoreAdapter;
import com.cobblemon.mod.common.api.storage.factory.FileBackedPokemonStoreFactory;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.Map;
import java.util.concurrent.ExecutorService;

@Mixin(value = FileBackedPokemonStoreFactory.class, remap = false)
public interface FileStoreFactoryAccess {
    @Accessor("adapter") FileStoreAdapter<?> unyielding$getAdapter();
    @Accessor("saveExecutor") ExecutorService unyielding$getSaveExecutor();
    @Accessor("storeCaches") Map<?, ?> unyielding$getStoreCaches();
}
