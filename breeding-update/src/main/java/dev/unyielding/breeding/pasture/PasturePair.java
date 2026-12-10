package dev.unyielding.breeding.pasture;

import com.cobblemon.mod.common.Cobblemon;
import com.cobblemon.mod.common.api.pokemon.PokemonProperties;
import com.cobblemon.mod.common.api.pokemon.egg.EggGroup;
import com.cobblemon.mod.common.api.pokemon.evolution.PreEvolution;
import com.cobblemon.mod.common.block.entity.PokemonPastureBlockEntity;
import com.cobblemon.mod.common.pokemon.FormData;
import com.cobblemon.mod.common.pokemon.Gender;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.cobblemon.mod.common.pokemon.Species;
import net.minecraft.server.level.ServerPlayer;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Resolves a current native pasture pair without changing either parent. */
public record PasturePair(Pokemon first, Pokemon second, Pokemon father, Pokemon mother,
                          Species species, FormData form) {
    // These families need an offspring exception table rather than a single pre-evolution chain.
    private static final Set<String> UNSUPPORTED_FAMILIES = Set.of(
            "cobblemon:nidoranf", "cobblemon:nidoranm", "cobblemon:illumise",
            "cobblemon:volbeat", "cobblemon:manaphy");

    public static PasturePair resolve(ServerPlayer player, PokemonPastureBlockEntity pasture) {
        List<PokemonPastureBlockEntity.Tethering> own = pasture.getTetheredPokemon().stream()
                .filter(t -> player.getUUID().equals(t.getPlayerId())).toList();
        if (own.size() != 2)
            throw invalid("Keep exactly two of your Pokemon in this pasture to breed a pair.");
        Pokemon a = currentParent(player, own.get(0));
        Pokemon b = currentParent(player, own.get(1));
        if (a.getUuid().equals(b.getUuid())) throw invalid("Choose two different Pokemon.");

        Set<EggGroup> ag = a.getForm().getEggGroups(), bg = b.getForm().getEggGroups();
        if (ag.isEmpty() || bg.isEmpty() || ag.contains(EggGroup.UNDISCOVERED) || bg.contains(EggGroup.UNDISCOVERED))
            throw invalid("This pair contains a Pokemon in the Undiscovered egg group.");
        boolean ad = ag.contains(EggGroup.DITTO), bd = bg.contains(EggGroup.DITTO);
        Pokemon lineage, father, mother;
        if (ad && bd) throw invalid("Two Ditto cannot breed in Unyielding.");
        if (ad || bd) {
            Pokemon ditto = ad ? a : b;
            lineage = ad ? b : a;
            father = lineage.getGender() == Gender.MALE ? lineage : ditto;
            mother = father == lineage ? ditto : lineage;
        } else {
            if (!((a.getGender() == Gender.MALE && b.getGender() == Gender.FEMALE)
                    || (b.getGender() == Gender.MALE && a.getGender() == Gender.FEMALE)))
                throw invalid("This pair needs opposite genders, or one eligible Pokemon and Ditto.");
            Set<EggGroup> shared = new HashSet<>(ag);
            shared.retainAll(bg);
            shared.remove(EggGroup.UNDISCOVERED);
            shared.remove(EggGroup.DITTO);
            if (shared.isEmpty()) throw invalid("These Pokemon do not share an egg group.");
            mother = a.getGender() == Gender.FEMALE ? a : b;
            father = mother == a ? b : a;
            lineage = mother;
        }

        Species offspring = lineage.getSpecies();
        FormData offspringForm = lineage.getForm();
        Set<String> seen = new HashSet<>();
        for (int depth = 0; ; depth++) {
            String id = offspring.getResourceIdentifier().toString();
            if (UNSUPPORTED_FAMILIES.contains(id))
                throw invalid("The " + offspring.getName() + " offspring exception is not supported by this breeding flow yet.");
            String key = id + "/" + offspringForm.getName();
            if (depth >= 20 || !seen.add(key)) throw invalid("This Pokemon has an unsupported pre-evolution chain.");
            String formName = offspringForm.getName().toLowerCase(java.util.Locale.ROOT);
            if (formName.startsWith("mega") || formName.startsWith("primal") || formName.equals("gmax"))
                throw invalid("Return this Pokemon to its ordinary form before breeding.");
            PreEvolution previous = offspringForm.getPreEvolution();
            if (previous == null) break;
            Species previousSpecies = previous.getSpecies();
            FormData previousForm = previous.getForm();
            if (previousSpecies == null || previousForm == null)
                throw invalid("This Pokemon's offspring form is unavailable.");
            offspring = previousSpecies;
            offspringForm = previousForm;
        }
        if (!offspring.getImplemented()) throw invalid("This offspring species is not implemented on this server.");
        return new PasturePair(a, b, father, mother, offspring, offspringForm);
    }

    private static Pokemon currentParent(ServerPlayer player, PokemonPastureBlockEntity.Tethering tether) {
        var pc = Cobblemon.INSTANCE.getStorage().getPC(tether.getPcId(), player.registryAccess());
        Pokemon pokemon = pc.get(tether.getPokemonId());
        if (pokemon == null || !player.getUUID().equals(pokemon.getOwnerUUID())
                || !player.getUUID().equals(tether.getPlayerId())
                || !tether.getTetheringId().equals(pokemon.getTetheringId()))
            throw invalid("Both parents must still be your Pokemon, selected in this pasture.");
        if (pokemon.isFainted() || pokemon.isBattleClone())
            throw invalid("Both parents must be healthy and available to breed.");
        return pokemon;
    }

    public boolean matches(UUID a, UUID b) {
        return (first.getUuid().equals(a) && second.getUuid().equals(b))
                || (first.getUuid().equals(b) && second.getUuid().equals(a));
    }

    public PokemonProperties properties() {
        PokemonProperties properties = new PokemonProperties();
        properties.setSpecies(species.getResourceIdentifier().toString());
        properties.setForm(form.formOnlyShowdownId());
        properties.setAspects(new HashSet<>(form.getAspects()));
        properties.setLevel(1);
        properties.setMinPerfectIVs(0);
        return properties;
    }

    public void verifyChild(Pokemon child) {
        if (!child.getSpecies().getResourceIdentifier().equals(species.getResourceIdentifier())
                || !child.getForm().formOnlyShowdownId().equals(form.formOnlyShowdownId())
                || !child.getAspects().containsAll(form.getAspects()))
            throw invalid("The selected offspring form could not be preserved; no egg was created.");
    }

    public String label() {
        String extra = form == species.getStandardForm() ? "" : " (" + form.getName() + ")";
        return species.getName() + extra;
    }

    private static IllegalArgumentException invalid(String message) { return new IllegalArgumentException(message); }
}
