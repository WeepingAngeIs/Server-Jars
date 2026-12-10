package dev.unyielding.breeding.pokemon;

import com.cobblemon.mod.common.api.pokemon.PokemonProperties;
import com.cobblemon.mod.common.api.pokemon.aspect.AspectProvider;
import com.cobblemon.mod.common.api.pokemon.feature.SpeciesFeature;
import com.cobblemon.mod.common.api.pokemon.feature.SpeciesFeatures;
import com.cobblemon.mod.common.api.properties.CustomPokemonProperty;
import com.cobblemon.mod.common.api.properties.CustomPokemonPropertyType;
import com.cobblemon.mod.common.pokemon.FormData;
import com.cobblemon.mod.common.pokemon.Gender;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.cobblemon.mod.common.pokemon.Species;
import com.cobblemon.mod.common.pokemon.aspects.PokemonAspectsKt;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.CompoundTag;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/** Resolves form aspects to the selected species' registered, persistent native properties. */
public final class NativeFormProperties {
    private NativeFormProperties() {}

    private record Choice(CustomPokemonProperty property, String feature, Set<String> aspects) {}

    /** Does not create a Pokemon or select IVs, abilities, moves, nature or unrelated features. */
    public static void apply(PokemonProperties properties, Species species, FormData form) {
        properties.setSpecies(species.getResourceIdentifier().toString());
        properties.setForm(null);
        Set<String> required = Set.copyOf(form.getAspects());
        supplyRequiredBuiltins(properties, form, required);
        Set<String> missing = new LinkedHashSet<>(required);
        missing.removeAll(PokemonAspectsKt.getGENDER_ASPECT().provide(properties));
        missing.removeAll(PokemonAspectsKt.getSHINY_ASPECT().provide(properties));

        // PokemonProperties.aspects is a cache used by rendering/matching, not by apply.
        // In 1.8.4 commonApply reapplies these real CustomPokemonProperty values after
        // species/form/gender/nature. Their providers then derive durable form aspects.
        var providers = new LinkedHashSet<>(SpeciesFeatures.getFeaturesFor(species));
        for (var provider : providers) if (provider instanceof AspectProvider aspects)
            missing.removeAll(aspects.provide(properties));
        Map<String, Choice> selected = new LinkedHashMap<>();
        Map<String, String> owners = new LinkedHashMap<>();
        for (var provider : providers) {
            if (!(provider instanceof CustomPokemonPropertyType<?> parser)
                    || !(provider instanceof AspectProvider aspects)) continue;
            Map<String, Choice> matches = new LinkedHashMap<>();
            for (String value : parser.examples()) {
                CustomPokemonProperty property = parser.fromString(value);
                if (!(property instanceof SpeciesFeature feature)) continue;
                PokemonProperties probe = new PokemonProperties();
                probe.setSpecies(species.getResourceIdentifier().toString());
                probe.getCustomProperties().add(property);
                Set<String> produced = Set.copyOf(aspects.provide(probe));
                if (produced.isEmpty() || Collections.disjoint(produced, missing)
                        || !required.containsAll(produced)) continue;
                matches.putIfAbsent(property.asString(), new Choice(property, feature.getName(), produced));
            }
            if (matches.size() > 1) throw unsupported(species, form, "ambiguous native feature values");
            if (matches.isEmpty()) continue;
            Choice choice = matches.values().iterator().next();
            Choice previous = selected.putIfAbsent(choice.feature(), choice);
            if (previous != null && !previous.property().asString().equals(choice.property().asString()))
                throw unsupported(species, form, "conflicting native feature values");
            for (String aspect : choice.aspects()) if (missing.contains(aspect)) {
                String previousOwner = owners.putIfAbsent(aspect, choice.feature());
                if (previousOwner != null && !previousOwner.equals(choice.feature()))
                    throw unsupported(species, form, "ambiguous native aspect providers");
            }
        }
        if (!owners.keySet().containsAll(missing))
            throw unsupported(species, form, "a required aspect has no supported persistent native property");
        for (Choice choice : selected.values()) {
            CustomPokemonProperty existing = properties.getCustomProperties().stream()
                    .filter(p -> p instanceof SpeciesFeature f && f.getName().equals(choice.feature())).findFirst().orElse(null);
            if (existing != null && !existing.asString().equals(choice.property().asString()))
                throw unsupported(species, form, "a supplied native feature conflicts with this form");
            if (existing == null) properties.getCustomProperties().add(choice.property());
        }
        properties.updateAspects();
        if (!properties.getAspects().containsAll(required))
            throw unsupported(species, form, "the native providers did not resolve the required aspects");
        properties.setForm(form.formOnlyShowdownId());
    }

    /** Preserve explicit choices; infer a built-in value only when the form requires it. */
    private static void supplyRequiredBuiltins(PokemonProperties properties, FormData form, Set<String> required) {
        if (properties.getGender() == null) {
            Gender selected = null;
            for (Gender gender : form.getPossibleGenders()) {
                PokemonProperties probe = new PokemonProperties(); probe.setGender(gender);
                Set<String> produced = PokemonAspectsKt.getGENDER_ASPECT().provide(probe);
                if (!produced.isEmpty() && required.containsAll(produced)) {
                    if (selected != null) throw new IllegalArgumentException("This form has ambiguous required genders.");
                    selected = gender;
                }
            }
            if (selected != null) properties.setGender(selected);
        }
        if (properties.getShiny() == null) {
            PokemonProperties probe = new PokemonProperties(); probe.setShiny(true);
            Set<String> produced = PokemonAspectsKt.getSHINY_ASPECT().provide(probe);
            if (!produced.isEmpty() && required.containsAll(produced)) properties.setShiny(true);
        }
    }

    /** Check both the finalized child and its native NBT decode before an egg is persisted. */
    public static void verify(PokemonProperties properties, Pokemon child, Species species,
                              FormData form, RegistryAccess registries) {
        verifyIdentity(properties, child, species, form);
        Pokemon restored = Pokemon.Companion.loadFromNBT(registries, child.saveToNBT(registries, new CompoundTag()));
        verifyIdentity(properties, restored, species, form);
        for (CustomPokemonProperty property : properties.getCustomProperties()) {
            if (!(property instanceof SpeciesFeature feature)) continue;
            SpeciesFeature before = child.getFeature(feature.getName());
            SpeciesFeature after = restored.getFeature(feature.getName());
            if (before == null || after == null
                    || !before.saveToNBT(new CompoundTag()).equals(after.saveToNBT(new CompoundTag())))
                throw unsupported(species, form, "a native form feature changed during NBT decoding");
        }
    }

    private static void verifyIdentity(PokemonProperties properties, Pokemon child, Species species, FormData form) {
        if (!child.getSpecies().getResourceIdentifier().equals(species.getResourceIdentifier())
                || !child.getForm().formOnlyShowdownId().equals(form.formOnlyShowdownId())
                || !child.getAspects().containsAll(form.getAspects()))
            throw unsupported(species, form, "native creation or NBT decoding selected a different form");
        if (properties.getGender() != null && child.getGender() != properties.getGender())
            throw unsupported(species, form, "the selected gender changed");
        if (properties.getShiny() != null && child.getShiny() != properties.getShiny())
            throw unsupported(species, form, "the selected shiny value changed");
        for (CustomPokemonProperty property : properties.getCustomProperties())
            if (property instanceof SpeciesFeature && !property.matches(child))
                throw unsupported(species, form, "the selected native form feature was not preserved");
    }

    private static IllegalArgumentException unsupported(Species species, FormData form, String reason) {
        return new IllegalArgumentException("Cannot create " + species.getName() + " (" + form.getName()
                + "): " + reason + ". No egg was created.");
    }
}
