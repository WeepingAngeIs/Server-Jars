package dev.anya.enhancement.core;

import dev.anya.enhancement.config.EnhancementConfig;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Container;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.AxeItem;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.MaceItem;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.TridentItem;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.ItemEnchantments;

/** The menu is the only player-facing entry. Validation, RNG, payment and replacement all run on the server. */
public final class EnhancementEngine {
    public static final String FLUORITE_ID = "enhancementforge:fluorite";
    public static final String PRISM_ID = "enhancementforge:style_prism";
    public static final int WEAPON = 0, MATERIAL = 1, LAPIS = 2, CATALYST = 3, RELIC = 4;

    private EnhancementEngine() {}

    public record Preview(int targetTier, double successChance, double downgradeChance,
            int materialCost, int lapisCost, int xpCost, boolean needsUnlock, boolean canEnhance,
            String reason, int eligibleEnchantments, String materialId, double damageBonus) {}

    public record Result(boolean changed, boolean success, boolean downgraded, Component message,
            int oldTier, int newTier, String enchantmentId, String style) {}

    private record Candidate(Holder<Enchantment> enchantment, String id, int nextLevel, double weight) {}

    public static String itemId(ItemStack stack) { return BuiltInRegistries.ITEM.getKey(stack.getItem()).toString(); }
    public static boolean isStylePrism(ItemStack stack) { return !stack.isEmpty() && PRISM_ID.equals(itemId(stack)); }
    public static boolean isEnhancementMaterial(ItemStack stack) { return stack.is(Items.IRON_INGOT) || FLUORITE_ID.equals(itemId(stack)); }
    public static boolean isUnlockItem(ItemStack stack) { return !stack.isEmpty() && EnhancementConfig.unlockItemId().equals(itemId(stack)); }
    public static boolean isCatalyst(ItemStack stack) { return catalyst(stack) != null; }

    public static boolean isWeapon(ItemStack stack) {
        if (stack.isEmpty() || stack.getCount() != 1) return false;
        Item item = stack.getItem();
        if (item instanceof SwordItem || item instanceof AxeItem || item instanceof TridentItem || item instanceof BowItem
                || item instanceof CrossbowItem || item instanceof MaceItem) return true;
        if (EnhancementConfig.extraWeapons().contains(itemId(stack))) return true;
        for (String tag : EnhancementConfig.extraWeaponTags()) {
            ResourceLocation id = ResourceLocation.tryParse(tag);
            if (id != null && stack.is(TagKey.create(Registries.ITEM, id))) return true;
        }
        // Allows modded weapons that use attributes rather than a vanilla Item subclass or tag.
        // Ignore our own bonus so a stale/forged enhancement tag alone cannot turn an arbitrary item into a weapon.
        return stack.getAttributeModifiers().modifiers().stream().anyMatch(entry ->
                entry.attribute().equals(Attributes.ATTACK_DAMAGE) && entry.modifier().amount() > 0
                        && !entry.modifier().id().getNamespace().equals("enhancementforge"));
    }

    public static Preview preview(Player player, Container slots) {
        ItemStack weapon = slots.getItem(WEAPON);
        int current = EnhancementData.level(weapon);
        int target = Math.min(13, current + 1);
        EnhancementConfig.Tier tier = EnhancementConfig.tier(target);
        String material = target <= 6 ? "minecraft:iron_ingot" : FLUORITE_ID;
        boolean needsUnlock = target >= 12 && !EnhancementData.unlocked(weapon);
        int candidates = isWeapon(weapon) ? candidates(player, weapon, slots.getItem(CATALYST)).size() : 0;
        String reason = "";
        if (player.isSpectator()) reason = "Spectators cannot use the forge.";
        else if (!isWeapon(weapon)) reason = "Insert one supported weapon.";
        else if (current >= 13) reason = "This weapon is already +13.";
        else if (needsUnlock) reason = "Unlock this weapon once with " + EnhancementConfig.unlockItemId() + ".";
        else if (tier.successChance() <= 0) reason = "This target tier is disabled in server settings.";
        else if (!has(slots.getItem(MATERIAL), material, tier.materialCost())) reason = "Missing enhancement material.";
        else if (!has(slots.getItem(LAPIS), "minecraft:lapis_lazuli", tier.lapisCost())) reason = "Missing lapis lazuli.";
        else if (availableXp(player) < tier.xpCost()) reason = "Not enough XP points.";
        else if (!slots.getItem(CATALYST).isEmpty() && !isCatalyst(slots.getItem(CATALYST)))
            reason = isStylePrism(slots.getItem(CATALYST)) ? "Use Reroll for a style prism, or remove it to enhance." : "Unsupported catalyst.";
        return new Preview(target, tier.successChance(), current <= 6 ? 0 : tier.downgradeChance(),
                tier.materialCost(), tier.lapisCost(), tier.xpCost(), needsUnlock, reason.isEmpty(), reason,
                candidates, material, tier.damageBonus());
    }

    public static Result enhance(ServerPlayer player, Container slots) { return enhance(player, slots, player.getRandom()); }

    /** Injectable RNG is a Java-only verification seam. No client packet accepts an RNG value or outcome. */
    public static Result enhance(ServerPlayer player, Container slots, RandomSource random) {
        Preview p = preview(player, slots);
        ItemStack original = slots.getItem(WEAPON);
        int old = EnhancementData.level(original);
        if (!p.canEnhance()) return refused(p.reason(), original);
        List<Candidate> eligible = candidates(player, original, slots.getItem(CATALYST));
        ItemStack updated = original.copy();
        boolean success = random.nextDouble() < p.successChance();
        boolean downgraded = !success && old > 6 && p.downgradeChance() > 0 && random.nextDouble() < p.downgradeChance();
        int next = success ? p.targetTier() : downgraded ? old - 1 : old;
        String enchantmentId = "";
        if (success) {
            EnhancementData.setLevel(updated, next);
            if (!eligible.isEmpty()) {
                Candidate selected = choose(eligible, random);
                ItemEnchantments.Mutable enchantments = new ItemEnchantments.Mutable(EnchantmentHelper.getEnchantmentsForCrafting(updated));
                enchantments.set(selected.enchantment(), selected.nextLevel());
                EnchantmentHelper.setEnchantments(updated, enchantments.toImmutable());
                enchantmentId = selected.id();
            }
            if (next >= 7 && !EnhancementData.isKnownStyle(EnhancementData.style(updated))) {
                EnhancementData.setStyle(updated, chooseStyle(random));
                if (!EnhancementData.hasCosmeticSeed(updated)) EnhancementData.setCosmeticSeed(updated, random.nextLong());
            }
        } else if (downgraded) {
            EnhancementData.setLevel(updated, next);
        }

        // All eligibility, data copying, enchantment application and random choices finish BEFORE any charge.
        // The containing menu executes this synchronously on the logical server thread.
        spend(slots, MATERIAL, p.materialCost());
        spend(slots, LAPIS, p.lapisCost());
        if (!slots.getItem(CATALYST).isEmpty()) spend(slots, CATALYST, 1);
        if (p.xpCost() > 0) player.giveExperiencePoints(-p.xpCost());
        slots.setItem(WEAPON, updated);
        slots.setChanged();
        String text = success ? "Enhanced to +" + next + (enchantmentId.isEmpty() ? ". No compatible enchantment can increase." : ". Enchantment: " + enchantmentId + ".")
                : downgraded ? "Enhancement failed. The weapon fell exactly one tier to +" + next + "; the weapon and its data are safe."
                : "Enhancement failed. The weapon remains +" + old + ".";
        return new Result(true, success, downgraded, Component.literal(text), old, next, enchantmentId, EnhancementData.style(updated));
    }

    public static boolean canUnlock(Player player, Container slots) {
        ItemStack weapon = slots.getItem(WEAPON);
        return !player.isSpectator() && isWeapon(weapon) && EnhancementData.level(weapon) >= 11
                && !EnhancementData.unlocked(weapon) && isUnlockItem(slots.getItem(RELIC));
    }

    public static Result unlock(ServerPlayer player, Container slots) {
        ItemStack original = slots.getItem(WEAPON);
        if (!canUnlock(player, slots)) return refused("At +11, insert one " + EnhancementConfig.unlockItemId()
                + " to unlock this weapon's +12/+13 attempts once.", original);
        ItemStack updated = original.copy();
        EnhancementData.setUnlocked(updated, true);
        spend(slots, RELIC, 1);
        slots.setItem(WEAPON, updated);
        slots.setChanged();
        int level = EnhancementData.level(updated);
        return new Result(true, true, false, Component.literal("This weapon is permanently unlocked for +12 and +13. No further relic is charged."),
                level, level, "", EnhancementData.style(updated));
    }

    public static boolean canReroll(Player player, Container slots) {
        return !player.isSpectator() && isWeapon(slots.getItem(WEAPON)) && EnhancementData.level(slots.getItem(WEAPON)) >= 7
                && isStylePrism(slots.getItem(CATALYST));
    }

    public static Result reroll(ServerPlayer player, Container slots) { return reroll(player, slots, player.getRandom()); }

    public static Result reroll(ServerPlayer player, Container slots, RandomSource random) {
        ItemStack original = slots.getItem(WEAPON);
        if (!canReroll(player, slots)) return refused("Insert a +7 or higher weapon and one style prism in the catalyst slot.", original);
        ItemStack updated = original.copy();
        String style = chooseStyle(random);
        EnhancementData.setStyle(updated, style);
        if (!EnhancementData.hasCosmeticSeed(updated)) EnhancementData.setCosmeticSeed(updated, random.nextLong());
        spend(slots, CATALYST, 1);
        slots.setItem(WEAPON, updated);
        slots.setChanged();
        int tier = EnhancementData.level(updated);
        return new Result(true, true, false, Component.literal("Cosmetic style: " + style + ". Tier, combat properties and upgrade odds are unchanged."),
                tier, tier, "", style);
    }

    private static Result refused(String reason, ItemStack stack) {
        int tier = EnhancementData.level(stack);
        return new Result(false, false, false, Component.literal(reason), tier, tier, "", EnhancementData.style(stack));
    }

    private static boolean has(ItemStack stack, String id, int count) { return count == 0 || (!stack.isEmpty() && itemId(stack).equals(id) && stack.getCount() >= count); }
    private static void spend(Container slots, int slot, int count) { if (count > 0) slots.removeItem(slot, count); }

    /** XP's historical totalExperience counter can diverge after enchanting. Use the level/bar instead. */
    public static long availableXp(Player player) {
        long level = Math.max(0, player.experienceLevel);
        double base = level <= 16 ? level * (double) level + 6.0 * level
                : level <= 31 ? 2.5 * level * level - 40.5 * level + 360
                : 4.5 * level * level - 162.5 * level + 2220;
        int next = Math.max(1, player.getXpNeededForNextLevel());
        long progress = Math.clamp(Math.round(player.experienceProgress * next), 0, next - 1);
        return base >= Long.MAX_VALUE - progress ? Long.MAX_VALUE : (long) base + progress;
    }

    private static EnhancementConfig.Catalyst catalyst(ItemStack stack) {
        if (stack.isEmpty()) return null;
        String id = itemId(stack);
        return EnhancementConfig.catalysts().stream().filter(c -> c.itemId().equals(id)).findFirst().orElse(null);
    }

    private static List<Candidate> candidates(Player player, ItemStack stack, ItemStack catalystStack) {
        Registry<Enchantment> registry = player.registryAccess().registryOrThrow(Registries.ENCHANTMENT);
        ItemEnchantments crafting = EnchantmentHelper.getEnchantmentsForCrafting(stack);
        ItemEnchantments gameplay = stack.getAllEnchantments(registry.asLookup());
        Set<Holder<Enchantment>> existingEnchantments = new HashSet<>(crafting.keySet());
        existingEnchantments.addAll(gameplay.keySet());
        EnhancementConfig.Catalyst catalyst = catalyst(catalystStack);
        List<Candidate> result = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (EnhancementConfig.PoolEntry entry : EnhancementConfig.enchantmentPool()) {
            ResourceLocation id = ResourceLocation.tryParse(entry.enchantmentId());
            if (id == null || !seen.add(entry.enchantmentId())) continue;
            Holder<Enchantment> holder = registry.getHolder(ResourceKey.create(Registries.ENCHANTMENT, id)).orElse(null);
            if (holder == null || !stack.supportsEnchantment(holder)) continue;
            int storedLevel = crafting.getLevel(holder);
            int maxLevel = holder.value().getMaxLevel();
            if (storedLevel >= maxLevel || gameplay.getLevel(holder) >= maxLevel) continue;
            boolean compatible = true;
            for (Holder<Enchantment> existing : existingEnchantments) {
                if (!existing.equals(holder) && !Enchantment.areCompatible(existing, holder)) { compatible = false; break; }
            }
            if (!compatible) continue;
            double weight = entry.weight();
            if (catalyst != null && catalyst.group().equals(entry.group())) weight *= catalyst.multiplier();
            result.add(new Candidate(holder, entry.enchantmentId(), storedLevel + 1, weight));
        }
        return result;
    }

    private static Candidate choose(List<Candidate> entries, RandomSource random) {
        double total = entries.stream().mapToDouble(Candidate::weight).sum();
        double roll = random.nextDouble() * total;
        for (Candidate entry : entries) { roll -= entry.weight(); if (roll < 0) return entry; }
        return entries.getLast();
    }

    public static String chooseStyle(RandomSource random) {
        List<EnhancementConfig.StyleWeight> styles = EnhancementConfig.styleWeights();
        double total = styles.stream().mapToDouble(EnhancementConfig.StyleWeight::weight).sum();
        double roll = random.nextDouble() * total;
        for (EnhancementConfig.StyleWeight style : styles) { roll -= style.weight(); if (roll < 0) return style.style(); }
        return styles.getLast().style();
    }
}
