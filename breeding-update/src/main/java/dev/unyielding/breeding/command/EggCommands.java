package dev.unyielding.breeding.command;

import com.cobblemon.mod.common.api.pokemon.Natures;
import com.cobblemon.mod.common.api.pokemon.PokemonProperties;
import com.cobblemon.mod.common.api.pokemon.stats.Stats;
import com.cobblemon.mod.common.command.argument.SpeciesArgumentType;
import com.cobblemon.mod.common.pokemon.FormData;
import com.cobblemon.mod.common.pokemon.Gender;
import com.cobblemon.mod.common.pokemon.Nature;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.cobblemon.mod.common.pokemon.Species;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.SimpleCommandExceptionType;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import com.uwustudio.ivrebalance.IvTools;
import dev.unyielding.breeding.BreedingMod;
import dev.unyielding.breeding.egg.EggService;
import dev.unyielding.breeding.pokemon.NativeFormProperties;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/** Strict named egg arguments; no admin override can enter the ordinary pasture request. */
public final class EggCommands {
    private static final Map<String, Stats> IV_KEYS = new LinkedHashMap<>();
    private static final List<String> KEYS;
    public static final String SYNTAX = "/givepokemonegg <player> <species> [form=<form> nature=<nature> gender=<male|female|genderless> shiny=<true|false> hp_iv=<0..31> attack_iv=<0..31> defence_iv=<0..31> special_attack_iv=<0..31> special_defence_iv=<0..31> speed_iv=<0..31>]";
    static {
        IV_KEYS.put("hp_iv", Stats.HP);
        IV_KEYS.put("attack_iv", Stats.ATTACK);
        IV_KEYS.put("defence_iv", Stats.DEFENCE);
        IV_KEYS.put("special_attack_iv", Stats.SPECIAL_ATTACK);
        IV_KEYS.put("special_defence_iv", Stats.SPECIAL_DEFENCE);
        IV_KEYS.put("speed_iv", Stats.SPEED);
        List<String> keys = new ArrayList<>(List.of("form", "nature", "gender", "shiny"));
        keys.addAll(IV_KEYS.keySet());
        KEYS = List.copyOf(keys);
    }
    private EggCommands() {}

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        var command = dispatcher.register(Commands.literal("givepokemonegg")
                .requires(s -> s.hasPermission(2))
                .executes(c -> { c.getSource().sendSuccess(() -> Component.literal(SYNTAX), false); return 1; })
                .then(Commands.argument("player", EntityArgument.player())
                        .then(Commands.argument("species", new SpeciesArgumentType())
                                .executes(c -> give(c, ""))
                                .then(Commands.argument("properties", StringArgumentType.greedyString())
                                        .suggests(EggCommands::suggest)
                                        .executes(c -> give(c, StringArgumentType.getString(c, "properties")))))));
        dispatcher.register(Commands.literal("pokegiveegg").requires(s -> s.hasPermission(2)).redirect(command));
    }

    private static int give(CommandContext<CommandSourceStack> context, String raw) throws CommandSyntaxException {
        CommandSourceStack source = context.getSource();
        if (!source.hasPermission(2)) throw error("Operator permission level 2 is required.");
        ServerPlayer recipient = EntityArgument.getPlayer(context, "player");
        Species species = context.getArgument("species", Species.class);
        Options options = validate(species, raw); // No item, random child or ledger mutation before validation.
        if (recipient.getInventory().getFreeSlot() < 0) throw error("The target player needs an empty inventory slot.");
        try {
            EggService service = EggService.get(source.getServer());
            UUID id = service.createOnce(recipient, "command:" + UUID.randomUUID(),
                    () -> create(recipient, species, options), "command");
            var result = service.collect(recipient, id);
            if (!result.success()) throw error(result.message());
            source.sendSuccess(() -> Component.literal("Gave " + recipient.getGameProfile().getName()
                    + " a " + species.getName() + " egg. Its hatchling is saved."), true);
            return 1;
        } catch (CommandSyntaxException e) {
            throw e;
        } catch (RuntimeException e) {
            BreedingMod.LOGGER.error("Egg command could not safely complete", e);
            throw error("The egg could not be safely delivered. No alternate hatchling was generated.");
        }
    }

    /** Validates every supported value, including form-specific gender, before generating anything. */
    public static Options validate(Species species, String raw) throws CommandSyntaxException {
        Map<String, String> values = parse(raw);
        FormData form = resolveForm(species, values.getOrDefault("form", "standard"));
        Nature nature = null;
        if (values.containsKey("nature")) {
            String value = values.get("nature");
            ResourceLocation id = ResourceLocation.tryParse(value.contains(":") ? value : "cobblemon:" + value);
            nature = id == null ? null : Natures.getNature(id);
            if (nature == null) throw error("Unknown nature: " + value);
        }
        Gender gender = null;
        if (values.containsKey("gender")) {
            try { gender = Gender.valueOf(values.get("gender").toUpperCase(Locale.ROOT)); }
            catch (IllegalArgumentException e) { throw error("Gender must be male, female or genderless."); }
            if (!form.getPossibleGenders().contains(gender))
                throw error("That gender is not valid for " + species.getName() + " form " + form.getName() + ".");
        }
        Boolean shiny = null;
        if (values.containsKey("shiny")) {
            if (!Set.of("true", "false").contains(values.get("shiny")))
                throw error("Shiny must be true or false.");
            shiny = Boolean.valueOf(values.get("shiny"));
        }
        Map<Stats, Integer> overrides = new LinkedHashMap<>();
        for (var entry : IV_KEYS.entrySet()) if (values.containsKey(entry.getKey())) {
            String value = values.get(entry.getKey());
            if (!value.matches("[0-9]{1,2}")) throw error(entry.getKey() + " must be an integer from 0 to 31.");
            int iv = Integer.parseInt(value);
            if (iv > 31) throw error(entry.getKey() + " must be an integer from 0 to 31.");
            overrides.put(entry.getValue(), iv);
        }
        Options options = new Options(form, nature, gender, shiny, Map.copyOf(overrides));
        try { properties(species, options); }
        catch (IllegalArgumentException failure) { throw error(failure.getMessage()); }
        return options;
    }

    private static Map<String, String> parse(String raw) throws CommandSyntaxException {
        if (raw.length() > 2048) throw error("Egg arguments are too long.");
        Map<String, String> values = new LinkedHashMap<>();
        if (raw.isBlank()) return values;
        String[] tokens = raw.trim().split("\\s+");
        if (tokens.length > KEYS.size()) throw error("Too many egg properties.");
        for (String token : tokens) {
            int eq = token.indexOf('=');
            if (eq <= 0 || eq == token.length() - 1 || token.indexOf('=', eq + 1) >= 0)
                throw error("Use named key=value egg properties. " + SYNTAX);
            String key = canonical(token.substring(0, eq).toLowerCase(Locale.ROOT));
            String value = token.substring(eq + 1).toLowerCase(Locale.ROOT);
            if (!KEYS.contains(key)) throw error("Unsupported egg property: " + key + ". " + SYNTAX);
            if (values.putIfAbsent(key, value) != null) throw error("Duplicate egg property: " + key);
        }
        return values;
    }

    private static String canonical(String key) {
        return switch (key) {
            case "defense_iv" -> "defence_iv";
            case "special_defense_iv" -> "special_defence_iv";
            default -> key;
        };
    }

    public static FormData resolveForm(Species species, String token) throws CommandSyntaxException {
        if (token.equalsIgnoreCase("standard") || token.equalsIgnoreCase(species.getStandardForm().getName())
                || token.equalsIgnoreCase(species.getStandardForm().formOnlyShowdownId()))
            return species.getStandardForm();
        for (FormData form : species.getForms())
            if (token.equalsIgnoreCase(form.formOnlyShowdownId()) || token.equalsIgnoreCase(form.getName())) return form;
        throw error("Unknown form '" + token + "' for " + species.getName() + ".");
    }

    private static PokemonProperties properties(Species species, Options options) {
        PokemonProperties properties = new PokemonProperties();
        properties.setSpecies(species.getResourceIdentifier().toString());
        properties.setLevel(1);
        if (options.nature() != null) properties.setNature(options.nature().getName().toString());
        if (options.gender() != null) properties.setGender(options.gender());
        if (options.shiny() != null) properties.setShiny(options.shiny());
        NativeFormProperties.apply(properties, species, options.form());
        return properties;
    }

    private static Pokemon create(ServerPlayer recipient, Species species, Options options) {
        PokemonProperties properties = properties(species, options);
        Pokemon child = properties.create(recipient);
        IvTools.randomizeAll(child); // Exact Teams build: six independent nextInt(32) calls.
        for (var override : options.ivs().entrySet()) child.setIV(override.getKey(), override.getValue());
        if (options.nature() != null && !child.getNature().getName().equals(options.nature().getName()))
            throw new IllegalStateException("Native nature selection changed");
        if (options.gender() != null && child.getGender() != options.gender())
            throw new IllegalStateException("Native gender selection changed");
        if (options.shiny() != null && child.getShiny() != options.shiny())
            throw new IllegalStateException("Native shiny selection changed");
        child.setOriginalTrainer(recipient.getUUID());
        child.refreshOriginalTrainer();
        NativeFormProperties.verify(properties, child, species, options.form(), recipient.registryAccess());
        return child;
    }

    private static CompletableFuture<Suggestions> suggest(CommandContext<CommandSourceStack> context,
                                                           SuggestionsBuilder builder) {
        String remaining = builder.getRemaining();
        int lastSpace = remaining.lastIndexOf(' ');
        String done = lastSpace < 0 ? "" : remaining.substring(0, lastSpace + 1);
        String token = remaining.substring(lastSpace + 1).toLowerCase(Locale.ROOT);
        SuggestionsBuilder out = builder.createOffset(builder.getStart() + lastSpace + 1);
        Set<String> used = new LinkedHashSet<>();
        for (String previous : done.split("\\s+")) {
            int eq = previous.indexOf('=');
            if (eq > 0) used.add(canonical(previous.substring(0, eq).toLowerCase(Locale.ROOT)));
        }
        int eq = token.indexOf('=');
        if (eq < 0) {
            for (String key : KEYS) if (!used.contains(key) && key.startsWith(token)) out.suggest(key + "=");
            return out.buildFuture();
        }
        String typedKey = token.substring(0, eq), key = canonical(typedKey), prefix = token.substring(eq + 1);
        if (used.contains(key)) return out.buildFuture();
        List<String> candidates = new ArrayList<>();
        Species species;
        try { species = context.getArgument("species", Species.class); }
        catch (IllegalArgumentException e) { return out.buildFuture(); }
        switch (key) {
            case "form" -> {
                candidates.add("standard");
                for (FormData form : species.getForms()) {
                    String name = form.formOnlyShowdownId().toLowerCase(Locale.ROOT);
                    if (!name.isBlank() && !name.contains(" ")) candidates.add(name);
                }
            }
            case "nature" -> Natures.all().forEach(n -> {
                candidates.add(n.getName().toString());
                if (n.getName().getNamespace().equals("cobblemon")) candidates.add(n.getName().getPath());
            });
            case "gender" -> {
                FormData form = species.getStandardForm();
                try {
                    Map<String, String> values = parse(done);
                    form = resolveForm(species, values.getOrDefault("form", "standard"));
                } catch (CommandSyntaxException ignored) {}
                form.getPossibleGenders().forEach(g -> candidates.add(g.name().toLowerCase(Locale.ROOT)));
            }
            case "shiny" -> candidates.addAll(List.of("true", "false"));
            default -> { if (IV_KEYS.containsKey(key)) for (int n = 0; n <= 31; n++) candidates.add(Integer.toString(n)); }
        }
        for (String value : new LinkedHashSet<>(candidates)) if (value.startsWith(prefix)) out.suggest(typedKey + "=" + value);
        return out.buildFuture();
    }

    private static CommandSyntaxException error(String text) {
        return new SimpleCommandExceptionType(Component.literal(text)).create();
    }
    public record Options(FormData form, Nature nature, Gender gender, Boolean shiny, Map<Stats, Integer> ivs) {}
}
