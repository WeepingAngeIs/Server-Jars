package dev.anya.enhancement.config;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.common.ModConfigSpec;

/** Server config is synced by NeoForge. Every operation takes a fresh immutable snapshot. */
public final class EnhancementConfig {
    public static final ModConfigSpec SPEC;
    private static final TierValues[] TIERS = new TierValues[14];
    public static final ModConfigSpec.ConfigValue<String> UNLOCK_ITEM;
    public static final ModConfigSpec.ConfigValue<List<? extends String>> ENCHANTMENT_POOL;
    public static final ModConfigSpec.ConfigValue<List<? extends String>> CATALYSTS;
    public static final ModConfigSpec.ConfigValue<List<? extends String>> EXTRA_WEAPONS;
    public static final ModConfigSpec.ConfigValue<List<? extends String>> EXTRA_WEAPON_TAGS;
    public static final ModConfigSpec.ConfigValue<List<? extends String>> STYLE_WEIGHTS;

    private static final double[] CHANCES = {0, 1, 1, 1, 1, 1, 1, .25, .10, .02, .01, .005, .0025, .001};
    private static final double[] DAMAGE = {0, .10, .20, .35, .50, .75, 1, 1.25, 1.5, 2, 2.5, 3, 4, 10};

    static {
        ModConfigSpec.Builder b = new ModConfigSpec.Builder();
        b.comment("Initial proposed balance. +8/+9/+10/+11 odds and +12/+13 damage follow Anya's brief.",
                "Probabilities are fractions (0.005 = 0.5%). XP costs are POINTS, not levels.",
                "Downgrade probability is conditional on a failed attempt. Tiers +1..+6 never downgrade.",
                "A downgrade loses exactly one existing tier, never the weapon, enchantments or unlock.")
                .push("tiers");
        for (int i = 1; i <= 13; i++) {
            b.push("target_" + i);
            TIERS[i] = new TierValues(
                    b.defineInRange("successChance", CHANCES[i], 0.0, 1.0),
                    b.defineInRange("downgradeOnFailure", i == 12 ? .005 : 0.0, 0.0, 1.0),
                    b.defineInRange("materialCost", 1, 0, 64),
                    b.defineInRange("lapisCost", 1, 0, 64),
                    b.defineInRange("xpPoints", i <= 11 ? 1 : 2, 0, 30000),
                    b.comment("TOTAL bonus attack damage at this tier, not an increment on the previous tier.")
                            .defineInRange("damageBonus", DAMAGE[i], 0.0, 300.0));
            b.pop();
        }
        b.pop();

        UNLOCK_ITEM = b.comment("Consumed once per weapon at +11 or above to permanently unlock attempts to +12/+13.",
                        "Change to a registered boss/dungeon item ID if desired.")
                .define("unlockItem", "minecraft:nether_star", v -> validId(v));
        EXTRA_WEAPONS = b.comment("Extra accepted weapon item IDs. Entries must be stack size one in the forge.")
                .defineListAllowEmpty("extraWeapons", List.<String>of(), () -> "examplemod:weapon", EnhancementConfig::validId);
        EXTRA_WEAPON_TAGS = b.comment("Additional item tags accepted as weapons; omit the # prefix.")
                .defineListAllowEmpty("extraWeaponTags", List.of("c:tools/melee_weapon", "c:tools/ranged_weapon", "minecraft:enchantable/weapon"),
                        () -> "examplemod:weapons", EnhancementConfig::validId);
        ENCHANTMENT_POOL = b.comment("Each entry is enchantment_id|weight|catalyst_group.",
                        "Only compatible enchantments below their registered maximum level participate.",
                        "A successful tier adds one level of one eligible enchantment; an empty eligible pool still upgrades the tier.",
                        "Existing above-maximum enchantments are preserved. Unknown IDs are skipped.")
                .defineListAllowEmpty("enchantmentPool", List.of(
                        "minecraft:sharpness|12|precision", "minecraft:smite|5|holy", "minecraft:bane_of_arthropods|3|nature",
                        "minecraft:fire_aspect|5|fire", "minecraft:knockback|4|force", "minecraft:looting|5|fortune",
                        "minecraft:sweeping_edge|5|precision", "minecraft:unbreaking|10|durability",
                        "minecraft:power|12|precision", "minecraft:punch|4|force", "minecraft:flame|5|fire",
                        "minecraft:infinity|2|fortune", "minecraft:quick_charge|8|precision",
                        "minecraft:multishot|4|force", "minecraft:piercing|7|precision",
                        "minecraft:loyalty|8|precision", "minecraft:impaling|8|precision",
                        "minecraft:channeling|2|storm", "minecraft:riptide|3|storm",
                        "minecraft:density|8|force", "minecraft:breach|5|precision", "minecraft:wind_burst|1|storm"),
                        () -> "minecraft:sharpness|12|precision", EnhancementConfig::validEnchantmentEntry);
        CATALYSTS = b.comment("Each entry is item_id|catalyst_group|weight_multiplier; does not alter upgrade odds.",
                        "One catalyst is charged on every submitted attempt, including failures.",
                        "Catalysts change relative weights only. A sole compatible enchantment was already the only possible result.")
                .defineListAllowEmpty("catalysts", List.of("minecraft:blaze_powder|fire|2.0", "minecraft:quartz|precision|1.5"),
                        () -> "minecraft:quartz|precision|1.5", EnhancementConfig::validCatalystEntry);
        STYLE_WEIGHTS = b.comment("Cosmetic-only rarity weights: pearl|40, rose|30, moonstone|20, starlight|8, aurora|2.",
                        "The style prism rerolls this pool and may produce the same style. Unknown styles are skipped.")
                .defineList("styleWeights", List.of("pearl|40", "rose|30", "moonstone|20", "starlight|8", "aurora|2"),
                        () -> "pearl|40", EnhancementConfig::validStyleEntry);
        SPEC = b.build();
    }

    private EnhancementConfig() {}

    public record Tier(double successChance, double downgradeChance, int materialCost, int lapisCost, int xpCost, double damageBonus) {}
    public record PoolEntry(String enchantmentId, double weight, String group) {}
    public record Catalyst(String itemId, String group, double multiplier) {}
    public record StyleWeight(String style, double weight) {}
    private record TierValues(ModConfigSpec.DoubleValue success, ModConfigSpec.DoubleValue downgrade,
            ModConfigSpec.IntValue material, ModConfigSpec.IntValue lapis, ModConfigSpec.IntValue xp,
            ModConfigSpec.DoubleValue damage) {}

    private static <T> T value(ModConfigSpec.ConfigValue<T> v) { return SPEC.isLoaded() ? v.get() : v.getDefault(); }

    public static Tier tier(int target) {
        if (target < 1 || target > 13) return new Tier(0, 0, 0, 0, 0, 0);
        TierValues v = TIERS[target];
        return new Tier(value(v.success), target <= 6 ? 0 : value(v.downgrade), value(v.material), value(v.lapis), value(v.xp), value(v.damage));
    }

    public static double damageBonus(int tier) { return tier(tier).damageBonus(); }
    public static String unlockItemId() { return value(UNLOCK_ITEM); }
    public static List<? extends String> extraWeapons() { return value(EXTRA_WEAPONS); }
    public static List<? extends String> extraWeaponTags() { return value(EXTRA_WEAPON_TAGS); }

    public static List<PoolEntry> enchantmentPool() {
        List<PoolEntry> entries = new ArrayList<>();
        for (String raw : value(ENCHANTMENT_POOL)) {
            String[] p = raw.split("\\|", -1);
            if (p.length == 3 && positive(p[1])) entries.add(new PoolEntry(p[0], Double.parseDouble(p[1]), p[2]));
        }
        return entries;
    }

    public static List<Catalyst> catalysts() {
        List<Catalyst> entries = new ArrayList<>();
        for (String raw : value(CATALYSTS)) {
            String[] p = raw.split("\\|", -1);
            if (p.length == 3 && positive(p[2])) entries.add(new Catalyst(p[0], p[1], Double.parseDouble(p[2])));
        }
        return entries;
    }

    public static List<StyleWeight> styleWeights() {
        List<StyleWeight> entries = new ArrayList<>();
        for (String raw : value(STYLE_WEIGHTS)) {
            String[] p = raw.split("\\|", -1);
            if (p.length == 2 && dev.anya.enhancement.core.EnhancementData.isKnownStyle(p[0]) && positive(p[1]))
                entries.add(new StyleWeight(p[0], Double.parseDouble(p[1])));
        }
        if (entries.isEmpty()) entries.add(new StyleWeight("pearl", 1));
        return entries;
    }

    private static boolean validId(Object v) { return v instanceof String s && ResourceLocation.tryParse(s) != null; }
    private static boolean positive(String s) {
        try { double v = Double.parseDouble(s); return Double.isFinite(v) && v > 0 && v <= 1_000_000; }
        catch (NumberFormatException e) { return false; }
    }
    private static boolean validEnchantmentEntry(Object v) {
        if (!(v instanceof String s)) return false;
        String[] p = s.split("\\|", -1);
        return p.length == 3 && validId(p[0]) && positive(p[1]) && !p[2].isBlank();
    }
    private static boolean validCatalystEntry(Object v) {
        if (!(v instanceof String s)) return false;
        String[] p = s.split("\\|", -1);
        return p.length == 3 && validId(p[0]) && !p[1].isBlank() && positive(p[2]);
    }
    private static boolean validStyleEntry(Object v) {
        if (!(v instanceof String s)) return false;
        String[] p = s.split("\\|", -1);
        return p.length == 2 && dev.anya.enhancement.core.EnhancementData.isKnownStyle(p[0]) && positive(p[1]);
    }
}
