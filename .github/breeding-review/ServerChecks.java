package dev.unyielding.breedingreview;

import com.cobblemon.mod.common.Cobblemon;
import com.cobblemon.mod.common.api.events.CobblemonEvents;
import com.cobblemon.mod.common.api.events.pokemon.HatchEggEvent;
import com.cobblemon.mod.common.api.pokemon.PokemonProperties;
import com.cobblemon.mod.common.api.pokemon.stats.Stats;
import com.cobblemon.mod.common.api.storage.PokemonStore;
import com.cobblemon.mod.common.api.storage.factory.FileBackedPokemonStoreFactory;
import com.cobblemon.mod.common.api.storage.pc.PCPosition;
import com.cobblemon.mod.common.block.PastureBlock;
import com.cobblemon.mod.common.block.entity.PokemonPastureBlockEntity;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.uwustudio.ivrebalance.RebalanceConfig;
import dev.unyielding.breeding.BreedingConfig;
import dev.unyielding.breeding.BreedingMod;
import dev.unyielding.breeding.egg.EggService;
import dev.unyielding.breeding.egg.EggSummary;
import dev.unyielding.breeding.mixin.FileStoreFactoryAccess;
import dev.unyielding.breeding.mixin.StoreCacheAccess;
import dev.unyielding.breeding.mixin.StoreManagerAccess;
import dev.unyielding.breeding.pasture.PastureBreeding;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import xaero.pac.common.server.api.OpenPACServerAPI;

/** Synthetic setup and read-only assertions around a real dedicated player and native UI actions. */
public final class ServerChecks {
    private static final BlockPos PASTURE = new BlockPos(8, 81, 8);
    private static final BlockPos CHEST = new BlockPos(11, 81, 8);
    private static final BlockPos PC = new BlockPos(14, 81, 8);
    private static final UUID FOREIGN_CLAIM = UUID.fromString("0b9e0068-2fad-4ddd-8748-f312d0959680");
    private static final Stats[] STATS = {Stats.HP, Stats.ATTACK, Stats.DEFENCE, Stats.SPECIAL_ATTACK, Stats.SPECIAL_DEFENCE, Stats.SPEED};
    private static MinecraftServer server;
    private static UUID receiptTarget;
    private static boolean receiptArmed, receiptIntercepted;
    public static volatile boolean nativeSaveCompleted;
    public static volatile Throwable receiptFailure;
    private final Deque<Case> cases = new ArrayDeque<>();
    private final JsonArray outcomes = new JsonArray();
    private final JsonArray clientActions = new JsonArray();
    private final JsonObject details = new JsonObject();
    private final Map<String, UUID> eggs = new LinkedHashMap<>();
    private final Map<String, JsonObject> expected = new LinkedHashMap<>();
    private UUID male, female;
    private JsonObject lastAck;
    private String token;
    private int ticks, caseStarted, sequence;
    private long lastRemaining;
    private boolean initialized, done, startedCase, requireNonoperator;
    private String current = "STARTUP";

    @FunctionalInterface private interface Work { void run() throws Exception; }
    @FunctionalInterface private interface Probe { boolean test() throws Exception; }
    @FunctionalInterface private interface Check { void verify(JsonObject receipt) throws Exception; }
    private record Case(String name, Work begin, Probe complete, int timeoutTicks) {}

    public ServerChecks() {
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, this::started);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, this::tick);
    }
    private void started(ServerStartedEvent event) {
        server = event.getServer();
        try {
            ReviewCommon.check(server.isDedicatedServer(), "ACTUAL_DEDICATED_SERVER");
            ReviewCommon.check(SharedConstants.getCurrentVersion().getName().equals("1.21.1"), "MINECRAFT_PIN");
            ReviewCommon.check(Runtime.version().feature() == 21, "JAVA_PIN");
            ReviewCommon.check(ModList.get().getModContainerById("neoforge").orElseThrow().getModInfo().getVersion().toString().equals("21.1.249"), "NEOFORGE_PIN");
            ReviewCommon.check(ModList.get().getModContainerById("cobblemon").orElseThrow().getModInfo().getVersion().toString().startsWith("1.8.4"), "COBBLEMON_PIN");
            ReviewCommon.check(ModList.get().isLoaded("openpartiesandclaims"), "EXACT_OPAC_LOADED");
            ReviewCommon.check(!ModList.get().isLoaded("cobbreeding"), "NO_BREEDING_ADDON");
            ReviewCommon.check(RebalanceConfig.RANDOMIZE_EGG_IVS.get(), "EXISTING_EGG_IV_POLICY_TRUE");
            ReviewCommon.check(BreedingConfig.PAIR_TICKS.get() == 200 && BreedingConfig.HATCH_CYCLE_TICKS.get() == 40, "DOCUMENTED_FIXTURE_TIMING");
            Path loaded = ModList.get().getModFileById(BreedingMod.ID).getFile().getFilePath();
            String hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(loaded)));
            JsonObject inputs = ReviewCommon.read(ReviewCommon.ROOT.resolve("inputs.json"));
            ReviewCommon.check(hash.equals(ReviewCommon.string(inputs, "candidate_sha256")), "EXACT_CANDIDATE_LOADED");
            details.addProperty("candidate_sha256", hash);
            details.addProperty("actual_randomize_egg_ivs", RebalanceConfig.RANDOMIZE_EGG_IVS.get());
            details.addProperty("dedicated_server", true);
            details.addProperty("breeding_addon", false);
            details.addProperty("storage_status", EggService.get(server).status());
            ReviewCommon.check(EggService.get(server).status().equals("ready"), "NATIVE_STORAGE_READY");
            ReviewCommon.write(ReviewCommon.OUT.resolve("server-ready.json"), details);
        } catch (Throwable failure) { fail(failure); }
    }

    private void tick(ServerTickEvent.Post event) {
        if (done || server == null) return;
        ticks++;
        try {
            if (receiptFailure != null) throw new IllegalStateException("NATIVE_RECEIPT_FAULT_SETUP_FAILED", receiptFailure);
            Path clientResult = ReviewCommon.OUT.resolve("client.json");
            if (Files.exists(clientResult) && ReviewCommon.string(ReviewCommon.read(clientResult), "status").equals("FAIL"))
                throw new IllegalStateException("NATIVE_CLIENT_FAILED");
            if (!initialized) {
                if (player() == null || !Files.exists(ReviewCommon.CONTROL.resolve("client-ready.json"))) return;
                initialized = true;
                JsonObject backend = nativeStorage();
                details.add("native_storage", backend);
                for (String store : List.of("party", "pc")) {
                    JsonObject selected = backend.getAsJsonObject(store);
                    ReviewCommon.check(selected.get("matching_factories").getAsInt() == 1
                            && selected.get("adapter").getAsString().equals("NBTStoreAdapter"), "ACTUAL_DEFAULT_NBT_BACKEND");
                }
                if (ReviewCommon.PHASE.equals("first")) first(); else restart();
            }
            for (UUID id : eggs.values())
                ReviewCommon.check(!EggService.get(server).summary(id).state().equals("HELD"), "EGG_ENTERED_HELD_STATE");
            if (requireNonoperator)
                ReviewCommon.check(!player().hasPermissions(2) && !server.getPlayerList().isOp(player().getGameProfile()), "PASTURE_FLOW_STAYS_NONOPERATOR");
            if (cases.isEmpty()) {
                JsonObject result = new JsonObject();
                result.addProperty("status", "PASS"); result.addProperty("phase", ReviewCommon.PHASE);
                result.add("checks", outcomes); result.add("details", details);
                ReviewCommon.write(ReviewCommon.OUT.resolve("server.json"), result);
                done = true;
                return;
            }
            Case next = cases.peek();
            if (!startedCase) {
                current = next.name(); caseStarted = ticks; startedCase = true;
                System.out.println("BREEDING_CASE " + ReviewCommon.PHASE + " " + current);
                next.begin().run();
            }
            ReviewCommon.check(ticks - caseStarted <= next.timeoutTicks(), "SERVER_CASE_TIMEOUT");
            if (next.complete().test()) {
                var outcome = new JsonObject(); outcome.addProperty("case", current); outcome.addProperty("status", "PASS");
                outcome.addProperty("ticks", ticks - caseStarted); outcomes.add(outcome);
                cases.remove(); startedCase = false;
            }
        } catch (Throwable failure) { fail(failure); }
    }

    private void first() {
        instant("synthetic_native_setup", this::setup);
        instant("native_nbt_receipt_preflight", () -> details.add("native_nbt_probe", NbtChecks.run()));
        instant("legacy_uwu_generic_hatch_contract", this::legacyEvents);
        ui("nonoperator_command_denied", () -> chat("/givepokemonegg BreedingReview eevee"), ack -> {
            ReviewCommon.check(!player().hasPermissions(2) && eggItems() == 0, "NONOP_COMMAND_DENIED");
        });
        ui("native_pasture_block_right_click", () -> open(PASTURE, "PCGUI", "pasture-empty"), ack -> {
            ReviewCommon.check(!player().hasPermissions(2), "PASTURE_PLAYER_IS_NONOP");
            ReviewCommon.check(pasture().getTetheredPokemon().isEmpty(), "PASTURE_INITIAL_EMPTY");
        });
        ui("invalid_zero_parent_rejected", () -> button("Breed pair", null), ack -> noCycle());
        ui("native_first_pc_parent_selection", () -> args("select_pc", "pokemon", male.toString()), ack ->
                ReviewCommon.check(pasture().getTetheredPokemon().size() == 1, "ONE_NATIVE_PARENT_TETHER"));
        ui("invalid_one_parent_rejected", () -> button("Breed pair", "pasture-one-parent"), ack -> noCycle());
        ui("native_second_pc_parent_selection", () -> capture(args("select_pc", "pokemon", female.toString()), "pasture-pair-selected"), ack -> {
            ReviewCommon.check(pasture().getTetheredPokemon().size() == 2, "TWO_NATIVE_PARENT_TETHERS");
            ReviewCommon.check(PastureBreeding.inspect(player()).getBoolean("eligible"), "NATIVE_PAIR_ELIGIBLE");
        });
        ui("native_breed_button", () -> button("Breed pair", "pasture-breeding"), ack ->
                ReviewCommon.check(PastureBreeding.inspect(player()).getBoolean("active"), "NATIVE_CYCLE_STARTED"));
        ui("native_pause_button", () -> button("Pause", null), ack -> {
            ReviewCommon.check(!PastureBreeding.inspect(player()).getBoolean("active"), "NATIVE_CYCLE_PAUSED");
            lastRemaining = PastureBreeding.inspect(player()).getInt("elapsedTicks");
        });
        await("paused_cycle_preserves_progress", () -> {
            ReviewCommon.check(PastureBreeding.inspect(player()).getInt("elapsedTicks") == lastRemaining, "PAUSE_PROGRESS_STABLE");
            return ticks - caseStarted >= 25;
        }, 60);
        ui("native_resume_button", () -> button("Breed pair", null), ack -> {});
        await("native_pair_timer_ready", () -> PastureBreeding.inspect(player()).getBoolean("ready"), 400);
        instant("full_inventory_setup", () -> {
            for (int i = 0; i < 36; i++) player().getInventory().setItem(i, new ItemStack(Items.COBBLESTONE, 64));
            player().inventoryMenu.broadcastFullState();
        });
        ui("full_inventory_collect_refused", () -> button("Collect egg", "pasture-full-inventory"), ack -> {
            ReviewCommon.check(eggItems() == 0, "FULL_INVENTORY_NO_TOKEN");
            CompoundTag status = PastureBreeding.inspect(player());
            ReviewCommon.check(status.getBoolean("ready") && status.hasUUID("eggId"), "READY_EGG_PRESERVED_AFTER_FULL_INVENTORY");
            remember("pasture", status.getUUID("eggId"));
            verifyParentItemsAndRoll();
        });
        instant("isolated_ledger_progress_replay", () -> details.add("ledger_progress_probe",
                LedgerChecks.run(EggService.get(server), eggs.get("pasture"), ReviewCommon.CONTROL.resolve("synthetic-ledger-probe"))));
        instant("foreign_claim_revocation_setup", () -> {
            player().getInventory().clearContent(); player().inventoryMenu.broadcastFullState();
            var api = OpenPACServerAPI.get(server);
            api.getServerClaimsManager().claim(player().level().dimension().location(), FOREIGN_CLAIM, 0, 0, 0, false);
            ReviewCommon.check(!api.getChunkProtection().hasChunkAccess(player(), player().level().dimension().location(), 0, 0), "REAL_OPAC_REVOKED_ACCESS");
        });
        ui("foreign_claim_pending_collect_denied", () -> capture(args("pasture_request", "operation", "collect"), "pasture-claim-denied"), ack -> {
            ReviewCommon.check(eggItems() == 0 && !EggService.get(server).isCollected(eggs.get("pasture")), "OPAC_DENIED_COLLECT_NO_TOKEN");
            unchanged("pasture");
        });
        instant("restore_claim_access_control", () -> {
            OpenPACServerAPI.get(server).getServerClaimsManager().unclaim(player().level().dimension().location(), 0, 0);
            ReviewCommon.check(OpenPACServerAPI.get(server).getChunkProtection().hasChunkAccess(player(), player().level().dimension().location(), 0, 0), "OPAC_ACCESS_CONTROL_RESTORED");
        });
        ui("reopen_pending_native_pasture", () -> open(PASTURE, "PCGUI", null), ack ->
                ReviewCommon.check(PastureBreeding.inspect(player()).getBoolean("ready"), "PENDING_NATIVE_EGG_STILL_READY"));
        ui("native_collect_real_inventory_egg", () -> button("Collect egg", null), ack -> {
            ReviewCommon.check(eggCount(eggs.get("pasture")) == 1 && EggService.get(server).isCollected(eggs.get("pasture")), "NATIVE_COLLECT_ONE_TOKEN");
            unchanged("pasture");
        });
        ui("pasture_native_inventory_tooltip", () -> tooltip("pasture", "pasture-egg-tooltip"), ack -> tooltipMatches("pasture", ack));
        ui("native_chest_open_for_egg", () -> open(CHEST, "ContainerScreen", null), ack -> {});
        ui("native_egg_moved_into_chest", () -> move("pasture", false), ack -> {
            ReviewCommon.check(eggCount(eggs.get("pasture")) == 0 && chestEgg(eggs.get("pasture")), "EGG_MOVED_OUT_OF_PLAYER");
            lastRemaining = EggService.get(server).summary(eggs.get("pasture")).remainingTicks();
        });
        await("egg_incubation_pauses_in_chest", () -> {
            ReviewCommon.check(EggService.get(server).summary(eggs.get("pasture")).remainingTicks() == lastRemaining, "CHEST_INCUBATION_PAUSED");
            unchanged("pasture");
            return ticks - caseStarted >= 40;
        }, 60);
        ui("native_egg_returned_to_inventory", () -> move("pasture", true), ack -> unchanged("pasture"));
        ui("pasture_resource_reload", () -> args("resource_reload"), ack -> unchanged("pasture"));
        ui("pasture_tooltip_after_reload", () -> tooltip("pasture", "pasture-egg-reloaded"), ack -> tooltipMatches("pasture", ack));
        ui("close_inventory_for_incubation", () -> args("close"), ack -> {});
        await("pasture_egg_natural_hatch", () -> EggService.get(server).summary(eggs.get("pasture")).state().equals("HATCHED"), 1800);
        instant("pasture_hatched_payload_matches_tooltip", () -> {
            verifyHatch("pasture", false);
            ReviewCommon.check(eggCount(eggs.get("pasture")) == 0, "PASTURE_HATCH_TOKEN_RETIRED");
        });
        ui("native_pc_open_for_pasture_hatch", () -> open(PC, "PCGUI", null), ack -> {});
        ui("native_pc_pasture_hatch_preview", () -> preview("pasture", "pasture-egg-hatched"), ack -> {
            ReviewCommon.check(requireNonoperator && !player().hasPermissions(2), "NONOPERATOR_PASTURE_HATCH_PREVIEW");
            details.addProperty("pasture_to_hatch_and_preview_nonoperator", true);
        });
        ui("close_pc_before_command_egg", () -> args("close"), ack -> {});
        operatorCases();
        ui("operator_alias_normal_default_egg", () -> chat("/pokegiveegg BreedingReview eevee shiny=false"), ack -> {
            rememberNew("normal");
            ReviewCommon.check(!EggService.get(server).summary(eggs.get("normal")).shiny(), "NORMAL_COMMAND_EGG");
        });
        ui("command_normal_native_tooltip", () -> tooltip("normal", "command-normal-egg-tooltip"), ack -> tooltipMatches("normal", ack));
        instant("arm_native_receipt_interruption", () -> {
            receiptTarget = EggService.get(server).summary(eggs.get("normal")).pokemonId();
            receiptArmed = true;
        });
        ui("close_for_receipt_gap_hatch", () -> args("close"), ack -> {});
        await("native_child_saved_before_receipt_gap", () -> receiptIntercepted && nativeSaveCompleted, 1800);
        instant("receipt_gap_journal_still_hatching", () -> {
            ReviewCommon.check(EggService.get(server).summary(eggs.get("normal")).state().equals("HATCHING"), "RECEIPT_GAP_HATCHING");
            ReviewCommon.check(nativeCount(receiptTarget) == 1, "RECEIPT_GAP_NATIVE_CHILD_ONCE");
            verifyHatch("normal", false);
            details.addProperty("interruption", "Native child save/readback succeeded; delivery completion withheld before HATCHED journal acknowledgement; normal process stop follows");
            details.addProperty("native_save_completed_before_hold", nativeSaveCompleted);
        });
        ui("operator_shiny_explicit_payload", () -> chat("/givepokemonegg BreedingReview vulpix form=alola nature=timid gender=female shiny=true hp_iv=0 attack_iv=1 defence_iv=7 special_attack_iv=15 special_defence_iv=23 speed_iv=31"), ack -> {
            rememberNew("shiny");
            EggSummary summary = EggService.get(server).summary(eggs.get("shiny"));
            ReviewCommon.check(summary.shiny() && summary.form().equalsIgnoreCase("Alola")
                    && summary.nature().equals("cobblemon:timid") && summary.gender().equals("female"), "EXPLICIT_SHINY_PROPERTIES");
            ReviewCommon.check(List.of(summary.hp(), summary.attack(), summary.defence(), summary.specialAttack(), summary.specialDefence(), summary.speed())
                    .equals(List.of(0, 1, 7, 15, 23, 31)), "EXPLICIT_SIX_IV_VALUES");
        });
        ui("command_shiny_native_tooltip", () -> tooltip("shiny", "command-shiny-egg-tooltip"), ack -> tooltipMatches("shiny", ack));
        ui("shiny_native_inventory_move", () -> move("shiny", true), ack -> unchanged("shiny"));
        ui("command_shiny_resource_reload", () -> args("resource_reload"), ack -> unchanged("shiny"));
        ui("command_shiny_tooltip_after_reload", () -> tooltip("shiny", "command-shiny-before-restart"), ack -> tooltipMatches("shiny", ack));
        instant("persist_unhatched_and_interrupted_state", this::saveExpectations);
        ui("finish_first_native_client", () -> args("finish"), ack -> {});
    }

    private void operatorCases() {
        instant("grant_operator_after_nonop_gameplay", () -> {
            ReviewCommon.check(requireNonoperator && details.has("pasture_to_hatch_and_preview_nonoperator")
                    && details.get("pasture_to_hatch_and_preview_nonoperator").getAsBoolean(), "NONOPERATOR_PASTURE_GATE_BEFORE_OPERATOR");
            requireNonoperator = false;
            server.getPlayerList().op(player().getGameProfile());
            ReviewCommon.check(player().hasPermissions(2), "REAL_OPERATOR_PERMISSION");
        });
        ui("operator_usage_message", () -> chat("/givepokemonegg"), ack -> {
            for (ItemStack stack : player().getInventory().items) if (EggService.eggId(stack).isPresent())
                ReviewCommon.check(EggService.eggId(stack).orElseThrow().equals(eggs.get("pasture")), "USAGE_NO_EXTRA_EGG");
        });
        ui("native_target_completion", () -> complete("/givepokemonegg ", List.of("BreedingReview"), List.of(), null), ack -> {});
        ui("native_species_completion", () -> complete("/givepokemonegg BreedingReview vul", List.of("vulpix"), List.of(), "command-species-completion"), ack -> {});
        ui("native_form_completion", () -> complete("/givepokemonegg BreedingReview vulpix form=", List.of("form=alola"), List.of(), "command-form-completion"), ack -> {});
        ui("native_nature_completion", () -> complete("/givepokemonegg BreedingReview vulpix nature=ti", List.of("nature=timid"), List.of(), null), ack -> {});
        ui("native_form_gender_completion", () -> complete("/givepokemonegg BreedingReview rotom gender=", List.of("gender=genderless"), List.of("gender=male", "gender=female"), null), ack -> {});
        ui("native_shiny_completion", () -> complete("/givepokemonegg BreedingReview eevee shiny=", List.of("shiny=true", "shiny=false"), List.of(), null), ack -> {});
        ui("native_iv_completion", () -> complete("/givepokemonegg BreedingReview eevee speed_iv=", List.of("speed_iv=0", "speed_iv=31"), List.of("speed_iv=32"), null), ack -> {});
        ui("native_duplicate_key_completion_omitted", () -> complete("/givepokemonegg BreedingReview eevee hp_iv=3 ", List.of("attack_iv="), List.of("hp_iv="), null), ack -> {});
        Map<String, String> invalid = new LinkedHashMap<>();
        invalid.put("unknown_species", "not_a_registered_pokemon");
        invalid.put("unknown_form", "eevee form=not_a_form");
        invalid.put("unknown_nature", "eevee nature=not_a_nature");
        invalid.put("impossible_gender", "rotom gender=female");
        invalid.put("invalid_shiny", "eevee shiny=perhaps");
        invalid.put("invalid_iv_range", "eevee hp_iv=32");
        invalid.put("invalid_negative_iv", "eevee attack_iv=-1");
        invalid.put("unknown_property", "eevee min_perfect_ivs=6");
        invalid.put("duplicate_alias", "eevee defence_iv=3 defense_iv=4");
        Map<String, String> feedback = Map.of(
                "unknown_species", "Invalid Pokémon name",
                "unknown_form", "Unknown form 'not_a_form'",
                "unknown_nature", "Unknown nature: not_a_nature",
                "impossible_gender", "That gender is not valid for ",
                "invalid_shiny", "Shiny must be true or false.",
                "invalid_iv_range", "hp_iv must be an integer from 0 to 31.",
                "invalid_negative_iv", "attack_iv must be an integer from 0 to 31.",
                "unknown_property", "Unsupported egg property: min_perfect_ivs.",
                "duplicate_alias", "Duplicate egg property: defence_iv");
        for (var entry : invalid.entrySet()) ui("command_rejects_" + entry.getKey(),
                () -> chat("/givepokemonegg BreedingReview " + entry.getValue()), ack -> {
                    // These existing validation cases run only after the nonoperator pasture hatch.
                    for (ItemStack stack : player().getInventory().items) if (EggService.eggId(stack).isPresent())
                        ReviewCommon.check(EggService.eggId(stack).orElseThrow().equals(eggs.get("pasture")), "INVALID_COMMAND_CREATED_EGG");
                    ReviewCommon.check(ack.get("chat_baseline_cleared").getAsBoolean(), "NATIVE_COMMAND_FRESH_CHAT_BASELINE");
                    boolean freshResponse = false;
                    for (var message : ack.getAsJsonArray("chat"))
                        if (message.getAsString().contains(feedback.get(entry.getKey()))) freshResponse = true;
                    ReviewCommon.check(freshResponse, "NATIVE_FRESH_VALIDATION_FEEDBACK");
                });
    }

    private void restart() throws Exception {
        JsonObject saved = ReviewCommon.read(ReviewCommon.ROOT.resolve("saved-expectations.json"));
        male = UUID.fromString(ReviewCommon.string(saved, "male")); female = UUID.fromString(ReviewCommon.string(saved, "female"));
        for (String name : List.of("pasture", "normal", "shiny")) {
            eggs.put(name, UUID.fromString(ReviewCommon.string(saved.getAsJsonObject("eggs"), name)));
            expected.put(name, saved.getAsJsonObject("expected").getAsJsonObject(name));
        }
        lastRemaining = saved.get("shiny_remaining_ticks").getAsLong();
        instant("restarted_same_native_world", () -> {
            ReviewCommon.check(server.getWorldPath(LevelResource.ROOT).toRealPath().getFileName().toString().equals("breeding-review"), "SAME_NATIVE_WORLD");
            ReviewCommon.check(pasture().getTetheredPokemon().size() == 2, "NATIVE_PARENTS_SURVIVED_RESTART");
            unchanged("shiny"); unchanged("normal");
            EggSummary shiny = EggService.get(server).summary(eggs.get("shiny"));
            ReviewCommon.check(shiny.state().equals("ISSUED") && shiny.remainingTicks() > 0 && shiny.remainingTicks() <= lastRemaining,
                    "UNHATCHED_PROGRESS_SURVIVED_RESTART");
        });
        await("interrupted_hatch_reconciles_once", () -> EggService.get(server).summary(eggs.get("normal")).state().equals("HATCHED"), 400);
        instant("interrupted_child_identity_and_token_retired", () -> {
            verifyHatch("normal", false);
            ReviewCommon.check(eggCount(eggs.get("normal")) == 0, "INTERRUPTED_STALE_TOKEN_RETIRED");
            details.addProperty("receipt_gap_restart_reconciled", true);
        });
        ui("native_pc_open_for_reconciled_normal_hatch", () -> open(PC, "PCGUI", null), ack -> {});
        ui("native_pc_reconciled_normal_hatch_preview", () -> preview("normal", "command-normal-egg-hatched"), ack -> {});
        ui("close_pc_after_reconciled_normal_preview", () -> args("close"), ack -> {});
        ui("shiny_native_tooltip_after_restart", () -> tooltip("shiny", "command-shiny-after-restart"), ack -> tooltipMatches("shiny", ack));
        instant("duplicate_token_and_full_party_setup", () -> {
            ItemStack original = player().getInventory().items.stream().filter(s -> EggService.eggId(s).map(eggs.get("shiny")::equals).orElse(false)).findFirst().orElseThrow();
            int empty = player().getInventory().getFreeSlot(); ReviewCommon.check(empty >= 0, "DUPLICATE_FIXTURE_SLOT");
            player().getInventory().setItem(empty, original.copy()); player().inventoryMenu.broadcastFullState();
            var party = Cobblemon.INSTANCE.getStorage().getParty(player());
            while (party.getFirstAvailablePosition() != null) party.add(PokemonProperties.Companion.parse("magikarp level=5").create(player()));
            ReviewCommon.check(eggCount(eggs.get("shiny")) == 2, "DUPLICATE_ACTUAL_TOKEN_INJECTED");
            details.addProperty("duplicate_fault", "One byte-identical copy of the actual collected token placed in a second synthetic player slot");
        });
        ui("close_for_shiny_natural_incubation", () -> args("close"), ack -> {});
        await("shiny_duplicate_tokens_hatch_once", () -> EggService.get(server).summary(eggs.get("shiny")).state().equals("HATCHED"), 1800);
        instant("shiny_full_party_native_pc_delivery", () -> {
            verifyHatch("shiny", true);
            ReviewCommon.check(eggCount(eggs.get("shiny")) == 0, "BOTH_DUPLICATE_TOKENS_RETIRED");
            unchanged("pasture"); verifyHatch("pasture", false);
        });
        ui("native_pc_open_for_shiny_hatch", () -> open(PC, "PCGUI", null), ack -> {});
        ui("native_pc_shiny_hatch_preview", () -> preview("shiny", "command-shiny-egg-hatched"), ack -> {});
        ui("native_pasture_reopens_after_restart", () -> open(PASTURE, "PCGUI", "pasture-after-restart"), ack ->
                ReviewCommon.check(pasture().getTetheredPokemon().size() == 2, "PARENTS_REMAIN_IN_NATIVE_PASTURE"));
        ui("finish_restart_native_client", () -> args("finish"), ack -> {});
    }

    private void setup() throws Exception {
        var world = server.overworld();
        world.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, server);
        world.setDayTime(6000);
        for (int x = -3; x <= 22; x++) for (int z = -3; z <= 20; z++) world.setBlock(new BlockPos(x, 80, z), Blocks.STONE.defaultBlockState(), 3);
        server.getPlayerList().deop(player().getGameProfile());
        requireNonoperator = true;
        player().setGameMode(GameType.SURVIVAL); player().setInvulnerable(true);
        player().getFoodData().setFoodLevel(20); player().getInventory().clearContent();
        var pastureBlock = BuiltInRegistries.BLOCK.get(ResourceLocation.parse("cobblemon:pasture"));
        ReviewCommon.check(pastureBlock instanceof PastureBlock, "NATIVE_PASTURE_REGISTERED");
        // Exact native getStateForPlacement derives this value from the target fluid;
        // PastureBlock.defaultBlockState alone leaves WATERLOGGED at its generic default.
        var pastureState = pastureBlock.defaultBlockState().setValue(BlockStateProperties.WATERLOGGED,
                world.getFluidState(PASTURE).getType() == Fluids.WATER);
        ReviewCommon.check(!pastureState.getValue(BlockStateProperties.WATERLOGGED), "SYNTHETIC_PASTURE_DRY_PLACEMENT");
        world.setBlock(PASTURE, pastureState, 3);
        pastureBlock.setPlacedBy(world, PASTURE, world.getBlockState(PASTURE), player(), new ItemStack(pastureBlock.asItem()));
        details.addProperty("synthetic_pasture_dry_placement", true);
        world.setBlock(CHEST, Blocks.CHEST.defaultBlockState(), 3);
        var pcBlock = BuiltInRegistries.BLOCK.get(ResourceLocation.parse("cobblemon:pc"));
        ReviewCommon.check(pcBlock != Blocks.AIR, "NATIVE_PC_REGISTERED");
        world.setBlock(PC, pcBlock.defaultBlockState(), 3);
        pcBlock.setPlacedBy(world, PC, world.getBlockState(PC), player(), new ItemStack(pcBlock.asItem()));
        var pc = Cobblemon.INSTANCE.getStorage().getPC(player());
        ReviewCommon.check(!pc.iterator().hasNext(), "SYNTHETIC_PC_INITIAL_EMPTY");
        for (int i = 0; i < 2; i++) {
            Pokemon parent = PokemonProperties.Companion.parse("eevee level=20 gender=" + (i == 0 ? "male" : "female")
                    + " shiny=false hp_iv=31 attack_iv=31 defence_iv=31 special_attack_iv=31 special_defence_iv=31 speed_iv=31").create(player());
            parent.setOriginalTrainer(player().getUUID()); parent.refreshOriginalTrainer();
            String heldName = i == 0 ? "cobblemon:destiny_knot" : "cobblemon:power_bracer";
            var heldItem = BuiltInRegistries.ITEM.get(ResourceLocation.parse(heldName));
            ReviewCommon.check(heldItem != Items.AIR, "NATIVE_BREEDING_HELD_ITEM_REGISTERED");
            parent.swapHeldItem(new ItemStack(heldItem), false, false);
            ReviewCommon.check(parent.heldItem().is(heldItem), "PARENT_ACTUAL_HELD_ITEM");
            for (Stats stat : STATS) ReviewCommon.check(parent.getIvs().getOrDefault(stat) == 31, "PARENT_ALL_SIX_IVS_31");
            pc.set(new PCPosition(0, i), parent);
            if (i == 0) male = parent.getUuid(); else female = parent.getUuid();
        }
        near(PASTURE);
        player().inventoryMenu.broadcastFullState();
    }

    private void legacyEvents() {
        ReviewCommon.check(RebalanceConfig.RANDOMIZE_EGG_IVS.get(), "LEGACY_POLICY_ENABLED");
        PokemonProperties properties = PokemonProperties.Companion.parse("eevee hp_iv=31 attack_iv=31 defence_iv=31 special_attack_iv=31 special_defence_iv=31 speed_iv=31");
        properties.setMinPerfectIVs(6);
        CobblemonEvents.HATCH_EGG_PRE.post(new HatchEggEvent.Pre(properties, player()));
        ReviewCommon.check(properties.getIvs() == null && properties.getMinPerfectIVs() == null, "GENERIC_PRE_STILL_CLEARS_IV_REQUEST");
        JsonArray samples = new JsonArray(); boolean changed = false;
        for (int sample = 0; sample < 4; sample++) {
            Pokemon child = PokemonProperties.Companion.parse("eevee").create(player());
            for (Stats stat : STATS) child.setIV(stat, 31);
            CobblemonEvents.HATCH_EGG_POST.post(new HatchEggEvent.Post(player(), child));
            JsonArray values = new JsonArray();
            for (Stats stat : STATS) {
                int iv = child.getIvs().getOrDefault(stat); ReviewCommon.check(iv >= 0 && iv <= 31, "LEGACY_IV_RANGE");
                changed |= iv != 31; values.add(iv);
            }
            samples.add(values);
        }
        ReviewCommon.check(changed, "GENERIC_POST_STILL_REROLLS");
        details.add("generic_untrusted_hatch_iv_samples", samples);
    }

    private void saveExpectations() throws Exception {
        EggSummary shiny = EggService.get(server).summary(eggs.get("shiny"));
        ReviewCommon.check(shiny.state().equals("ISSUED") && shiny.remainingTicks() > 100, "SHINY_RESTART_STILL_UNHATCHED");
        ReviewCommon.check(EggService.get(server).summary(eggs.get("normal")).state().equals("HATCHING") && nativeSaveCompleted, "GAP_REMAINS_UNACKNOWLEDGED");
        var saved = new JsonObject(); saved.addProperty("male", male.toString()); saved.addProperty("female", female.toString());
        saved.add("eggs", ReviewCommon.JSON.toJsonTree(eggs)); saved.add("expected", ReviewCommon.JSON.toJsonTree(expected));
        saved.addProperty("shiny_remaining_ticks", shiny.remainingTicks());
        ReviewCommon.write(ReviewCommon.ROOT.resolve("saved-expectations.json"), saved);
        details.add("saved_egg_payloads", ReviewCommon.JSON.toJsonTree(expected));
        details.addProperty("unhatched_shiny_remaining_at_save", shiny.remainingTicks());
        server.getPlayerList().saveAll(); server.saveAllChunks(false, true, true);
    }

    public static boolean holdThisReceipt() {
        if (!ReviewCommon.PHASE.equals("first") || !receiptArmed || receiptTarget == null || server == null) return false;
        if (nativeCount(receiptTarget) != 1) return false;
        receiptArmed = false; receiptIntercepted = true;
        return true;
    }
    private static ServerPlayer player() { return server.getPlayerList().getPlayerByName("BreedingReview"); }
    private static PokemonPastureBlockEntity pasture() {
        return (PokemonPastureBlockEntity) server.overworld().getBlockEntity(PASTURE);
    }
    private static List<Pokemon> pokemon() {
        List<Pokemon> result = new ArrayList<>();
        for (Pokemon p : Cobblemon.INSTANCE.getStorage().getParty(player())) if (p != null) result.add(p);
        for (Pokemon p : Cobblemon.INSTANCE.getStorage().getPC(player())) if (p != null) result.add(p);
        return result;
    }
    private static long nativeCount(UUID id) { return pokemon().stream().filter(p -> p.getUuid().equals(id)).count(); }
    private static void near(BlockPos pos) { player().teleportTo(server.overworld(), pos.getX() + .5, 81, pos.getZ() - 2.5, 0, 15); }
    private static int eggItems() { return player().getInventory().items.stream().filter(s -> s.is(BreedingMod.EGG.get())).mapToInt(ItemStack::getCount).sum(); }
    private static int eggCount(UUID id) { return player().getInventory().items.stream().filter(s -> EggService.eggId(s).map(id::equals).orElse(false)).mapToInt(ItemStack::getCount).sum(); }
    private static boolean chestEgg(UUID id) {
        var chest = (ChestBlockEntity) server.overworld().getBlockEntity(CHEST);
        for (int i = 0; i < chest.getContainerSize(); i++) if (EggService.eggId(chest.getItem(i)).map(id::equals).orElse(false)) return true;
        return false;
    }
    private void noCycle() {
        CompoundTag state = PastureBreeding.inspect(player());
        ReviewCommon.check(!state.getBoolean("eligible") && !state.getBoolean("active") && !state.getBoolean("ready") && eggItems() == 0, "INVALID_PAIR_NO_CYCLE");
    }
    private void verifyParentItemsAndRoll() {
        var parents = new JsonArray();
        for (UUID id : List.of(male, female)) {
            Pokemon parent = pokemon().stream().filter(p -> p.getUuid().equals(id)).findFirst().orElseThrow();
            var row = pokemonFields(parent);
            row.addProperty("held_item", BuiltInRegistries.ITEM.getKey(parent.heldItem().getItem()).toString());
            parents.add(row);
        }
        ReviewCommon.check(parents.get(0).getAsJsonObject().get("held_item").getAsString().equals("cobblemon:destiny_knot")
                && parents.get(1).getAsJsonObject().get("held_item").getAsString().equals("cobblemon:power_bracer"), "NATIVE_PARENT_HELD_ITEMS_PRESERVED");
        var child = EggService.get(server).summary(eggs.get("pasture"));
        List<Integer> values = List.of(child.hp(), child.attack(), child.defence(), child.specialAttack(), child.specialDefence(), child.speed());
        ReviewCommon.check(values.stream().allMatch(iv -> iv >= 0 && iv <= 31), "PASTURE_FINAL_IV_RANGE");
        details.add("all_31_parents_with_native_held_items", parents);
        details.add("pasture_final_six_ivs", ReviewCommon.JSON.toJsonTree(values));
        details.addProperty("pasture_values_differing_from_parent_31", values.stream().filter(iv -> iv != 31).count());
        details.addProperty("iv_evidence_scope", "Observed saved native roll with Destiny Knot and Power Bracer parents; independent source and unchanged IvTools class establish six independent uniform 0..31 draws, including legitimate coincidental31s");
    }
    private void remember(String name, UUID id) {
        eggs.put(name, id);
        expected.put(name, stable(ReviewCommon.JSON.toJsonTree(EggService.get(server).summary(id)).getAsJsonObject()));
    }
    private void rememberNew(String name) {
        var found = player().getInventory().items.stream().map(EggService::eggId).filter(java.util.Optional::isPresent)
                .map(java.util.Optional::orElseThrow).filter(id -> !eggs.containsValue(id)).distinct().toList();
        ReviewCommon.check(found.size() == 1, "ONE_NEW_COMMAND_EGG"); remember(name, found.getFirst());
    }
    private static JsonObject stable(JsonObject input) {
        JsonObject value = input.deepCopy(); value.remove("remainingTicks"); value.remove("state"); return value;
    }
    private void unchanged(String name) {
        JsonObject now = stable(ReviewCommon.JSON.toJsonTree(EggService.get(server).summary(eggs.get(name))).getAsJsonObject());
        ReviewCommon.check(now.equals(expected.get(name)), "SAVED_PAYLOAD_STABLE");
    }
    private void tooltipMatches(String name, JsonObject ack) {
        unchanged(name);
        ReviewCommon.check(stable(ack.getAsJsonObject("display")).equals(expected.get(name)), "CLIENT_TOOLTIP_MATCHES_SAVED_PAYLOAD");
        ReviewCommon.check(ack.get("native_glint").getAsBoolean() == expected.get(name).get("shiny").getAsBoolean(), "NATIVE_GLINT_MATCHES_SHINY");
        ReviewCommon.check(ack.getAsJsonArray("tooltip").size() >= 6, "NATIVE_TOOLTIP_DETAILS_PRESENT");
    }
    private void verifyHatch(String name, boolean inPc) {
        UUID egg = eggs.get(name); EggSummary summary = EggService.get(server).summary(egg);
        ReviewCommon.check(nativeCount(summary.pokemonId()) == 1, "HATCH_NATIVE_UUID_EXACTLY_ONCE");
        Pokemon actual = pokemon().stream().filter(p -> p.getUuid().equals(summary.pokemonId())).findFirst().orElseThrow();
        Pokemon saved = Pokemon.Companion.loadFromNBT(server.registryAccess(), EggService.get(server).savedPokemon(egg));
        ReviewCommon.check(pokemonFields(actual).equals(pokemonFields(saved)), "HATCH_MATCHES_COMPLETE_SELECTED_FIELDS");
        ReviewCommon.check(actual.getMoveSet().getNBT().equals(saved.getMoveSet().getNBT()), "HATCH_MOVES_PRESERVED");
        if (inPc) {
            boolean found = false;
            for (Pokemon p : Cobblemon.INSTANCE.getStorage().getPC(player())) if (p != null && p.getUuid().equals(actual.getUuid())) found = true;
            ReviewCommon.check(found, "FULL_PARTY_NATIVE_PC_OVERFLOW");
        }
        unchanged(name);
        details.add(name + "_hatched", pokemonFields(actual));
    }
    private static JsonObject pokemonFields(Pokemon p) {
        var value = new JsonObject(); value.addProperty("uuid", p.getUuid().toString());
        value.addProperty("species", p.getSpecies().getResourceIdentifier().toString()); value.addProperty("form", p.getForm().getName());
        value.addProperty("nature", p.getNature().getName().toString()); value.addProperty("gender", p.getGender().name().toLowerCase(Locale.ROOT));
        value.addProperty("ability", p.getAbility().getName()); value.addProperty("shiny", p.getShiny()); value.addProperty("level", p.getLevel());
        var ivs = new JsonArray(); for (Stats stat : STATS) ivs.add(p.getIvs().getOrDefault(stat)); value.add("ivs", ivs);
        var moves = new JsonArray(); p.getMoveSet().getMoves().forEach(m -> moves.add(m.getName())); value.add("moves", moves);
        return value;
    }

    private void instant(String name, Work body) { cases.add(new Case(name, body, () -> true, 60)); }
    private void await(String name, Probe probe, int timeout) { cases.add(new Case(name, () -> {}, probe, timeout)); }
    private void ui(String name, Supplier<JsonObject> action, Check check) {
        cases.add(new Case(name, () -> {
            JsonObject request = action.get(); token = ReviewCommon.PHASE + "-" + (++sequence);
            request.addProperty("token", token); ReviewCommon.write(ReviewCommon.CONTROL.resolve("request.json"), request);
        }, () -> {
            Path ack = ReviewCommon.CONTROL.resolve("ack.json");
            if (!Files.exists(ack)) return false;
            JsonObject value = ReviewCommon.read(ack);
            if (!token.equals(ReviewCommon.string(value, "token")) || !ReviewCommon.PROCESSED.contains(token)) return false;
            ReviewCommon.check(ReviewCommon.string(value, "status").equals("PASS"), "CLIENT_ACTION_RECEIPT");
            lastAck = value.deepCopy(); clientActions.add(lastAck);
            check.verify(value); return true;
        }, 2400));
    }
    private static JsonObject args(String action, String... pairs) {
        JsonObject result = new JsonObject(); result.addProperty("action", action);
        for (int i = 0; i < pairs.length; i += 2) result.addProperty(pairs[i], pairs[i + 1]);
        return result;
    }
    private static JsonObject capture(JsonObject request, String name) { if (name != null) request.addProperty("capture", name); return request; }
    private static JsonObject button(String name, String screenshot) { return capture(args("button", "label", name), screenshot); }
    private static JsonObject chat(String text) { return args("chat", "text", text); }
    private static JsonObject open(BlockPos position, String screen, String screenshot) {
        near(position);
        return capture(args("open_block", "x", "" + position.getX(), "y", "" + position.getY(), "z", "" + position.getZ(), "screen", screen), screenshot);
    }
    private JsonObject tooltip(String name, String screenshot) { return capture(args("inventory", "egg", eggs.get(name).toString()), screenshot); }
    private JsonObject move(String name, boolean toPlayer) {
        JsonObject action = args("move_egg", "egg", eggs.get(name).toString()); action.addProperty("to_player", toPlayer); return action;
    }
    private JsonObject preview(String name, String screenshot) {
        return capture(args("preview_pokemon", "pokemon", EggService.get(server).summary(eggs.get(name)).pokemonId().toString()), screenshot);
    }
    private static JsonObject complete(String text, List<String> contains, List<String> excludes, String screenshot) {
        JsonObject request = capture(args("complete", "text", text), screenshot);
        request.add("contains", ReviewCommon.JSON.toJsonTree(contains)); request.add("excludes", ReviewCommon.JSON.toJsonTree(excludes)); return request;
    }
    private static JsonObject nativeStorage() {
        var manager = Cobblemon.INSTANCE.getStorage();
        List<PokemonStore<?>> stores = List.of(manager.getParty(player()), manager.getPC(player()));
        JsonObject result = new JsonObject();
        for (int index = 0; index < stores.size(); index++) {
            var store = stores.get(index);
            int matches = 0;
            String adapter = "UNRESOLVED";
            for (var factory : ((StoreManagerAccess) manager).unyielding$getFactories()) {
                if (!(factory instanceof FileBackedPokemonStoreFactory<?> fileFactory)) continue;
                FileStoreFactoryAccess access = (FileStoreFactoryAccess) fileFactory;
                Object cache = access.unyielding$getStoreCaches().get(store.getClass());
                if (!(cache instanceof StoreCacheAccess mapped) || mapped.unyielding$getCacheMap().get(store.getUuid()) != store) continue;
                matches++;
                adapter = switch (access.unyielding$getAdapter().getClass().getName()) {
                    case "com.cobblemon.mod.common.api.storage.adapter.flatfile.NBTStoreAdapter" -> "NBTStoreAdapter";
                    case "com.cobblemon.mod.common.api.storage.adapter.flatfile.JSONStoreAdapter" -> "JSONStoreAdapter";
                    default -> "UNSUPPORTED";
                };
            }
            JsonObject selected = new JsonObject();
            selected.addProperty("matching_factories", matches);
            selected.addProperty("factory", matches == 1 ? "FileBackedPokemonStoreFactory" : "UNRESOLVED_OR_AMBIGUOUS");
            selected.addProperty("adapter", adapter);
            result.add(index == 0 ? "party" : "pc", selected);
        }
        return result;
    }

    private JsonObject nativeDiagnostic() {
        JsonObject result = new JsonObject();
        try { if (server != null && player() != null) result.add("native_storage", nativeStorage()); }
        catch (Throwable ignored) { result.addProperty("native_storage_readable", false); }
        if (server == null) return result;
        try {
            EggService service = EggService.get(server);
            result.addProperty("service_state", service.status().equals("ready") ? "READY" : "UNAVAILABLE");
            Field field = EggService.class.getDeclaredField("ledger"); field.setAccessible(true);
            Object ledger = field.get(service);
            if (ledger == null) { result.addProperty("ledger_available", false); return result; }
            Method get = ledger.getClass().getDeclaredMethod("egg", UUID.class); get.setAccessible(true);
            JsonObject records = new JsonObject();
            for (var entry : eggs.entrySet()) {
                if (!List.of("pasture", "normal", "shiny").contains(entry.getKey())) continue;
                JsonObject saved = new JsonObject();
                CompoundTag record = (CompoundTag) get.invoke(ledger, entry.getValue());
                saved.addProperty("record_present", record != null);
                if (record != null) {
                    saved.addProperty("state", allowed(record.getString("state"), List.of("READY", "CLAIMING", "ISSUED", "HATCHING", "HATCHED", "HELD")));
                    saved.addProperty("phase", allowed(record.getString("phase"), List.of("PREPARED", "ATTEMPTED")));
                    saved.addProperty("claim_phase", allowed(record.getString("claim_phase"), List.of("PREPARED", "ATTEMPTED")));
                    saved.addProperty("reason_code", heldReason(record.getString("error")));
                    saved.addProperty("saved_remaining_ticks", record.getLong("remaining"));
                    saved.addProperty("issued", record.getBoolean("issued"));
                    saved.addProperty("native_child_count", player() != null ? nativeCount(record.getUUID("pokemon")) : -1);
                }
                records.add(entry.getKey(), saved);
            }
            result.add("authoritative_egg_records", records);
        } catch (Throwable ignored) { result.addProperty("egg_records_readable", false); }
        return result;
    }
    private static String allowed(String value, List<String> accepted) {
        return value.isEmpty() ? "NONE" : accepted.contains(value) ? value : "UNRECOGNIZED";
    }
    private static String heldReason(String reason) {
        return switch (reason) {
            case "" -> "NONE";
            case "This Pokemon storage format has no breeding receipt support" -> "UNSUPPORTED_NATIVE_STORAGE_FORMAT";
            case "This Pokemon storage backend has no breeding receipt support" -> "UNSUPPORTED_NATIVE_STORAGE_BACKEND";
            case "Ambiguous Pokemon storage backend" -> "AMBIGUOUS_NATIVE_STORAGE_BACKEND";
            case "Pokemon storage cannot acknowledge egg delivery" -> "NATIVE_STORAGE_RECEIPT_UNAVAILABLE";
            case "Egg delivery stores changed; this egg is held" -> "NATIVE_DELIVERY_STORES_CHANGED";
            case "A hatch handler changed this finalized egg's properties" -> "HATCH_EVENT_CHANGED_FINALIZED_PAYLOAD";
            case "Egg identity already appears before its first hatch attempt", "Egg identity appeared during preparation",
                    "Duplicate Pokemon identity in native stores", "Offspring appeared before insertion" -> "NATIVE_CHILD_IDENTITY_CONFLICT";
            case "Saved offspring is absent from the live store; preserve files and reconnect for recovery" -> "SAVED_CHILD_NOT_IN_LIVE_STORE";
            case "An offspring exists in a native recovery image; preserve files for reconciliation" -> "CHILD_IN_RECOVERY_IMAGE";
            case "Native party/PC insertion returned false; preserve the attempt for reconciliation" -> "NATIVE_INSERTION_RETURNED_FALSE";
            case "Offspring was routed to an unsupported destination" -> "UNSUPPORTED_NATIVE_INSERTION_DESTINATION";
            case "Offspring receipt is not unique" -> "NATIVE_CHILD_RECEIPT_NOT_UNIQUE";
            case "Offspring receipt digest differs" -> "NATIVE_CHILD_RECEIPT_DIGEST_MISMATCH";
            case "The offspring differs from the saved egg tooltip", "The offspring receipt identity differs" -> "NATIVE_CHILD_PAYLOAD_MISMATCH";
            case "Saved egg payload checksum differs", "Saved egg Pokemon identity differs", "Saved egg Pokemon cannot be decoded" -> "SAVED_PAYLOAD_INVALID";
            default -> reason.startsWith("Native insertion did not return a receipt: ") ? "NATIVE_INSERTION_EXCEPTION"
                    : reason.startsWith("The offspring changed saved ") ? "NATIVE_CHILD_FIELDS_CHANGED" : "UNCLASSIFIED_HELD_REASON";
        };
    }
    private void fail(Throwable failure) {
        done = true;
        ReviewCommon.failure("server", current, failure);
        try {
            JsonObject result = ReviewCommon.read(ReviewCommon.OUT.resolve("server.json"));
            if (lastAck != null) result.add("last_client_action", lastAck.deepCopy());
            result.add("acknowledged_client_actions", clientActions.deepCopy());
            result.add("native_diagnostic", nativeDiagnostic());
            result.add("completed_checks", outcomes.deepCopy());
            if (details.has("native_nbt_probe")) result.add("native_nbt_probe", details.get("native_nbt_probe"));
            if (details.has("ledger_progress_probe")) result.add("ledger_progress_probe", details.get("ledger_progress_probe"));
            ReviewCommon.write(ReviewCommon.OUT.resolve("server.json"), result);
        } catch (Throwable ignored) { }
    }
}
