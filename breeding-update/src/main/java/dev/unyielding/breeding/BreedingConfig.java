package dev.unyielding.breeding;

import net.neoforged.neoforge.common.ModConfigSpec;

/** Timing only. IV bounds and eligibility are not configurable through these controls. */
public final class BreedingConfig {
    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.IntValue PAIR_TICKS;
    public static final ModConfigSpec.IntValue HATCH_CYCLE_TICKS;
    static {
        ModConfigSpec.Builder b = new ModConfigSpec.Builder();
        b.push("breeding");
        PAIR_TICKS = b.comment("Loaded, eligible pasture ticks needed for one egg. 6000 ticks is five minutes.")
                .defineInRange("pairTicks", 6000, 20, 72000);
        HATCH_CYCLE_TICKS = b.comment("Inventory ticks per native species egg cycle. 600 ticks is thirty seconds.")
                .defineInRange("hatchCycleTicks", 600, 1, 72000);
        b.pop();
        SPEC = b.build();
    }
    private BreedingConfig() {}
}
