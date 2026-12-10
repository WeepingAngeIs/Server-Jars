package dev.unyielding.breeding.egg;

import com.cobblemon.mod.common.api.pokemon.stats.Stats;
import com.cobblemon.mod.common.pokemon.Pokemon;
import net.minecraft.nbt.CompoundTag;

import java.util.Locale;
import java.util.UUID;

/** Immutable display data. Reading it never constructs a Pokemon or rolls a value. */
public record EggSummary(UUID eggId, UUID pokemonId, String name, String species,
                         String form, String nature, String gender, String ability,
                         boolean shiny, int level, int hp, int attack, int defence,
                         int specialAttack, int specialDefence, int speed,
                         long remainingTicks, String digest, String state) {
    static EggSummary of(UUID egg, Pokemon p, long ticks, String digest, String state) {
        return new EggSummary(egg, p.getUuid(), p.getSpecies().getName(),
                p.getSpecies().getResourceIdentifier().toString(), p.getForm().getName(),
                p.getNature().getName().toString(), p.getGender().name().toLowerCase(Locale.ROOT),
                p.getAbility().getName(), p.getShiny(), p.getLevel(),
                p.getIvs().getOrDefault(Stats.HP), p.getIvs().getOrDefault(Stats.ATTACK),
                p.getIvs().getOrDefault(Stats.DEFENCE), p.getIvs().getOrDefault(Stats.SPECIAL_ATTACK),
                p.getIvs().getOrDefault(Stats.SPECIAL_DEFENCE), p.getIvs().getOrDefault(Stats.SPEED),
                ticks, digest, state);
    }

    public EggSummary withProgress(long remaining, String nextState) {
        return new EggSummary(eggId, pokemonId, name, species, form, nature, gender, ability,
                shiny, level, hp, attack, defence, specialAttack, specialDefence, speed,
                remaining, digest, nextState);
    }

    boolean matches(Pokemon pokemon) {
        EggSummary other = of(eggId, pokemon, remainingTicks, digest, state);
        return equals(other);
    }

    CompoundTag toTag() {
        CompoundTag tag = new CompoundTag();
        tag.putUUID("id", eggId); tag.putUUID("pokemon", pokemonId);
        tag.putString("name", name); tag.putString("species", species); tag.putString("form", form);
        tag.putString("nature", nature); tag.putString("gender", gender); tag.putString("ability", ability);
        tag.putBoolean("shiny", shiny); tag.putInt("level", level);
        tag.putIntArray("ivs", new int[]{hp, attack, defence, specialAttack, specialDefence, speed});
        tag.putLong("remaining", remainingTicks); tag.putString("digest", digest); tag.putString("state", state);
        return tag;
    }

    static EggSummary fromTag(CompoundTag tag) {
        if (!tag.hasUUID("id") || !tag.hasUUID("pokemon")) throw new IllegalArgumentException("Invalid egg identity");
        int[] ivs = tag.getIntArray("ivs");
        if (ivs.length != 6) throw new IllegalArgumentException("Invalid egg IV display");
        for (int iv : ivs) if (iv < 0 || iv > 31) throw new IllegalArgumentException("Invalid egg IV display");
        if (tag.getString("digest").length() != 64 || tag.getString("species").isEmpty())
            throw new IllegalArgumentException("Invalid egg display");
        return new EggSummary(tag.getUUID("id"), tag.getUUID("pokemon"), tag.getString("name"),
                tag.getString("species"), tag.getString("form"), tag.getString("nature"),
                tag.getString("gender"), tag.getString("ability"), tag.getBoolean("shiny"),
                tag.getInt("level"), ivs[0], ivs[1], ivs[2], ivs[3], ivs[4], ivs[5],
                Math.max(0, tag.getLong("remaining")), tag.getString("digest"), tag.getString("state"));
    }
}
