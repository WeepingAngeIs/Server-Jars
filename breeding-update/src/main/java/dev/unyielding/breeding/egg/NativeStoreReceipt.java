package dev.unyielding.breeding.egg;

import com.cobblemon.mod.common.Cobblemon;
import com.cobblemon.mod.common.api.storage.PokemonStore;
import com.cobblemon.mod.common.api.storage.PokemonStoreManager;
import com.cobblemon.mod.common.api.storage.adapter.flatfile.JSONStoreAdapter;
import com.cobblemon.mod.common.api.storage.factory.FileBackedPokemonStoreFactory;
import com.cobblemon.mod.common.api.storage.factory.PokemonStoreFactory;
import com.cobblemon.mod.common.api.storage.party.PlayerPartyStore;
import com.cobblemon.mod.common.api.storage.pc.PCStore;
import com.google.gson.JsonElement;
import com.google.gson.JsonArray;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import com.mojang.serialization.JsonOps;
import dev.unyielding.breeding.mixin.FileStoreFactoryAccess;
import dev.unyielding.breeding.mixin.StoreCacheAccess;
import dev.unyielding.breeding.mixin.StoreManagerAccess;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.UUIDUtil;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.level.ServerPlayer;

import java.io.IOException;
import java.io.Reader;
import java.io.StringReader;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/** All writes use the existing factory. Only immutable file images leave its save executor. */
final class NativeStoreReceipt {
    record Handle(PokemonStore<?> store, FileBackedPokemonStoreFactory<?> factory,
                  JSONStoreAdapter adapter, Path primary) {
        String key() { return store.getClass().getName() + "/" + store.getUuid(); }
    }
    record Image(String key, JsonObject primary, List<JsonObject> alternatives) {}
    record Receipt(List<Image> images) {
        List<JsonObject> matches(JsonElement uuid) {
            List<JsonObject> found = new ArrayList<>();
            UUID identity = uuid(uuid);
            for (Image image : images) findPokemon(image.primary(), identity, found);
            return found;
        }
        boolean alternativeContains(JsonElement uuid) {
            List<JsonObject> found = new ArrayList<>();
            UUID identity = uuid(uuid);
            for (Image image : images) for (JsonObject alternative : image.alternatives()) findPokemon(alternative, identity, found);
            return !found.isEmpty();
        }
    }

    private NativeStoreReceipt() {}

    static List<Handle> handles(ServerPlayer player) {
        PokemonStoreManager manager = Cobblemon.INSTANCE.getStorage();
        List<PokemonStore<?>> stores = List.of(manager.getParty(player), manager.getPC(player));
        List<Handle> result = new ArrayList<>();
        for (PokemonStore<?> store : stores) {
            if (store.getClass() != PlayerPartyStore.class && store.getClass() != PCStore.class)
                throw new IllegalStateException("This Pokemon storage backend has no breeding receipt support");
            Handle found = null;
            for (PokemonStoreFactory factory : ((StoreManagerAccess) manager).unyielding$getFactories()) {
                if (!(factory instanceof FileBackedPokemonStoreFactory<?> fileFactory)) continue;
                FileStoreFactoryAccess access = (FileStoreFactoryAccess) fileFactory;
                Object cache = access.unyielding$getStoreCaches().get(store.getClass());
                if (!(cache instanceof StoreCacheAccess mapped) || mapped.unyielding$getCacheMap().get(store.getUuid()) != store)
                    continue;
                if (!(access.unyielding$getAdapter() instanceof JSONStoreAdapter json))
                    throw new IllegalStateException("This Pokemon storage format has no breeding receipt support");
                if (found != null) throw new IllegalStateException("Ambiguous Pokemon storage backend");
                @SuppressWarnings({"rawtypes", "unchecked"})
                Path primary = json.getFile((Class) store.getClass(), store.getUuid()).toPath();
                found = new Handle(store, fileFactory, json, primary);
            }
            if (found == null) throw new IllegalStateException("Pokemon storage cannot acknowledge egg delivery");
            result.add(found);
        }
        return List.copyOf(result);
    }

    static ListTag describe(List<Handle> handles) {
        ListTag result = new ListTag();
        for (Handle handle : handles) {
            CompoundTag tag = new CompoundTag(); tag.putString("class", handle.store().getClass().getName());
            tag.putUUID("uuid", handle.store().getUuid()); tag.putString("adapter", handle.adapter().getClass().getName());
            result.add(tag);
        }
        return result;
    }

    static void verifyDescription(List<Handle> handles, ListTag expected) {
        if (!describe(handles).equals(expected)) throw new IllegalStateException("Egg delivery stores changed; this egg is held");
    }

    static CompletableFuture<Receipt> saveAndRead(List<Handle> handles, RegistryAccess registries) {
        Map<String, JsonObject> expected = new LinkedHashMap<>();
        // This entire preparation runs on the server thread. The native writer snapshots
        // the same stores before the next tick is allowed to change them.
        for (Handle handle : handles) {
            // Native JSON contains Float values; compare their serialized numeric
            // representation, rather than Float.doubleValue() against parsed decimals.
            try (JsonReader reader = new JsonReader(new StringReader(handle.adapter().serialize(handle.store(), registries).toString()))) {
                reader.setLenient(false);
                expected.put(handle.key(), readValue(reader, 0, new int[] { 0 }).getAsJsonObject());
            } catch (IOException failure) { throw new IllegalStateException("Pokemon snapshot cannot be validated", failure); }
            handle.factory().save(handle.store(), registries);
        }
        return read(handles, false).thenApply(receipt -> {
            for (Image image : receipt.images()) {
                if (!image.primary().equals(expected.get(image.key())))
                    throw new IllegalStateException("Pokemon save readback differs; delivery remains pending");
            }
            return receipt;
        });
    }

    static CompletableFuture<Receipt> read(List<Handle> handles, boolean includeAlternatives) {
        Map<FileBackedPokemonStoreFactory<?>, List<Handle>> groups = new IdentityHashMap<>();
        for (Handle handle : handles) groups.computeIfAbsent(handle.factory(), ignored -> new ArrayList<>()).add(handle);
        List<CompletableFuture<List<Image>>> parts = new ArrayList<>();
        for (Map.Entry<FileBackedPokemonStoreFactory<?>, List<Handle>> group : groups.entrySet()) {
            CompletableFuture<List<Image>> part = new CompletableFuture<>(); parts.add(part);
            try {
                ((FileStoreFactoryAccess) group.getKey()).unyielding$getSaveExecutor().execute(() -> {
                    try {
                        List<Image> images = new ArrayList<>();
                        for (Handle handle : group.getValue()) {
                            JsonObject primary = readStrict(handle.primary());
                            validateStore(primary, handle.store().getClass());
                            List<JsonObject> alternatives = new ArrayList<>();
                            if (includeAlternatives) {
                                // Exact 1.8.4 OneToOneFileStoreAdapter suffixes.
                                for (String suffix : List.of(".old", ".temp")) {
                                    Path alternate = Path.of(handle.primary().toString() + suffix);
                                    if (Files.exists(alternate, LinkOption.NOFOLLOW_LINKS)) {
                                        JsonObject decoded = readStrict(alternate);
                                        validateStore(decoded, handle.store().getClass());
                                        alternatives.add(decoded);
                                    }
                                }
                            }
                            images.add(new Image(handle.key(), primary, List.copyOf(alternatives)));
                        }
                        part.complete(List.copyOf(images));
                    } catch (Throwable failure) { part.completeExceptionally(failure); }
                });
            } catch (RuntimeException failure) { part.completeExceptionally(failure); }
        }
        return CompletableFuture.allOf(parts.toArray(CompletableFuture[]::new)).thenApply(ignored -> {
            List<Image> images = new ArrayList<>();
            for (CompletableFuture<List<Image>> part : parts) images.addAll(part.join());
            return new Receipt(List.copyOf(images));
        });
    }

    static JsonObject readStrict(Path path) throws IOException {
        if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) throw new IOException("Pokemon primary file is missing");
        long length = Files.size(path);
        if (length < 2 || length > 64L * 1024 * 1024) throw new IOException("Pokemon file length is invalid");
        try (Reader input = Files.newBufferedReader(path, StandardCharsets.UTF_8); JsonReader reader = new JsonReader(input)) {
            reader.setLenient(false);
            // Gson's usual tree parser silently replaces duplicate object members.
            // Such a file cannot establish that a pending UUID is absent.
            JsonElement element = readValue(reader, 0, new int[] { 0 });
            if (!element.isJsonObject() || reader.peek() != JsonToken.END_DOCUMENT)
                throw new IOException("Pokemon primary JSON is incomplete");
            return element.getAsJsonObject();
        } catch (RuntimeException failure) { throw new IOException("Pokemon primary cannot be decoded", failure); }
    }

    private static JsonElement readValue(JsonReader reader, int depth, int[] nodes) throws IOException {
        if (depth > 128 || ++nodes[0] > 2_000_000) throw new IOException("Pokemon JSON exceeds structural limits");
        return switch (reader.peek()) {
            case BEGIN_OBJECT -> {
                JsonObject object = new JsonObject(); reader.beginObject();
                while (reader.hasNext()) {
                    String name = reader.nextName();
                    if (object.has(name)) throw new IOException("Duplicate Pokemon JSON member");
                    object.add(name, readValue(reader, depth + 1, nodes));
                }
                reader.endObject(); yield object;
            }
            case BEGIN_ARRAY -> {
                JsonArray array = new JsonArray(); reader.beginArray();
                while (reader.hasNext()) array.add(readValue(reader, depth + 1, nodes));
                reader.endArray(); yield array;
            }
            case STRING -> new JsonPrimitive(reader.nextString());
            case NUMBER -> new JsonPrimitive(new BigDecimal(reader.nextString()));
            case BOOLEAN -> new JsonPrimitive(reader.nextBoolean());
            case NULL -> { reader.nextNull(); yield JsonNull.INSTANCE; }
            default -> throw new IOException("Incomplete Pokemon JSON value");
        };
    }

    private static void validateStore(JsonObject object, Class<?> type) throws IOException {
        if (type == PlayerPartyStore.class) {
            if (integer(object.get("SlotCount")) != 6)
                throw new IOException("Unsupported or incomplete party image");
            validateSlots(object, 6);
        } else if (type == PCStore.class) {
            if (!object.has("BoxCountLocked") || !object.get("BoxCountLocked").isJsonPrimitive()
                    || !object.get("BoxCountLocked").getAsJsonPrimitive().isBoolean())
                throw new IOException("Incomplete PC image");
            int boxes = integer(object.get("BoxCount"));
            if (boxes < 0 || boxes > 4096) throw new IOException("Invalid PC box count");
            for (int box = 0; box < boxes; box++) {
                JsonElement saved = object.get("Box" + box);
                if (saved == null || !saved.isJsonObject()) throw new IOException("Missing PC box in persisted image");
                validateSlots(saved.getAsJsonObject(), 30);
            }
            for (String key : object.keySet()) if (key.startsWith("Box") && !key.equals("BoxCount") && !key.equals("BoxCountLocked"))
                index(key, "Box", boxes);
            JsonElement backup = object.get("BackupStore");
            if (backup == null || !backup.isJsonObject()) throw new IOException("Missing PC backup store");
            validateSlots(backup.getAsJsonObject(), Integer.MAX_VALUE);
        } else throw new IOException("Unsupported Pokemon store image");
    }

    private static void validateSlots(JsonObject object, int count) throws IOException {
        for (Map.Entry<String, JsonElement> entry : object.entrySet()) {
            if (!entry.getKey().startsWith("Slot") || entry.getKey().equals("SlotCount")) continue;
            index(entry.getKey(), "Slot", count);
            JsonElement value = entry.getValue();
            if (!value.isJsonObject()) throw new IOException("Malformed occupied Pokemon slot");
            JsonObject pokemon = value.getAsJsonObject();
            JsonElement species = pokemon.get("Species");
            if (species == null || !species.isJsonPrimitive() || !species.getAsJsonPrimitive().isString()
                    || species.getAsString().isBlank()) throw new IOException("Occupied slot has no Pokemon species");
            try { uuid(pokemon.get("UUID")); }
            catch (RuntimeException failure) { throw new IOException("Occupied slot has no valid Pokemon identity", failure); }
        }
    }

    private static int integer(JsonElement value) throws IOException {
        if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber())
            throw new IOException("Pokemon store count is not an integer");
        try { return value.getAsBigDecimal().intValueExact(); }
        catch (ArithmeticException | NumberFormatException failure) { throw new IOException("Invalid Pokemon store count", failure); }
    }

    private static void index(String key, String prefix, int limit) throws IOException {
        String suffix = key.substring(prefix.length());
        try {
            int index = Integer.parseInt(suffix);
            if (index < 0 || index >= limit || !suffix.equals(Integer.toString(index)))
                throw new NumberFormatException("Noncanonical slot index");
        } catch (NumberFormatException failure) { throw new IOException("Invalid Pokemon store slot index", failure); }
    }

    private static UUID uuid(JsonElement value) {
        if (value == null) throw new IllegalStateException("Missing Pokemon identity");
        // This is the exact codec used by Cobblemon 1.8.4 PokemonP1. Normalize
        // legacy string and native integer-array encodings before comparison.
        return UUIDUtil.LENIENT_CODEC.parse(JsonOps.INSTANCE, value).getOrThrow();
    }

    private static void findPokemon(JsonElement node, UUID uuid, List<JsonObject> found) {
        if (node.isJsonObject()) {
            JsonObject object = node.getAsJsonObject();
            if (object.has("Species") && object.has("UUID") && uuid(object.get("UUID")).equals(uuid)) found.add(object);
            for (JsonElement child : object.asMap().values()) findPokemon(child, uuid, found);
        } else if (node.isJsonArray()) for (JsonElement child : node.getAsJsonArray()) findPokemon(child, uuid, found);
    }
}
