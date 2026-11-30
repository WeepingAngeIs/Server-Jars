package dev.anya.enhancement.core;

import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;

/** Small, namespaced additions; the stack's other data components are never rebuilt. */
public final class EnhancementData {
    public static final String KEY = "enhancementforge";
    public static final int MAX_TIER = 13;

    private EnhancementData() {}

    private static CompoundTag read(ItemStack stack) {
        return stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag().getCompound(KEY);
    }

    private static void update(ItemStack stack, java.util.function.Consumer<CompoundTag> change) {
        CompoundTag whole = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        CompoundTag own = whole.getCompound(KEY);
        change.accept(own);
        own.putInt("schema", 1);
        whole.put(KEY, own);
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(whole));
    }

    public static int level(ItemStack stack) {
        return Math.clamp(read(stack).getInt("tier"), 0, MAX_TIER);
    }

    public static boolean unlocked(ItemStack stack) { return read(stack).getBoolean("ascended"); }
    public static String style(ItemStack stack) { return read(stack).getString("style"); }
    public static long cosmeticSeed(ItemStack stack) { return read(stack).getLong("cosmetic_seed"); }
    public static boolean hasCosmeticSeed(ItemStack stack) { return read(stack).contains("cosmetic_seed"); }

    public static void setLevel(ItemStack stack, int level) {
        if (level < 0 || level > MAX_TIER) throw new IllegalArgumentException("Enhancement tier must be 0..13");
        update(stack, tag -> tag.putInt("tier", level));
    }

    public static void setUnlocked(ItemStack stack, boolean unlocked) {
        update(stack, tag -> tag.putBoolean("ascended", unlocked));
    }

    public static void setStyle(ItemStack stack, String style) {
        if (!isKnownStyle(style)) throw new IllegalArgumentException("Unknown cosmetic style: " + style);
        update(stack, tag -> tag.putString("style", style));
    }

    public static void setCosmeticSeed(ItemStack stack, long seed) {
        update(stack, tag -> tag.putLong("cosmetic_seed", seed));
    }

    public static boolean isKnownStyle(String style) {
        return switch (style) {
            case "pearl", "rose", "moonstone", "starlight", "aurora" -> true;
            default -> false;
        };
    }
}
