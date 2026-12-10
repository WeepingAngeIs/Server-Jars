package dev.unyielding.breeding.egg;

import com.cobblemon.mod.common.Cobblemon;
import com.cobblemon.mod.common.api.Priority;
import com.cobblemon.mod.common.api.events.CobblemonEvents;
import com.cobblemon.mod.common.api.events.pokemon.HatchEggEvent;
import com.cobblemon.mod.common.api.pokemon.PokemonPropertyExtractor;
import com.cobblemon.mod.common.api.storage.PokemonStore;
import com.cobblemon.mod.common.api.storage.StorePosition;
import com.cobblemon.mod.common.api.storage.pc.PCStore;
import com.cobblemon.mod.common.pokemon.OriginalTrainerType;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.unyielding.breeding.BreedingConfig;
import dev.unyielding.breeding.BreedingMod;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.nbt.TagParser;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.storage.LevelResource;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CompletableFuture;
import java.util.function.BiConsumer;
import java.util.function.Supplier;

/** One durable entitlement per egg. Native store receipt precedes the terminal tombstone. */
public final class EggService {
    public static final String ITEM_DATA = "unyielding_egg";
    public static final String CHILD_MARKER = "unyielding_birth_egg";
    private static final String CHILD_DIGEST = "unyielding_birth_digest";
    private static final Map<MinecraftServer, EggService> SERVICES = new ConcurrentHashMap<>();
    private static boolean pendingActionsRegistered;
    private final MinecraftServer server;
    private EggLedger ledger;
    private String unavailable;
    private boolean stopping;
    private final Map<UUID, Long> remaining = new HashMap<>();
    private final Map<UUID, Integer> lastProgressTick = new HashMap<>();
    private final Map<UUID, Integer> retryAt = new HashMap<>();
    private final Set<UUID> inFlight = new HashSet<>();

    public record CollectionResult(boolean success, boolean already, String message) {}
    public record StationEntry(UUID stationId, UUID owner, CompoundTag data) {
        public StationEntry { data = data.copy(); }
        @Override public CompoundTag data() { return data.copy(); }
    }

    private EggService(MinecraftServer server) {
        this.server = server;
        try { ledger = new EggLedger(server.getWorldPath(LevelResource.ROOT).resolve("unyielding-breeding")); }
        catch (IOException failure) {
            unavailable = "Breeding history needs recovery: " + failure.getMessage();
            BreedingMod.LOGGER.error("[breeding] {}. Existing files were preserved.", unavailable, failure);
        }
    }

    public static void start(MinecraftServer server) {
        SERVICES.computeIfAbsent(server, EggService::new);
        registerPendingActions();
    }

    private static synchronized void registerPendingActions() {
        if (pendingActionsRegistered) return;
        // Cancel complete native actions before their other participant or event side
        // effects can change. Store guards remain the final boundary for direct calls.
        CobblemonEvents.TRADE_EVENT_PRE.subscribe(Priority.HIGHEST, event -> {
            if (blocksMutation(event.getTradeParticipant1Pokemon()) || blocksMutation(event.getTradeParticipant2Pokemon())) event.cancel();
        });
        CobblemonEvents.POKEMON_RELEASED_EVENT_PRE.subscribe(Priority.HIGHEST, event -> {
            if (blocksMutation(event.getPokemon())) event.cancel();
        });
        CobblemonEvents.POKEMON_SENT_PRE.subscribe(Priority.HIGHEST, event -> {
            if (blocksMutation(event.getPokemon())) event.cancel();
        });
        pendingActionsRegistered = true;
    }
    public static EggService get(MinecraftServer server) {
        EggService service = SERVICES.get(server);
        if (service == null) throw new IllegalStateException("Breeding is not ready yet");
        return service;
    }
    public static void stop(MinecraftServer server) {
        EggService service = SERVICES.get(server);
        if (service == null) return;
        try {
            if (service.ledger != null) {
                if (service.unavailable == null) service.checkpointProgress();
            }
        } catch (Exception failure) { BreedingMod.LOGGER.error("[breeding] Could not close egg history", failure); }
        finally {
            service.stopping = true;
            try { if (service.ledger != null) service.ledger.close(); }
            catch (IOException failure) { BreedingMod.LOGGER.error("[breeding] Could not close egg ledger", failure); }
            SERVICES.remove(server);
        }
    }

    public String status() { return unavailable == null ? "ready" : unavailable; }

    public UUID createOnce(ServerPlayer recipient, String creationKey, Supplier<Pokemon> finalizedChild, String provenance) {
        ready(); mainThread();
        Objects.requireNonNull(recipient); Objects.requireNonNull(finalizedChild);
        if (creationKey == null || creationKey.isBlank() || creationKey.length() > 512)
            throw new IllegalArgumentException("Invalid egg creation key");
        if (!List.of("pasture", "command").contains(provenance)) throw new IllegalArgumentException("Invalid egg provenance");
        UUID existing = ledger.byKey(creationKey);
        if (existing != null) {
            CompoundTag previous = record(existing);
            if (!previous.getUUID("recipient").equals(recipient.getUUID()) || !previous.getString("provenance").equals(provenance))
                throw new IllegalStateException("Egg creation key belongs to a different request");
            return existing;
        }
        Pokemon child = Objects.requireNonNull(finalizedChild.get(), "No finalized offspring");
        if (child.getStoreCoordinates().get() != null) throw new IllegalArgumentException("An existing stored Pokemon cannot become an egg");
        for (CompoundTag old : ledger.eggs()) if (old.getUUID("pokemon").equals(child.getUuid()))
            throw new IllegalStateException("Pokemon identity already belongs to an egg");
        if (child.getOriginalTrainerType() == OriginalTrainerType.NONE) child.setOriginalTrainer(recipient.getUUID());
        child.refreshOriginalTrainer();
        UUID id = UUID.randomUUID();
        child.getPersistentData().putUUID(CHILD_MARKER, id);
        long duration = Math.multiplyExact(Math.max(1, child.getSpecies().getEggCycles()),
                (long) Math.max(1, BreedingConfig.HATCH_CYCLE_TICKS.get()));
        String payload = child.saveToNBT(recipient.registryAccess(), new CompoundTag()).toString();
        String digest = EggLedger.digest(payload);
        EggSummary selected = EggSummary.of(id, child, duration, digest, "READY");
        Pokemon decoded = decodePayload(payload);
        if (!selected.matches(decoded)) throw new IllegalStateException("The saved egg changed species, form or finalized properties during native decoding");
        JsonObject json = decoded.saveToJSON(recipient.registryAccess(), new JsonObject());
        CompoundTag egg = new CompoundTag();
        egg.putUUID("id", id); egg.putUUID("pokemon", decoded.getUuid()); egg.putUUID("recipient", recipient.getUUID());
        egg.putString("key", creationKey); egg.putString("provenance", provenance);
        egg.putString("payload", payload); egg.putString("digest", digest); egg.putString("json", json.toString());
        egg.putString("state", "READY"); egg.putLong("remaining", duration); egg.putLong("duration", duration);
        egg.put("summary", selected.toTag());
        put(egg);
        return id;
    }

    public EggSummary summary(UUID eggId) {
        ready(); CompoundTag egg = record(eggId);
        return EggSummary.fromTag(egg.getCompound("summary"))
                .withProgress(remaining.getOrDefault(eggId, egg.getLong("remaining")), egg.getString("state"));
    }

    public CompoundTag savedPokemon(UUID eggId) {
        ready();
        try { return TagParser.parseTag(record(eggId).getString("payload")); }
        catch (Exception failure) { throw new IllegalStateException("Saved egg payload cannot be decoded", failure); }
    }

    public boolean isCollected(UUID eggId) {
        ready(); CompoundTag egg = ledger.egg(eggId); return egg != null && egg.getBoolean("issued");
    }

    public CompoundTag station(UUID stationId, UUID owner) { ready(); return ledger.station(stationId, owner); }
    public void saveStation(UUID stationId, UUID owner, CompoundTag data) {
        ready(); mainThread();
        try { ledger.putStation(stationId, owner, data); }
        catch (IOException failure) { pause(failure); throw new IllegalStateException(unavailable, failure); }
    }
    public List<StationEntry> stations() {
        ready();
        return ledger.stations().stream().map(tag -> new StationEntry(tag.getUUID("station"), tag.getUUID("owner"), tag.getCompound("data"))).toList();
    }

    public CollectionResult collect(ServerPlayer player, UUID id) {
        ready(); mainThread(); CompoundTag egg = record(id);
        if (!egg.getUUID("recipient").equals(player.getUUID())) return new CollectionResult(false, false, "This egg belongs to another collection request.");
        if (egg.getBoolean("issued")) return new CollectionResult(true, true, "This egg has already been collected.");
        if (!List.of("READY", "CLAIMING").contains(egg.getString("state")))
            return new CollectionResult(false, false, "This egg is waiting for storage recovery.");
        List<Integer> slots = tokenSlots(player, id);
        if (slots.size() > 1) return new CollectionResult(false, false, "Duplicate unconfirmed egg items need recovery.");
        if (egg.getString("state").equals("CLAIMING") && slots.isEmpty()
                && !egg.getString("claim_phase").equals("PREPARED"))
            return new CollectionResult(false, false, "Return the pending egg to your inventory to confirm collection. If it is missing after a restart, preserve the breeding history for recovery.");
        if (!slots.isEmpty() && player.getInventory().getItem(slots.getFirst()).getCount() != 1)
            return new CollectionResult(false, false, "The pending egg item count is invalid; collection is held.");
        int free = player.getInventory().getFreeSlot();
        if (slots.isEmpty() && free < 0) return new CollectionResult(false, false, "Make room in your inventory to collect this egg.");
        if (egg.getString("state").equals("READY")) {
            egg.putString("state", "CLAIMING"); egg.putString("claim_phase", "PREPARED");
            egg.putUUID("collector", player.getUUID()); put(egg);
        }
        if (slots.isEmpty()) {
            // A durable ATTEMPTED record precedes the first physical token. If that
            // token later leaves this inventory, absence here never grants another.
            egg.putString("claim_phase", "ATTEMPTED"); put(egg);
            player.getInventory().setItem(free, item(egg));
        }
        else writeItem(player.getInventory().getItem(slots.getFirst()), egg);
        player.getInventory().setChanged(); player.containerMenu.broadcastChanges();
        try {
            InventoryReceipt.saveAndConfirm(player, id, egg.getString("digest"), 1);
            egg.putBoolean("issued", true); egg.putString("state", "ISSUED"); put(egg);
            for (int slot : tokenSlots(player, id)) writeItem(player.getInventory().getItem(slot), egg);
            player.containerMenu.broadcastChanges();
            return new CollectionResult(true, false, "Egg collected. It will hatch while in your inventory.");
        } catch (IOException failure) {
            BreedingMod.LOGGER.warn("[breeding] Egg {} inventory receipt remains pending: {}", id, failure.getMessage());
            return new CollectionResult(false, false, "The egg is waiting for an inventory save. Collect again to resume safely.");
        }
    }

    public static Optional<UUID> eggId(ItemStack stack) {
        CompoundTag tag = token(stack);
        return tag.hasUUID("id") ? Optional.of(tag.getUUID("id")) : Optional.empty();
    }
    public static Optional<EggSummary> display(ItemStack stack) {
        try {
            CompoundTag data = token(stack);
            if (data.getInt("version") != 1 || !data.contains("summary", Tag.TAG_COMPOUND)) return Optional.empty();
            return Optional.of(EggSummary.fromTag(data.getCompound("summary")));
        } catch (RuntimeException invalid) { return Optional.empty(); }
    }
    static String tokenDigest(ItemStack stack) { return token(stack).getString("digest"); }
    private static CompoundTag token(ItemStack stack) {
        if (stack.isEmpty() || !stack.is(BreedingMod.EGG.get())) return new CompoundTag();
        return stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag().getCompound(ITEM_DATA);
    }

    public void tickPlayer(ServerPlayer player) {
        if (unavailable != null || stopping) return;
        try { tickPlayerReady(player); }
        catch (RuntimeException failure) { if (unavailable == null) pause(failure); }
    }

    private void tickPlayerReady(ServerPlayer player) {
        mainThread();
        Set<UUID> seen = new HashSet<>(); int tick = server.getTickCount();
        for (int slot = 0; slot < player.getInventory().getContainerSize(); slot++) {
            ItemStack stack = player.getInventory().getItem(slot);
            Optional<UUID> tokenId = eggId(stack);
            if (tokenId.isEmpty()) continue;
            UUID id = tokenId.get(); CompoundTag egg = ledger.egg(id);
            if (egg == null || !validToken(stack, egg)) continue;
            if (egg.getString("state").equals("HATCHED")) {
                player.getInventory().setItem(slot, ItemStack.EMPTY); player.getInventory().setChanged(); continue;
            }
            writeItem(stack, egg);
            if (!seen.add(id) || !egg.getBoolean("issued")) continue;
            if (egg.getString("state").equals("ISSUED")) {
                if (!Objects.equals(lastProgressTick.put(id, tick), tick)) {
                    long ticks = Math.max(0, remaining.getOrDefault(id, egg.getLong("remaining")) - 1);
                    remaining.put(id, ticks);
                    if (ticks == 0 || tick % 20 == 0) { egg.putLong("remaining", ticks); put(egg); }
                    if (ticks == 0 && tick >= retryAt.getOrDefault(id, 0)) beginHatch(player, egg);
                }
            } else if (egg.getString("state").equals("HATCHING") && tick >= retryAt.getOrDefault(id, 0)) {
                resumeHatch(player, egg);
            }
        }
    }

    public void reconcile(ServerPlayer player) {
        if (unavailable != null || stopping) return;
        try { reconcileReady(player); }
        catch (RuntimeException failure) { if (unavailable == null) pause(failure); }
    }

    private void reconcileReady(ServerPlayer player) {
        mainThread();
        for (CompoundTag egg : ledger.eggs()) {
            if (egg.getString("state").equals("CLAIMING") && egg.getUUID("recipient").equals(player.getUUID())) collect(player, egg.getUUID("id"));
            if (egg.getString("state").equals("HATCHING") && egg.hasUUID("hatcher") && egg.getUUID("hatcher").equals(player.getUUID())) resumeHatch(player, egg);
        }
    }

    private void beginHatch(ServerPlayer player, CompoundTag egg) {
        UUID id = egg.getUUID("id"); if (inFlight.contains(id)) return;
        retryAt.put(id, server.getTickCount() + 100);
        try {
            Pokemon child = decode(egg); assertBirth(egg, child);
            var properties = decode(egg).createPokemonProperties(PokemonPropertyExtractor.ALL);
            String before = properties.asString(" ");
            HatchEggEvent.Pre event = new HatchEggEvent.Pre(properties, player);
            HatchScope.event(event, () -> CobblemonEvents.HATCH_EGG_PRE.post(event));
            if (event.isCanceled()) return;
            if (!before.equals(event.getEgg().asString(" "))) throw new IllegalStateException("A hatch handler changed this finalized egg's properties");
            List<NativeStoreReceipt.Handle> handles = NativeStoreReceipt.handles(player);
            if (handles.stream().allMatch(handle -> handle.store().getFirstAvailablePosition() == null)) return;
            if (!liveMatches(handles, egg.getUUID("pokemon")).isEmpty()) throw new IllegalStateException("Egg identity already appears before its first hatch attempt");
            egg.putString("state", "HATCHING"); egg.putString("phase", "PREPARED");
            egg.putUUID("hatcher", player.getUUID()); egg.put("stores", NativeStoreReceipt.describe(handles)); put(egg);
            prepareInsert(player, egg, handles);
        } catch (RuntimeException failure) { hold(egg, failure.getMessage()); }
    }

    private void prepareInsert(ServerPlayer player, CompoundTag egg, List<NativeStoreReceipt.Handle> handles) {
        UUID id = egg.getUUID("id"); if (!inFlight.add(id)) return;
        onServer(id, NativeStoreReceipt.saveAndRead(handles, player.registryAccess()), (receipt, failure) -> {
            CompoundTag current = ledger.egg(id);
            if (!pendingFor(current, player)) return;
            if (failure != null) { retry(current, failure); return; }
            if (!receipt.matches(uuidJson(current)).isEmpty() || !liveMatches(handles, current.getUUID("pokemon")).isEmpty()) {
                hold(current, "Egg identity appeared during preparation"); return;
            }
            insert(player, current, handles);
        });
    }

    private void resumeHatch(ServerPlayer player, CompoundTag egg) {
        UUID id = egg.getUUID("id");
        if (!pendingFor(egg, player) || inFlight.contains(id)) return;
        retryAt.put(id, server.getTickCount() + 100);
        try {
            List<NativeStoreReceipt.Handle> handles = NativeStoreReceipt.handles(player);
            NativeStoreReceipt.verifyDescription(handles, egg.getList("stores", Tag.TAG_COMPOUND));
            if (egg.getString("phase").equals("PREPARED")) { prepareInsert(player, egg, handles); return; }
            if (!inFlight.add(id)) return;
            onServer(id, NativeStoreReceipt.read(handles, true), (receipt, failure) -> {
                CompoundTag current = ledger.egg(id);
                if (!pendingFor(current, player)) return;
                if (failure != null) { retry(current, failure); return; }
                List<JsonObject> persisted = receipt.matches(uuidJson(current));
                List<Pokemon> live = liveMatches(handles, current.getUUID("pokemon"));
                if (persisted.size() > 1 || live.size() > 1) { hold(current, "Duplicate Pokemon identity in native stores"); return; }
                if (live.size() == 1) {
                    assertBirth(current, live.getFirst());
                    if (persisted.size() == 1) assertBirth(current, Pokemon.Companion.loadFromJSON(player.registryAccess(), persisted.getFirst()));
                    finishInsertion(player, current, handles, live.getFirst());
                } else if (!persisted.isEmpty()) {
                    hold(current, "Saved offspring is absent from the live store; preserve files and reconnect for recovery");
                } else if (receipt.alternativeContains(uuidJson(current))) {
                    hold(current, "An offspring exists in a native recovery image; preserve files for reconciliation");
                } else {
                    // All recorded primaries are valid and absent; the pending UUID was
                    // guarded from transfers. Retry the exact same saved child once.
                    insert(player, current, handles);
                }
            });
        } catch (RuntimeException failure) { hold(egg, failure.getMessage()); }
    }

    private void insert(ServerPlayer player, CompoundTag egg, List<NativeStoreReceipt.Handle> handles) {
        UUID id = egg.getUUID("id");
        if (!liveMatches(handles, egg.getUUID("pokemon")).isEmpty()) { hold(egg, "Offspring appeared before insertion"); return; }
        if (handles.stream().allMatch(handle -> handle.store().getFirstAvailablePosition() == null)) { retryAt.put(id, server.getTickCount() + 100); return; }
        egg.putString("phase", "ATTEMPTED"); put(egg);
        Pokemon child = decode(egg); assertBirth(egg, child);
        child.getPersistentData().putString(CHILD_DIGEST, egg.getString("digest"));
        final boolean added;
        try { added = Cobblemon.INSTANCE.getStorage().getParty(player).add(child); }
        catch (RuntimeException failure) {
            hold(egg, "Native insertion did not return a receipt: " + failure.getMessage()); return;
        }
        if (!added) { hold(egg, "Native party/PC insertion returned false; preserve the attempt for reconciliation"); return; }
        if (child.getStoreCoordinates().get() == null || handles.stream().noneMatch(handle -> handle.store() == child.getStoreCoordinates().get().getStore())) {
            hold(egg, "Offspring was routed to an unsupported destination"); return;
        }
        finishInsertion(player, egg, handles, child);
    }

    private void finishInsertion(ServerPlayer player, CompoundTag egg, List<NativeStoreReceipt.Handle> handles, Pokemon child) {
        UUID id = egg.getUUID("id"); assertBirth(egg, child);
        if (!egg.getBoolean("post_attempted")) {
            egg.putBoolean("post_attempted", true); put(egg);
            HatchEggEvent.Post event = new HatchEggEvent.Post(player, child);
            HatchScope.event(event, () -> CobblemonEvents.HATCH_EGG_POST.post(event));
            assertBirth(egg, child);
        }
        if (!inFlight.add(id)) return;
        onServer(id, NativeStoreReceipt.saveAndRead(handles, player.registryAccess()), (receipt, failure) -> {
            CompoundTag current = ledger.egg(id);
            if (!pendingFor(current, player)) return;
            if (failure != null) { retry(current, failure); return; }
            List<JsonObject> matches = receipt.matches(uuidJson(current));
            List<Pokemon> live = liveMatches(handles, current.getUUID("pokemon"));
            if (matches.size() != 1 || live.size() != 1) { hold(current, "Offspring receipt is not unique"); return; }
            Pokemon saved = Pokemon.Companion.loadFromJSON(player.registryAccess(), matches.getFirst());
            assertBirth(current, saved); assertBirth(current, live.getFirst());
            if (!saved.getPersistentData().getString(CHILD_DIGEST).equals(current.getString("digest"))) {
                hold(current, "Offspring receipt digest differs"); return;
            }
            current.putString("state", "HATCHED"); current.putLong("remaining", 0); put(current);
            remaining.remove(id); retryAt.remove(id);
            retireTokens(player, id);
            player.sendSystemMessage(Component.literal("Your " + summary(id).name() + " egg hatched!"));
        });
    }

    private <T> void onServer(UUID eggId, CompletableFuture<T> future, BiConsumer<T, Throwable> action) {
        future.whenComplete((result, failure) -> server.execute(() -> {
            inFlight.remove(eggId);
            if (stopping || unavailable != null) return;
            try { action.accept(result, failure); }
            catch (RuntimeException problem) { CompoundTag egg = ledger.egg(eggId); if (egg != null) hold(egg, problem.getMessage()); }
        }));
    }

    private void retireTokens(ServerPlayer player, UUID eggId) {
        for (int slot : tokenSlots(player, eggId)) player.getInventory().setItem(slot, ItemStack.EMPTY);
        player.getInventory().setChanged(); player.containerMenu.broadcastChanges();
        try { InventoryReceipt.saveAndConfirm(player, eggId, record(eggId).getString("digest"), 0); }
        catch (IOException failure) { BreedingMod.LOGGER.warn("[breeding] Terminal egg {} may have an inert stale token: {}", eggId, failure.getMessage()); }
    }

    public static boolean blocksMutation(Pokemon pokemon) {
        // Native set writes a fresh child into its slot before setting coordinates.
        // Fresh insertion and native decoding need no broad mutation bypass. Once
        // coordinates exist, even a nested callback inside add must not release or
        // transfer this pending child to an unrecorded destination.
        if (pokemon == null || pokemon.getStoreCoordinates().get() == null) return false;
        CompoundTag marker = pokemon.getPersistentData();
        if (!marker.hasUUID(CHILD_MARKER)) return false;
        UUID eggId = marker.getUUID(CHILD_MARKER);
        for (EggService service : SERVICES.values()) {
            if (service.ledger == null || service.unavailable != null) return true;
            CompoundTag egg = service.ledger.egg(eggId);
            if (egg != null && egg.getUUID("pokemon").equals(pokemon.getUuid()))
                return List.of("HATCHING", "HELD").contains(egg.getString("state"));
        }
        return false;
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    public static boolean blocksPosition(PokemonStore<?> store, StorePosition position) {
        if (store == null || position == null) return false;
        return blocksMutation(((PokemonStore) store).get(position));
    }

    private static List<Pokemon> liveMatches(List<NativeStoreReceipt.Handle> handles, UUID child) {
        List<Pokemon> result = new ArrayList<>();
        for (NativeStoreReceipt.Handle handle : handles) {
            for (Pokemon pokemon : handle.store()) if (pokemon.getUuid().equals(child)) result.add(pokemon);
            if (handle.store() instanceof PCStore pc)
                for (Pokemon pokemon : pc.getBackupStore()) if (pokemon.getUuid().equals(child)) result.add(pokemon);
        }
        return result;
    }

    private static boolean pendingFor(CompoundTag egg, ServerPlayer player) {
        return egg != null && egg.getString("state").equals("HATCHING") && egg.hasUUID("hatcher")
                && egg.getUUID("hatcher").equals(player.getUUID())
                && player.server.getPlayerList().getPlayer(player.getUUID()) == player;
    }
    private JsonElement uuidJson(CompoundTag egg) { return JsonParser.parseString(egg.getString("json")).getAsJsonObject().get("UUID"); }

    private void assertBirth(CompoundTag egg, Pokemon pokemon) {
        EggSummary expected = EggSummary.fromTag(egg.getCompound("summary"));
        if (!expected.matches(pokemon)) throw new IllegalStateException("The offspring differs from the saved egg tooltip");
        if (!pokemon.getPersistentData().hasUUID(CHILD_MARKER) || !pokemon.getPersistentData().getUUID(CHILD_MARKER).equals(egg.getUUID("id")))
            throw new IllegalStateException("The offspring receipt identity differs");
        JsonObject original = JsonParser.parseString(egg.getString("json")).getAsJsonObject();
        // Compare the native serialized representation, not a Float-backed tree to a
        // decimal-backed tree produced by JSON parsing after a restart.
        JsonObject actual = JsonParser.parseString(pokemon.saveToJSON(server.registryAccess(), new JsonObject()).toString()).getAsJsonObject();
        for (String key : List.of("UUID", "Species", "FormId", "Features", "Level", "Gender", "IVs", "EVs", "MoveSet", "BenchedMoves", "ScaleModifier", "Shiny", "Ability", "Nature", "MintedNature"))
            if (!Objects.equals(original.get(key), actual.get(key))) throw new IllegalStateException("The offspring changed saved " + key);
    }

    private Pokemon decode(CompoundTag egg) {
        if (!EggLedger.digest(egg.getString("payload")).equals(egg.getString("digest"))) throw new IllegalStateException("Saved egg payload checksum differs");
        Pokemon pokemon = decodePayload(egg.getString("payload"));
        if (!pokemon.getUuid().equals(egg.getUUID("pokemon"))) throw new IllegalStateException("Saved egg Pokemon identity differs");
        return pokemon;
    }
    private Pokemon decodePayload(String payload) {
        try { return Pokemon.Companion.loadFromNBT(server.registryAccess(), TagParser.parseTag(payload)); }
        catch (Exception failure) { throw new IllegalStateException("Saved egg Pokemon cannot be decoded", failure); }
    }

    private ItemStack item(CompoundTag egg) { ItemStack stack = new ItemStack(BreedingMod.EGG.get()); writeItem(stack, egg); return stack; }
    private void writeItem(ItemStack stack, CompoundTag egg) {
        CompoundTag all = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        CompoundTag token = new CompoundTag(); token.putInt("version", 1); token.putUUID("id", egg.getUUID("id"));
        token.putUUID("pokemon", egg.getUUID("pokemon")); token.putString("digest", egg.getString("digest"));
        token.put("summary", EggSummary.fromTag(egg.getCompound("summary")).withProgress(
                remaining.getOrDefault(egg.getUUID("id"), egg.getLong("remaining")), egg.getString("state")).toTag());
        if (!token.equals(all.getCompound(ITEM_DATA))) {
            all.put(ITEM_DATA, token); stack.set(DataComponents.CUSTOM_DATA, CustomData.of(all));
        }
    }
    private static boolean validToken(ItemStack stack, CompoundTag egg) {
        CompoundTag token = token(stack);
        return token.getInt("version") == 1 && token.hasUUID("pokemon")
                && token.getUUID("pokemon").equals(egg.getUUID("pokemon")) && token.getString("digest").equals(egg.getString("digest"));
    }
    private static List<Integer> tokenSlots(ServerPlayer player, UUID egg) {
        List<Integer> result = new ArrayList<>();
        for (int slot = 0; slot < player.getInventory().getContainerSize(); slot++)
            if (eggId(player.getInventory().getItem(slot)).filter(egg::equals).isPresent()) result.add(slot);
        return result;
    }

    private CompoundTag record(UUID id) { CompoundTag egg = ledger.egg(id); if (egg == null) throw new IllegalArgumentException("Unknown egg identity"); return egg; }
    private void put(CompoundTag egg) {
        ready();
        try { ledger.putEgg(egg); }
        catch (IOException failure) { pause(failure); throw new IllegalStateException(unavailable, failure); }
    }
    private void pause(Exception failure) { unavailable = "Breeding is paused: " + failure.getMessage(); BreedingMod.LOGGER.error("[breeding] {}", unavailable, failure); }
    private void ready() { if (unavailable != null || ledger == null || stopping) throw new IllegalStateException(unavailable == null ? "Breeding is stopping" : unavailable); }
    private void mainThread() { if (!server.isSameThread()) throw new IllegalStateException("Breeding mutations require the server thread"); }
    private void hold(CompoundTag egg, String message) {
        if (egg == null || unavailable != null) return;
        egg.putString("state", "HELD"); egg.putString("error", Objects.toString(message, "Storage validation failed")); put(egg);
        BreedingMod.LOGGER.error("[breeding] Egg {} held: {}", egg.getUUID("id"), egg.getString("error"));
    }
    private void retry(CompoundTag egg, Throwable failure) {
        UUID id = egg.getUUID("id"); retryAt.put(id, server.getTickCount() + 100);
        BreedingMod.LOGGER.warn("[breeding] Egg {} remains pending: {}", id, failure.toString());
    }
    private void checkpointProgress() {
        for (Map.Entry<UUID, Long> entry : remaining.entrySet()) {
            CompoundTag egg = ledger.egg(entry.getKey());
            if (egg != null && egg.getString("state").equals("ISSUED")) { egg.putLong("remaining", entry.getValue()); put(egg); }
        }
    }
}
