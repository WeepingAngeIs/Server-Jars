package dev.anya.enhancement.menu;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

/** Per-player, temporary work tray; closing always returns all five input stacks. */
public final class ForgeBlock extends Block {
    public ForgeBlock(Properties properties) { super(properties); }

    @Override
    public MenuProvider getMenuProvider(BlockState state, Level level, BlockPos pos) {
        return new SimpleMenuProvider((id, inventory, player) -> new ForgeMenu(id, inventory,
                ContainerLevelAccess.create(level, pos)), Component.translatable("block.enhancementforge.enhancement_forge"));
    }

    @Override
    public InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!level.isClientSide && player instanceof ServerPlayer serverPlayer && !player.isSpectator())
            serverPlayer.openMenu(getMenuProvider(state, level, pos));
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}
