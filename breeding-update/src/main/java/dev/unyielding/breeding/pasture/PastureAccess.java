package dev.unyielding.breeding.pasture;

import com.cobblemon.mod.common.api.pasture.PasturePermissionControllers;
import com.cobblemon.mod.common.block.entity.PokemonPastureBlockEntity;
import com.cobblemon.mod.common.util.PlayerExtensionsKt;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

/** Uses existing interaction protections; this class never changes a claim or a native permission. */
final class PastureAccess {
    private PastureAccess() {}

    static void action(ServerPlayer player, ServerLevel level, PokemonPastureBlockEntity pasture) {
        if (player.isSpectator() || player.serverLevel() != level || PlayerExtensionsKt.isInBattle(player))
            throw new IllegalArgumentException("You cannot use pasture breeding right now.");
        BlockPos pos = pasture.getBlockPos();
        if (!pos.closerToCenterThan(player.position(), 10.0))
            throw new IllegalArgumentException("Move closer and reopen this pasture.");
        nativePermission(player, level, pasture);
        var event = new PlayerInteractEvent.RightClickBlock(player, InteractionHand.MAIN_HAND, pos,
                new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false));
        // This is a pasture control, not another use of a held axe/hoe/shovel. In particular,
        // Unyielding's Ultimine listener ignores item-disabled checks instead of changing nearby blocks.
        event.setUseItem(TriState.FALSE);
        NeoForge.EVENT_BUS.post(event);
        if (event.isCanceled() || event.getUseBlock() == TriState.FALSE)
            throw new IllegalArgumentException("You do not have permission to use this pasture here.");
    }

    static void progress(ServerPlayer player, ServerLevel level, PokemonPastureBlockEntity pasture) {
        if (player.isSpectator()) throw new IllegalArgumentException("Breeding pauses while its owner is a spectator.");
        nativePermission(player, level, pasture);
        if (!claimAccess(player, level, pasture.getBlockPos()))
            throw new IllegalArgumentException("Breeding pauses here until claim permissions allow using this pasture.");
    }

    private static void nativePermission(ServerPlayer player, ServerLevel level, PokemonPastureBlockEntity pasture) {
        var permissions = PasturePermissionControllers.permit(player, pasture);
        if (!permissions.getCanPasture() || permissions.getMaxPokemon() < 2
                || !level.mayInteract(player, pasture.getBlockPos()))
            throw new IllegalArgumentException("You do not have permission to breed a pair in this pasture.");
    }

    private static boolean claimAccess(ServerPlayer player, ServerLevel level, BlockPos pos) {
        if (!ModList.get().isLoaded("openpartiesandclaims")) return true;
        try {
            Class<?> api = Class.forName("xaero.pac.common.server.api.OpenPACServerAPI");
            Object instance = api.getMethod("get", net.minecraft.server.MinecraftServer.class)
                    .invoke(null, player.getServer());
            Object protection = api.getMethod("getChunkProtection").invoke(instance);
            Class<?> contract = Class.forName("xaero.pac.common.server.claims.protection.api.IChunkProtectionAPI");
            // Public OPAC simulation checks the pasture's block-specific exceptions too. It
            // intentionally excludes full protection passes; background progress therefore
            // pauses for a full-pass-only user, without granting or caching claim access.
            Object denied;
            try {
                denied = contract.getMethod("onBlockInteraction", net.minecraft.world.entity.Entity.class,
                                InteractionHand.class, ItemStack.class, ServerLevel.class, BlockPos.class,
                                Direction.class, boolean.class, boolean.class, boolean.class)
                        .invoke(protection, player, InteractionHand.MAIN_HAND, ItemStack.EMPTY, level, pos,
                                Direction.UP, false, false, true);
            } catch (NoSuchMethodException olderApi) {
                denied = contract.getMethod("onBlockInteraction", net.minecraft.world.entity.Entity.class,
                                InteractionHand.class, ItemStack.class, ServerLevel.class, BlockPos.class,
                                Direction.class, boolean.class, boolean.class)
                        .invoke(protection, player, InteractionHand.MAIN_HAND, ItemStack.EMPTY, level, pos,
                                Direction.UP, false, false);
            }
            return Boolean.FALSE.equals(denied);
        } catch (ReflectiveOperationException | LinkageError | RuntimeException unavailable) {
            return false;
        }
    }
}
