package dev.unyielding.breeding.pasture;

import com.cobblemon.mod.common.api.events.CobblemonEvents;
import com.cobblemon.mod.common.api.events.pokemon.CollectEggEvent;
import com.cobblemon.mod.common.api.pasture.PastureLinkManager;
import com.cobblemon.mod.common.block.entity.PokemonPastureBlockEntity;
import com.cobblemon.mod.common.pokemon.OriginalTrainerType;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.uwustudio.ivrebalance.IvTools;
import dev.unyielding.breeding.BreedingConfig;
import dev.unyielding.breeding.BreedingMod;
import dev.unyielding.breeding.egg.EggService;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.UUID;

/** Server-authoritative cycles for existing Cobblemon pastures; native selection stays unchanged. */
public final class PastureBreeding {
    private static final String STATION_KEY = "unyieldingbreeding:station";
    private static final int VERSION = 1, TICK_STEP = 20;
    private static final Map<MinecraftServer, RuntimeState> SERVERS = new IdentityHashMap<>();
    private static final class RuntimeState {
        final Map<Key, Location> stations = new HashMap<>();
        final Map<Key, String> pausedReasons = new HashMap<>();
        final Map<UUID, Long> lastAction = new HashMap<>();
        final Map<UUID, Long> lastQuery = new HashMap<>();
        String restoreFailure;
        long ticks;
    }
    private record Key(UUID station, UUID owner) {}
    private record Location(ResourceLocation dimension, BlockPos pos) {}
    private record OpenStation(UUID link, UUID station, ServerLevel level,
                               PokemonPastureBlockEntity pasture, CompoundTag state) {}

    private PastureBreeding() {}

    public record Action(String linkId, String action) implements CustomPacketPayload {
        public static final Type<Action> TYPE = new Type<>(id("pasture_action"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Action> CODEC = StreamCodec.composite(
                ByteBufCodecs.stringUtf8(36), Action::linkId,
                ByteBufCodecs.stringUtf8(12), Action::action, Action::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
    public record State(CompoundTag data) implements CustomPacketPayload {
        public static final Type<State> TYPE = new Type<>(id("pasture_state"));
        public static final StreamCodec<RegistryFriendlyByteBuf, State> CODEC = StreamCodec.composite(
                ByteBufCodecs.COMPOUND_TAG, State::data, State::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public static void register(RegisterPayloadHandlersEvent event) {
        var registrar = event.registrar("1");
        registrar.playToServer(Action.TYPE, Action.CODEC, (payload, context) ->
                context.enqueueWork(() -> handle((ServerPlayer) context.player(), payload)));
        registrar.playToClient(State.TYPE, State.CODEC, (payload, context) ->
                context.enqueueWork(() -> dev.unyielding.breeding.client.PastureBreedingClient.receive(payload)));
    }

    public static void start(MinecraftServer server) {
        RuntimeState runtime = new RuntimeState();
        SERVERS.put(server, runtime);
        try {
            Map<Key, Location> restored = new HashMap<>();
            for (var entry : requireService(server).stations()) {
                CompoundTag state = entry.data();
                if (state.getInt("version") == VERSION && state.contains("dimension") && state.contains("basePos"))
                    restored.put(new Key(entry.stationId(), entry.owner()),
                            new Location(ResourceLocation.parse(state.getString("dimension")), BlockPos.of(state.getLong("basePos"))));
            }
            runtime.stations.putAll(restored);
        } catch (RuntimeException failure) {
            // Keep this module unavailable instead of treating failed restoration as new empty history.
            runtime.restoreFailure = "Saved breeding cycles could not be loaded. Existing history has been retained.";
            BreedingMod.LOGGER.error("Could not restore pasture breeding cycles; stored records retained", failure);
        }
    }

    public static void stop(MinecraftServer server) { SERVERS.remove(server); }

    public static void tick(MinecraftServer server) {
        RuntimeState runtime = SERVERS.get(server);
        if (runtime == null || ++runtime.ticks % TICK_STEP != 0) return;
        EggService eggs;
        try { eggs = requireService(server); }
        catch (IllegalStateException unavailable) { return; }
        for (var entry : new ArrayList<>(runtime.stations.entrySet())) {
            Key key = entry.getKey();
            try {
                CompoundTag state = eggs.station(key.station(), key.owner());
                if (!state.getBoolean("active") || ready(state)) continue;
                ServerLevel level = server.getLevel(ResourceKey.create(Registries.DIMENSION, entry.getValue().dimension()));
                BlockPos pos = entry.getValue().pos();
                if (level == null || !level.hasChunkAt(pos)) {
                    runtime.pausedReasons.put(key, "Breeding pauses while this pasture is unloaded.");
                    continue;
                }
                if (!(level.getBlockEntity(pos) instanceof PokemonPastureBlockEntity pasture)
                        || !stationMatches(pasture, key.station())) {
                    runtime.pausedReasons.put(key, "The original pasture is unavailable; this cycle has been preserved.");
                    continue;
                }
                ServerPlayer owner = server.getPlayerList().getPlayer(key.owner());
                if (owner == null) {
                    runtime.pausedReasons.put(key, "Breeding pauses while its owner is offline.");
                    continue;
                }
                PastureAccess.progress(owner, level, pasture);
                PasturePair pair = PasturePair.resolve(owner, pasture);
                requireSameParents(state, pair);
                int duration = state.getInt("durationTicks");
                if (duration < 20) throw new IllegalArgumentException("This cycle has invalid timing data.");
                int elapsed = Math.min(duration, state.getInt("elapsedTicks") + TICK_STEP);
                state.putInt("elapsedTicks", elapsed);
                if (elapsed >= duration) state.putBoolean("active", false);
                eggs.saveStation(key.station(), key.owner(), state);
                runtime.pausedReasons.remove(key);
            } catch (RuntimeException failure) {
                runtime.pausedReasons.put(key, cleanMessage(failure));
                if (!"ready".equals(eggs.status())) return;
            }
        }
    }

    private static void handle(ServerPlayer player, Action action) {
        String response = "";
        UUID link;
        try { link = UUID.fromString(action.linkId()); }
        catch (IllegalArgumentException malformed) { return; }
        if (!java.util.Set.of("query", "start", "pause", "collect").contains(action.action())) return;
        RuntimeState runtime = SERVERS.get(player.getServer());
        if (runtime == null) { sendError(player, link, "Pasture breeding is still loading."); return; }
        // One mutation per server tick; queries are sent by the normal screen at one-second intervals.
        if (!action.action().equals("query")) {
            if (runtime.lastAction.getOrDefault(player.getUUID(), Long.MIN_VALUE) == runtime.ticks) return;
            runtime.lastAction.put(player.getUUID(), runtime.ticks);
        } else {
            Long previous = runtime.lastQuery.get(player.getUUID());
            if (previous != null && runtime.ticks - previous < 5) return;
            runtime.lastQuery.put(player.getUUID(), runtime.ticks);
        }
        try {
            var eggs = requireService(player.getServer());
            OpenStation open = open(player, link, true);
            CompoundTag state = open.state();
            Key key = new Key(open.station(), player.getUUID());
            boolean recoveredCollection = state.hasUUID("readyEgg") && eggs.isCollected(state.getUUID("readyEgg"));
            if (recoveredCollection) {
                advanceCycle(state);
                eggs.saveStation(open.station(), player.getUUID(), state);
            }
            switch (action.action()) {
                case "start" -> {
                    if (ready(state)) throw new IllegalArgumentException("Collect the ready egg before starting another cycle.");
                    PasturePair pair = PasturePair.resolve(player, open.pasture());
                    boolean resume = state.hasUUID("firstParent") && state.hasUUID("secondParent")
                            && pair.matches(state.getUUID("firstParent"), state.getUUID("secondParent"));
                    if (!resume) {
                        state.putUUID("firstParent", pair.first().getUuid());
                        state.putUUID("secondParent", pair.second().getUuid());
                        state.putInt("elapsedTicks", 0);
                        state.putInt("durationTicks", BreedingConfig.PAIR_TICKS.get());
                    }
                    state.putBoolean("active", true);
                    state.putString("offspring", pair.label());
                    eggs.saveStation(open.station(), player.getUUID(), state);
                    runtime.pausedReasons.remove(key);
                    response = resume ? "Breeding resumed." : "Breeding started. Keep this pair in the pasture.";
                }
                case "pause" -> {
                    state.putBoolean("active", false);
                    eggs.saveStation(open.station(), player.getUUID(), state);
                    runtime.pausedReasons.remove(key);
                    response = "Breeding paused; this cycle's progress is saved.";
                }
                case "collect" -> {
                    if (recoveredCollection) {
                        response = "This egg was already collected. Its saved cycle is complete.";
                        break;
                    }
                    if (!ready(state)) throw new IllegalArgumentException("This pair has not produced an egg yet.");
                    PasturePair pair = PasturePair.resolve(player, open.pasture());
                    requireSameParents(state, pair);
                    String creationKey = "pasture:" + open.station() + ":" + player.getUUID() + ":" + state.getLong("cycle");
                    UUID eggId = eggs.createOnce(player, creationKey, () -> finalizeChild(player, pair), "pasture");
                    state.putUUID("readyEgg", eggId);
                    eggs.saveStation(open.station(), player.getUUID(), state);
                    var result = eggs.collect(player, eggId);
                    if (!result.success()) throw new IllegalArgumentException(result.message());
                    advanceCycle(state);
                    eggs.saveStation(open.station(), player.getUUID(), state);
                    runtime.pausedReasons.remove(key);
                    response = result.message();
                }
                default -> { }
            }
            CompoundTag status = status(player, open.station(), open.pasture(), state);
            status.putString("linkId", link.toString());
            if (!response.isBlank()) status.putString("message", response);
            PacketDistributor.sendToPlayer(player, new State(status));
        } catch (RuntimeException failure) {
            CompoundTag failureState = failureState(player.getServer(), failure);
            failureState.putString("linkId", link.toString());
            PacketDistributor.sendToPlayer(player, new State(failureState));
        }
    }

    private static Pokemon finalizeChild(ServerPlayer player, PasturePair pair) {
        var properties = pair.properties();
        CollectEggEvent event = new CollectEggEvent(properties, pair.father(), pair.mother(), player);
        CobblemonEvents.COLLECT_EGG.post(event);
        if (event.isCanceled()) throw new IllegalArgumentException("Egg collection was canceled; the ready cycle is preserved.");
        // No parent stats, Destiny Knot, Power item, or min-perfect-IV setting can select an egg IV.
        properties.setIvs(null);
        properties.setMinPerfectIVs(0);
        Pokemon child = properties.create(player);
        IvTools.randomizeAll(child);
        if (child.getOriginalTrainerType() == OriginalTrainerType.NONE) child.setOriginalTrainer(player.getUUID());
        child.refreshOriginalTrainer();
        pair.verifyChild(properties, child, player.registryAccess());
        return child;
    }

    private static OpenStation open(ServerPlayer player, UUID requested, boolean assignIdentity) {
        // Check durable storage before assigning even an additive identity to an existing pasture.
        EggService eggs = requireService(player.getServer());
        var link = PastureLinkManager.getLinkByPlayer(player);
        if (link == null || !requested.equals(link.getLinkId()))
            throw new IllegalArgumentException("Reopen this pasture to use breeding.");
        ServerLevel level = player.serverLevel();
        if (!level.hasChunkAt(link.getPos()) || !(level.getBlockEntity(link.getPos()) instanceof PokemonPastureBlockEntity pasture))
            throw new IllegalArgumentException("This pasture is no longer available.");
        PastureAccess.action(player, level, pasture);
        CompoundTag persistent = pasture.getPersistentData();
        UUID station;
        if (persistent.hasUUID(STATION_KEY)) station = persistent.getUUID(STATION_KEY);
        else if (assignIdentity) {
            station = UUID.randomUUID();
            persistent.putUUID(STATION_KEY, station);
            pasture.setChanged();
        } else return new OpenStation(requested, null, level, pasture, new CompoundTag());
        CompoundTag state = eggs.station(station, player.getUUID());
        if (!state.isEmpty() && state.getInt("version") != VERSION)
            throw new IllegalArgumentException("This pasture has an unsupported saved breeding cycle.");
        state.putInt("version", VERSION);
        state.putString("dimension", level.dimension().location().toString());
        state.putLong("basePos", pasture.getBlockPos().asLong());
        RuntimeState runtime = SERVERS.get(player.getServer());
        if (runtime != null) runtime.stations.put(new Key(station, player.getUUID()),
                new Location(level.dimension().location(), pasture.getBlockPos()));
        return new OpenStation(requested, station, level, pasture, state);
    }

    /** Read-only fixture/diagnostic view; it does not select parents, advance progress, or create an egg. */
    public static CompoundTag inspect(ServerPlayer player) {
        try {
            requireService(player.getServer());
            var link = PastureLinkManager.getLinkByPlayer(player);
            if (link == null) return error("Open the native pasture screen first.");
            OpenStation open = open(player, link.getLinkId(), false);
            CompoundTag result = status(player, open.station(), open.pasture(), open.state());
            result.putString("linkId", link.getLinkId().toString());
            return result;
        } catch (RuntimeException failure) { return failureState(player.getServer(), failure); }
    }

    private static CompoundTag status(ServerPlayer player, UUID station, PokemonPastureBlockEntity pasture, CompoundTag state) {
        CompoundTag out = new CompoundTag();
        boolean eligible = true;
        String why = "";
        PasturePair pair = null;
        try { pair = PasturePair.resolve(player, pasture); }
        catch (IllegalArgumentException rejected) { eligible = false; why = rejected.getMessage(); }
        boolean same = pair != null && state.hasUUID("firstParent") && state.hasUUID("secondParent")
                && pair.matches(state.getUUID("firstParent"), state.getUUID("secondParent"));
        boolean ready = ready(state), active = state.getBoolean("active");
        String stage = ready ? "ready" : active ? "breeding" : state.getInt("elapsedTicks") > 0 ? "paused" : "idle";
        String message = ready ? "Egg ready. Collect it into your inventory."
                : active ? "Breeding " + state.getString("offspring") + ": " + state.getInt("elapsedTicks") / 20
                        + " / " + state.getInt("durationTicks") / 20 + " seconds."
                : state.getInt("elapsedTicks") > 0 ? "Cycle paused. Breed pair resumes the same parents."
                : eligible ? "Eligible pair: " + pair.label() + ". Select Breed pair to begin." : why;
        RuntimeState runtime = SERVERS.get(player.getServer());
        if (station != null && runtime != null && runtime.pausedReasons.containsKey(new Key(station, player.getUUID())) && active) {
            stage = "blocked";
            message = runtime.pausedReasons.get(new Key(station, player.getUUID()));
        } else if ((active || ready) && !same) {
            stage = "blocked";
            message = eligible ? "Restore the original parents to continue this cycle." : why;
        }
        out.putString("stage", stage);
        out.putString("message", message);
        out.putBoolean("eligible", eligible);
        out.putBoolean("active", active);
        out.putBoolean("ready", ready && same);
        out.putInt("elapsedTicks", state.getInt("elapsedTicks"));
        out.putInt("durationTicks", state.getInt("durationTicks"));
        if (station != null) out.putUUID("stationId", station);
        for (String key : java.util.List.of("firstParent", "secondParent", "readyEgg", "lastEgg"))
            if (state.hasUUID(key)) out.putUUID(key.equals("readyEgg") ? "eggId" : key, state.getUUID(key));
        return out;
    }

    private static boolean ready(CompoundTag state) {
        return state.getInt("durationTicks") >= 20 && state.getInt("elapsedTicks") >= state.getInt("durationTicks");
    }
    private static void requireSameParents(CompoundTag state, PasturePair pair) {
        if (!state.hasUUID("firstParent") || !state.hasUUID("secondParent")
                || !pair.matches(state.getUUID("firstParent"), state.getUUID("secondParent")))
            throw new IllegalArgumentException("Restore the original two parents to continue this saved cycle.");
    }
    private static void advanceCycle(CompoundTag state) {
        if (state.hasUUID("readyEgg")) state.putUUID("lastEgg", state.getUUID("readyEgg"));
        state.putLong("cycle", Math.addExact(state.getLong("cycle"), 1L));
        state.putBoolean("active", false);
        state.putInt("elapsedTicks", 0);
        state.putInt("durationTicks", 0);
        state.remove("readyEgg");
        state.remove("firstParent");
        state.remove("secondParent");
    }
    private static boolean stationMatches(PokemonPastureBlockEntity pasture, UUID id) {
        return pasture.getPersistentData().hasUUID(STATION_KEY) && id.equals(pasture.getPersistentData().getUUID(STATION_KEY));
    }
    private static EggService requireService(MinecraftServer server) {
        RuntimeState runtime = SERVERS.get(server);
        if (runtime != null && runtime.restoreFailure != null) throw new IllegalStateException(runtime.restoreFailure);
        EggService eggs = EggService.get(server);
        if (!"ready".equals(eggs.status())) throw new IllegalStateException(eggs.status());
        return eggs;
    }
    private static CompoundTag failureState(MinecraftServer server, RuntimeException failure) {
        boolean unavailable;
        try { requireService(server); unavailable = false; }
        catch (IllegalStateException storageFailure) { unavailable = true; }
        CompoundTag out = error(unavailable
                ? "Breeding is unavailable. Saved eggs and cycles have been retained; normal pasture selection still works."
                : cleanMessage(failure));
        if (unavailable) out.putString("stage", "unavailable");
        return out;
    }
    private static ResourceLocation id(String path) { return ResourceLocation.fromNamespaceAndPath(BreedingMod.ID, path); }
    private static CompoundTag error(String message) {
        CompoundTag out = new CompoundTag();
        out.putString("stage", "error");
        out.putString("message", message);
        return out;
    }
    private static void sendError(ServerPlayer player, UUID link, String message) {
        CompoundTag out = error(message);
        out.putString("linkId", link.toString());
        PacketDistributor.sendToPlayer(player, new State(out));
    }
    private static String cleanMessage(Throwable failure) {
        String message = failure.getMessage();
        if (message == null || message.isBlank()) return "Breeding is unavailable; this cycle's saved data has been retained.";
        return message.substring(0, Math.min(280, message.length()));
    }
}
