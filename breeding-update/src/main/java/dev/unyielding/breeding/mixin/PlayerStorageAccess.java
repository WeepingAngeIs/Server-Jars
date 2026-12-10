package dev.unyielding.breeding.mixin;

import net.minecraft.server.players.PlayerList;
import net.minecraft.world.level.storage.PlayerDataStorage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(PlayerList.class)
public interface PlayerStorageAccess {
    @Accessor("playerIo") PlayerDataStorage unyielding$getPlayerIo();
}
