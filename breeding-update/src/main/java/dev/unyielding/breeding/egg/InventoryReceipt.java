package dev.unyielding.breeding.egg;

import dev.unyielding.breeding.mixin.PlayerDataReadAccess;
import dev.unyielding.breeding.mixin.PlayerStorageAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.PlayerDataStorage;

import java.io.IOException;
import java.util.UUID;

/** Invokes the native writer and reads only its primary, never applying saved data to a player. */
final class InventoryReceipt {
    private InventoryReceipt() {}

    static void saveAndConfirm(ServerPlayer player, UUID egg, String digest, int expected) throws IOException {
        PlayerDataStorage storage = ((PlayerStorageAccess) player.server.getPlayerList()).unyielding$getPlayerIo();
        storage.save(player);
        CompoundTag saved = ((PlayerDataReadAccess) storage).unyielding$readPrimary(player, ".dat")
                .orElseThrow(() -> new IOException("Native inventory save could not be read back"));
        if (!saved.contains("Inventory", Tag.TAG_LIST)) throw new IOException("Saved inventory is incomplete");
        int count = count(player, saved.getList("Inventory", Tag.TAG_COMPOUND), egg, digest);
        if (count != expected) throw new IOException("Native inventory receipt differs from the requested egg count");
    }

    static int persistedCount(ServerPlayer player, UUID egg, String digest) throws IOException {
        PlayerDataStorage storage = ((PlayerStorageAccess) player.server.getPlayerList()).unyielding$getPlayerIo();
        CompoundTag saved = ((PlayerDataReadAccess) storage).unyielding$readPrimary(player, ".dat")
                .orElseThrow(() -> new IOException("Saved inventory cannot be reconciled"));
        if (!saved.contains("Inventory", Tag.TAG_LIST)) throw new IOException("Saved inventory is incomplete");
        return count(player, saved.getList("Inventory", Tag.TAG_COMPOUND), egg, digest);
    }

    private static int count(ServerPlayer player, ListTag inventory, UUID egg, String digest) throws IOException {
        int count = 0;
        for (Tag tag : inventory) {
            ItemStack stack = ItemStack.parse(player.registryAccess(), tag)
                    .orElseThrow(() -> new IOException("An inventory item could not be decoded"));
            if (EggService.eggId(stack).filter(egg::equals).isPresent()) {
                if (!EggService.tokenDigest(stack).equals(digest)) throw new IOException("Saved egg token payload mismatch");
                count += stack.getCount();
            }
        }
        return count;
    }
}
