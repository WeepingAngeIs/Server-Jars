package dev.anya.enhancement.client;

import net.neoforged.neoforge.common.ModConfigSpec;

/** Client preferences only. No setting here changes the server's enhancement rolls. */
public final class ClientEffectsConfig {
    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.EnumValue<EffectSchedule.Mode> MODE;
    public static final ModConfigSpec.IntValue MAX_PARTICLES_PER_TICK;
    public static final ModConfigSpec.IntValue MAX_NEARBY_PLAYERS;
    public static final ModConfigSpec.IntValue EFFECT_DISTANCE;

    static {
        ModConfigSpec.Builder builder = new ModConfigSpec.Builder();
        builder.push("cosmetics");
        MODE = builder.comment("FULL: occasional shine, tier sparks, +13 arcs and aura.",
                        "REDUCED: shorter shine and much less frequent particles. OFF: no enhancement effects.",
                        "For enhanced weapons at +7 or above, this replaces ordinary constant enchantment glint.",
                        "These preferences are local and never alter upgrades, damage, enchantments or odds.")
                .defineEnum("mode", EffectSchedule.Mode.FULL);
        MAX_PARTICLES_PER_TICK = builder.comment("Global per-client emission cap, shared by both hands and all nearby players.",
                        "Each weapon also has an absolute 24-particle-per-tick cap.")
                .defineInRange("maxParticlesPerTick", 32, 1, EffectSchedule.HARD_GLOBAL_PARTICLES_PER_TICK);
        MAX_NEARBY_PLAYERS = builder.comment("Maximum visible players considered per tick, including you.")
                .defineInRange("maxNearbyPlayers", 4, 1, 8);
        EFFECT_DISTANCE = builder.comment("Maximum particle visibility distance in blocks; hidden players are ignored.")
                .defineInRange("effectDistance", 16, 4, 32);
        builder.pop();
        SPEC = builder.build();
    }

    private ClientEffectsConfig() {}

    public static EffectSchedule.Mode mode() {
        return SPEC.isLoaded() ? MODE.get() : EffectSchedule.Mode.FULL;
    }

    public static EffectSchedule.Mode cycleMode() {
        EffectSchedule.Mode[] values = EffectSchedule.Mode.values();
        EffectSchedule.Mode next = values[(mode().ordinal() + 1) % values.length];
        if (SPEC.isLoaded()) {
            MODE.set(next);
            SPEC.save();
        }
        return next;
    }

    public static String modeLabel() {
        return switch (mode()) {
            case FULL -> "Effects: Full";
            case REDUCED -> "Effects: Reduced";
            case OFF -> "Effects: Off";
        };
    }

    public static int particleBudget() {
        int configured = SPEC.isLoaded() ? MAX_PARTICLES_PER_TICK.get() : 32;
        return mode() == EffectSchedule.Mode.REDUCED ? Math.min(configured, 12) : configured;
    }

    public static int nearbyPlayers() {
        return SPEC.isLoaded() ? MAX_NEARBY_PLAYERS.get() : 4;
    }

    public static int distance() {
        return SPEC.isLoaded() ? EFFECT_DISTANCE.get() : 16;
    }
}
