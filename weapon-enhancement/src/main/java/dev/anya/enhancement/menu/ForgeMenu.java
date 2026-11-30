package dev.anya.enhancement.menu;

import dev.anya.enhancement.EnhancementForge;
import dev.anya.enhancement.core.EnhancementData;
import dev.anya.enhancement.core.EnhancementEngine;
import dev.anya.enhancement.config.EnhancementConfig;
import java.math.BigDecimal;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

public final class ForgeMenu extends AbstractContainerMenu {
    public static final int WEAPON = 0, MATERIAL = 1, LAPIS = 2, CATALYST = 3, UNLOCK = 4;
    public static final int DATA_COUNT = 21;
    private final ContainerLevelAccess access;
    private final Player owner;
    private final ContainerData data = new SimpleContainerData(DATA_COUNT);
    private Quote advertised;
    private ItemStack[] quotedInputs;
    private int revision = 1;
    private record Quote(int target, double success, double downgrade, int material, int lapis, int xp,
                         double damage, String materialId, boolean unlock, String pool, String catalysts,
                         String styleWeights, String unlockItem) {}
    private Quote quote(EnhancementEngine.Preview p) {
        return new Quote(p.targetTier(), p.successChance(), p.downgradeChance(), p.materialCost(),
                p.lapisCost(), p.xpCost(), p.damageBonus(), p.materialId(), p.needsUnlock(),
                EnhancementConfig.enchantmentPool().toString(), EnhancementConfig.catalysts().toString(),
                EnhancementConfig.styleWeights().toString(), EnhancementConfig.unlockItemId());
    }
    private final SimpleContainer inputs = new SimpleContainer(5) {
        @Override public void setChanged() { super.setChanged(); ForgeMenu.this.slotsChanged(this); }
    };

    public ForgeMenu(int id, Inventory inventory) { this(id, inventory, ContainerLevelAccess.NULL); }
    public ForgeMenu(int id, Inventory inventory, ContainerLevelAccess access) {
        super(EnhancementForge.FORGE_MENU.get(), id);
        this.owner = inventory.player;
        this.access = access;
        int[] xs = {26, 76, 126, 176, 226};
        for (int i = 0; i < 5; i++) {
            final int index = i;
            addSlot(new Slot(inputs, i, xs[i], 37) {
                @Override public int getMaxStackSize() { return index == WEAPON ? 1 : 64; }
                @Override public boolean mayPlace(ItemStack stack) {
                    if (index == WEAPON) return EnhancementEngine.isWeapon(stack.copyWithCount(1));
                    if (index == MATERIAL) return stack.is(Items.IRON_INGOT) || stack.is(EnhancementForge.FLUORITE.get());
                    if (index == LAPIS) return stack.is(Items.LAPIS_LAZULI);
                    return true; // Server configuration can name arbitrary modded catalysts/unlock items.
                }
            });
        }
        for (int row = 0; row < 3; row++) for (int col = 0; col < 9; col++)
            addSlot(new Slot(inventory, col + row * 9 + 9, 53 + col * 18, 151 + row * 18));
        for (int col = 0; col < 9; col++) addSlot(new Slot(inventory, col, 53 + col * 18, 209));
        addDataSlots(data);
        updatePreview();
    }

    public Container inputs() { return inputs; }
    public int value(int index) { return data.get(index); }
    /** This opaque revision is sent with an action; the client cannot choose its economics. */
    public int quoteRevision() { return data.get(20); }
    public double decimal(int lowIndex) {
        long bits = Integer.toUnsignedLong(data.get(lowIndex)) | ((long)data.get(lowIndex + 1) << 32);
        return Double.longBitsToDouble(bits);
    }
    private void setDecimal(int lowIndex, double value) {
        long bits = Double.doubleToLongBits(value);
        data.set(lowIndex, (int) bits);
        data.set(lowIndex + 1, (int)(bits >>> 32));
    }
    private void updatePreview() {
        if (owner == null || owner.level().isClientSide) return;
        var p = EnhancementEngine.preview(owner, inputs);
        data.set(0, EnhancementData.level(inputs.getItem(0)));
        data.set(1, p.targetTier());
        setDecimal(2, p.successChance());
        setDecimal(4, p.downgradeChance());
        data.set(6, p.materialCost());
        data.set(7, p.lapisCost());
        data.set(8, p.xpCost());
        data.set(9, p.needsUnlock() ? 1 : 0);
        data.set(10, p.canEnhance() ? 1 : 0);
        data.set(11, p.eligibleEnchantments());
        setDecimal(12, p.damageBonus());
        data.set(14, EnhancementData.unlocked(inputs.getItem(0)) ? 1 : 0);
        data.set(16, owner.totalExperience);
        data.set(17, inputs.getItem(0).isEmpty() ? 0 : 1);
        data.set(18, EnhancementEngine.canUnlock(owner, inputs) ? 1 : 0);
        data.set(19, EnhancementEngine.canReroll(owner, inputs) ? 1 : 0);
        updateQuote(p);
    }

    private void updateQuote(EnhancementEngine.Preview preview) {
        Quote current = quote(preview);
        boolean changed = advertised != null && !advertised.equals(current);
        if (quotedInputs != null) {
            for (int i = 0; i < inputs.getContainerSize(); i++) {
                if (!ItemStack.matches(quotedInputs[i], inputs.getItem(i))) { changed = true; break; }
            }
        }
        if (changed) advanceRevision();
        advertised = current;
        quotedInputs = new ItemStack[inputs.getContainerSize()];
        for (int i = 0; i < quotedInputs.length; i++) quotedInputs[i] = inputs.getItem(i).copy();
        data.set(20, revision);
    }

    private void advanceRevision() {
        revision = revision == Integer.MAX_VALUE ? 1 : revision + 1;
        data.set(20, revision);
    }

    @Override public void slotsChanged(Container container) { updatePreview(); super.slotsChanged(container); }
    @Override public void broadcastChanges() {
        updatePreview();
        super.broadcastChanges();
    }
    @Override public boolean stillValid(Player player) {
        return player == owner && AbstractContainerMenu.stillValid(access, player, EnhancementForge.FORGE_BLOCK.get());
    }

    /** Native button packets carry no quote revision and must not bypass the quoted protocol. */
    @Override public boolean clickMenuButton(Player player, int button) { return false; }

    public boolean handleQuotedAction(ServerPlayer serverPlayer, int button, int expectedRevision) {
        Player player = serverPlayer;
        if (player != owner || player.containerMenu != this
                || player.isSpectator() || !stillValid(player)) return false;
        if (button < 0 || button > 2) return false;
        // Refresh from live server settings and all input components BEFORE checking the client's token.
        updatePreview();
        if (expectedRevision <= 0 || expectedRevision != revision) {
            serverPlayer.displayClientMessage(net.minecraft.network.chat.Component.literal(
                    "Forge contents or settings changed. Review the refreshed odds and costs before rolling."), false);
            broadcastChanges();
            return false;
        }
        EnhancementEngine.Result result;
        if (button == 0) result = EnhancementEngine.enhance(serverPlayer, inputs);
        else if (button == 1) result = EnhancementEngine.unlock(serverPlayer, inputs);
        else if (button == 2) result = EnhancementEngine.reroll(serverPlayer, inputs);
        else return false;
        // Consume every valid token, even when live eligibility (for example XP) now rejects the action.
        // This acknowledges the submission so the client can retry after replenishing resources, and prevents replay.
        advanceRevision();
        data.set(15, !result.changed() ? 6 : button == 1 ? 4 : button == 2 ? 5 : result.downgraded() ? 3 : result.success() ? 1 : 2);
        serverPlayer.displayClientMessage(result.message(), false);
        inputs.setChanged();
        broadcastChanges();
        return result.changed();
    }

    @Override public void removed(Player player) {
        super.removed(player);
        if (!player.level().isClientSide) clearContainer(player, inputs);
    }

    @Override public ItemStack quickMoveStack(Player player, int index) {
        if (index < 0 || index >= slots.size()) return ItemStack.EMPTY;
        Slot slot = slots.get(index);
        if (!slot.hasItem()) return ItemStack.EMPTY;
        ItemStack source = slot.getItem(), original = source.copy();
        boolean moved;
        if (index < 5) moved = moveItemStackTo(source, 5, slots.size(), true);
        else if (source.is(Items.IRON_INGOT) || source.is(EnhancementForge.FLUORITE.get())) moved = moveItemStackTo(source, 1, 2, false);
        else if (source.is(Items.LAPIS_LAZULI)) moved = moveItemStackTo(source, 2, 3, false);
        else if (EnhancementEngine.isStylePrism(source) || EnhancementEngine.isCatalyst(source)) moved = moveItemStackTo(source, 3, 4, false);
        else if (EnhancementEngine.isUnlockItem(source)) moved = moveItemStackTo(source, 4, 5, false);
        else if (EnhancementEngine.isWeapon(source.copyWithCount(1))) moved = moveItemStackTo(source, 0, 1, false);
        else moved = false;
        if (!moved) return ItemStack.EMPTY;
        if (source.isEmpty()) slot.set(ItemStack.EMPTY); else slot.setChanged();
        slot.onTake(player, source);
        return original;
    }

    public static String number(double value) {
        if (!Double.isFinite(value)) return "0";
        return BigDecimal.valueOf(value).stripTrailingZeros().toPlainString();
    }
}
