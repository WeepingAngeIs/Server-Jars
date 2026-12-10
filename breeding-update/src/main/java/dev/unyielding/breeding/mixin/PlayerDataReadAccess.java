package dev.unyielding.breeding.mixin;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.storage.PlayerDataStorage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

import java.util.Optional;

@Mixin(PlayerDataStorage.class)
public interface PlayerDataReadAccess {
    @Invoker("load") Optional<CompoundTag> unyielding$readPrimary(Player player, String suffix);
}
