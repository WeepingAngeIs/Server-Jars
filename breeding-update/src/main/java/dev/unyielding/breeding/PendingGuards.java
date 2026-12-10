package dev.unyielding.breeding;

import com.cobblemon.mod.common.pokemon.Pokemon;
import dev.unyielding.breeding.egg.EggService;

/** Public bridge called from injected native classes; unrelated Pokemon remain unrestricted. */
public final class PendingGuards {
    private PendingGuards() {}
    public static boolean any(Iterable<Pokemon> pokemon) {
        for (Pokemon child : pokemon) if (EggService.blocksMutation(child)) return true;
        return false;
    }
}
