package dev.unyielding.breeding.egg;

import com.cobblemon.mod.common.Cobblemon;
import com.cobblemon.mod.common.api.storage.PokemonStore;
import com.cobblemon.mod.common.api.storage.PokemonStoreManager;
import com.cobblemon.mod.common.api.storage.adapter.flatfile.JSONStoreAdapter;
import com.cobblemon.mod.common.api.storage.adapter.flatfile.NBTStoreAdapter;
import com.cobblemon.mod.common.api.storage.adapter.flatfile.OneToOneFileStoreAdapter;
import com.cobblemon.mod.common.api.storage.factory.FileBackedPokemonStoreFactory;
import com.cobblemon.mod.common.api.storage.factory.PokemonStoreFactory;
import com.cobblemon.mod.common.api.storage.party.PlayerPartyStore;
import com.cobblemon.mod.common.api.storage.pc.PCStore;
import com.cobblemon.mod.common.pokemon.Pokemon;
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
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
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
    private static final int MAX_FILE_BYTES = 64 * 1024 * 1024;
    record Handle(PokemonStore<?> store, FileBackedPokemonStoreFactory<?> factory,
                  OneToOneFileStoreAdapter<?> adapter, Path primary) {
        String key() { return store.getClass().getName() + "/" + store.getUuid(); }
    }
    /** Keep the native representation until the server thread requests strict decoding. */
    record SavedPokemon(JsonObject json, CompoundTag nbt) {
        SavedPokemon {
            if ((json == null) == (nbt == null)) throw new IllegalArgumentException("Ambiguous Pokemon receipt format");
            json = json == null ? null : json.deepCopy();
            nbt = nbt == null ? null : nbt.copy();
        }
        @Override public JsonObject json() { return json == null ? null : json.deepCopy(); }
        @Override public CompoundTag nbt() { return nbt == null ? null : nbt.copy(); }
        Pokemon load(RegistryAccess registries) {
            return nbt != null ? Pokemon.Companion.loadFromNBT(registries, nbt.copy())
                    : Pokemon.Companion.loadFromJSON(registries, json.deepCopy());
        }
    }
    private record Snapshot(JsonObject json, CompoundTag nbt) {
        Snapshot {
            if ((json == null) == (nbt == null)) throw new IllegalArgumentException("Ambiguous Pokemon store image");
        }
        void validate(Class<?> type) throws IOException {
            if (nbt != null) validateStore(nbt, type); else validateStore(json, type);
        }
        void find(UUID identity, List<SavedPokemon> found) {
            if (nbt != null) findPokemon(nbt, identity, found); else findPokemon(json, identity, found);
        }
    }
    record Image(String key, Snapshot primary, List<Snapshot> alternatives) {}
    record Receipt(List<Image> images) {
        List<SavedPokemon> matches(JsonElement uuid) {
            List<SavedPokemon> found = new ArrayList<>();
            UUID identity = uuid(uuid);
            for (Image image : images) image.primary().find(identity, found);
            return found;
        }
        boolean alternativeContains(JsonElement uuid) {
            List<SavedPokemon> found = new ArrayList<>();
            UUID identity = uuid(uuid);
            for (Image image : images) for (Snapshot alternative : image.alternatives()) alternative.find(identity, found);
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
                Object selected = access.unyielding$getAdapter();
                if (selected == null || (selected.getClass() != JSONStoreAdapter.class && selected.getClass() != NBTStoreAdapter.class))
                    throw new IllegalStateException("This Pokemon storage format has no breeding receipt support");
                OneToOneFileStoreAdapter<?> adapter = (OneToOneFileStoreAdapter<?>) selected;
                if (found != null) throw new IllegalStateException("Ambiguous Pokemon storage backend");
                @SuppressWarnings({"rawtypes", "unchecked"})
                Path primary = adapter.getFile((Class) store.getClass(), store.getUuid()).toPath();
                found = new Handle(store, fileFactory, adapter, primary);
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
        Map<String, Snapshot> expected = new LinkedHashMap<>();
        // This entire preparation runs on the server thread. The native writer snapshots
        // the same stores before the next tick is allowed to change them.
        for (Handle handle : handles) {
            try {
                Snapshot snapshot;
                if (handle.adapter() instanceof NBTStoreAdapter nbt) {
                    snapshot = new Snapshot(null, nbt.serialize(handle.store(), registries).copy());
                } else {
                    // Native JSON contains Float values; compare its serialized numeric
                    // representation, rather than Float.doubleValue() against decimals.
                    try (JsonReader reader = new JsonReader(new StringReader(handle.adapter().serialize(handle.store(), registries).toString()))) {
                        reader.setLenient(false);
                        snapshot = new Snapshot(readValue(reader, 0, new int[] { 0 }).getAsJsonObject(), null);
                    }
                }
                snapshot.validate(handle.store().getClass());
                expected.put(handle.key(), snapshot);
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
                            Snapshot primary = readStrict(handle, handle.primary());
                            primary.validate(handle.store().getClass());
                            List<Snapshot> alternatives = new ArrayList<>();
                            if (includeAlternatives) {
                                // Exact 1.8.4 OneToOneFileStoreAdapter suffixes.
                                for (String suffix : List.of(".old", ".temp")) {
                                    Path alternate = Path.of(handle.primary().toString() + suffix);
                                    if (Files.exists(alternate, LinkOption.NOFOLLOW_LINKS)) {
                                        Snapshot decoded = readStrict(handle, alternate);
                                        decoded.validate(handle.store().getClass());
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

    private static Snapshot readStrict(Handle handle, Path path) throws IOException {
        return handle.adapter() instanceof NBTStoreAdapter
                ? new Snapshot(null, readNbtStrict(path)) : new Snapshot(readStrict(path), null);
    }

    static CompoundTag readNbtStrict(Path path) throws IOException {
        if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) throw new IOException("Pokemon primary file is missing");
        long length = Files.size(path);
        if (length < 2 || length > MAX_FILE_BYTES) throw new IOException("Pokemon file length is invalid");
        try (InputStream input = Files.newInputStream(path)) {
            byte[] compressed = input.readNBytes(MAX_FILE_BYTES + 1);
            if (compressed.length > MAX_FILE_BYTES) throw new IOException("Pokemon file length is invalid");
            // Native CompoundTag decoding replaces duplicate names. Validate the exact
            // compressed bytes first, then retain the original native NBT representation.
            byte[] raw = NativeNbtValidation.decompressAndValidate(compressed, MAX_FILE_BYTES);
            try (DataInputStream data = new DataInputStream(new ByteArrayInputStream(raw))) {
                CompoundTag decoded = NbtIo.read(data, NbtAccounter.create(MAX_FILE_BYTES));
                if (data.read() != -1) throw new IOException("Trailing Pokemon NBT data");
                return decoded;
            }
        } catch (RuntimeException failure) { throw new IOException("Pokemon primary NBT cannot be decoded", failure); }
    }

    static JsonObject readStrict(Path path) throws IOException {
        if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) throw new IOException("Pokemon primary file is missing");
        long length = Files.size(path);
        if (length < 2 || length > MAX_FILE_BYTES) throw new IOException("Pokemon file length is invalid");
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

    private static void validateStore(CompoundTag object, Class<?> type) throws IOException {
        if (type == PlayerPartyStore.class) {
            if (!object.contains("SlotCount", Tag.TAG_INT) || object.getInt("SlotCount") != 6)
                throw new IOException("Unsupported or incomplete party NBT image");
            validateSlots(object, 6);
        } else if (type == PCStore.class) {
            // Exact 1.8.4 PCStore.saveToNBT writes a short count and a boolean byte.
            if (!object.contains("BoxCount", Tag.TAG_SHORT) || !object.contains("BoxCountLocked", Tag.TAG_BYTE)
                    || (object.getByte("BoxCountLocked") != 0 && object.getByte("BoxCountLocked") != 1))
                throw new IOException("Incomplete PC NBT image");
            int boxes = object.getShort("BoxCount");
            if (boxes < 0 || boxes > 4096) throw new IOException("Invalid PC box count");
            for (int box = 0; box < boxes; box++) {
                String key = "Box" + box;
                if (!object.contains(key, Tag.TAG_COMPOUND)) throw new IOException("Missing PC box in persisted NBT image");
                validateSlots(object.getCompound(key), 30);
            }
            for (String key : object.getAllKeys()) if (key.startsWith("Box") && !key.equals("BoxCount") && !key.equals("BoxCountLocked"))
                index(key, "Box", boxes);
            if (!object.contains("BackupStore", Tag.TAG_COMPOUND)) throw new IOException("Missing PC backup store");
            validateSlots(object.getCompound("BackupStore"), Integer.MAX_VALUE);
        } else throw new IOException("Unsupported Pokemon store image");
    }

    private static void validateSlots(CompoundTag object, int count) throws IOException {
        for (String key : object.getAllKeys()) {
            if (!key.startsWith("Slot") || key.equals("SlotCount")) continue;
            index(key, "Slot", count);
            if (!object.contains(key, Tag.TAG_COMPOUND)) throw new IOException("Malformed occupied Pokemon NBT slot");
            CompoundTag pokemon = object.getCompound(key);
            if (!pokemon.contains("Species", Tag.TAG_STRING) || pokemon.getString("Species").isBlank())
                throw new IOException("Occupied slot has no Pokemon species");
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

    private static UUID uuid(Tag value) {
        if (value == null) throw new IllegalStateException("Missing Pokemon identity");
        return UUIDUtil.LENIENT_CODEC.parse(NbtOps.INSTANCE, value).getOrThrow();
    }

    private static void findPokemon(JsonElement node, UUID uuid, List<SavedPokemon> found) {
        if (node.isJsonObject()) {
            JsonObject object = node.getAsJsonObject();
            if (object.has("Species") && object.has("UUID") && uuid(object.get("UUID")).equals(uuid)) found.add(new SavedPokemon(object, null));
            for (JsonElement child : object.asMap().values()) findPokemon(child, uuid, found);
        } else if (node.isJsonArray()) for (JsonElement child : node.getAsJsonArray()) findPokemon(child, uuid, found);
    }

    private static void findPokemon(Tag node, UUID uuid, List<SavedPokemon> found) {
        if (node instanceof CompoundTag object) {
            if (object.contains("Species") && object.contains("UUID") && uuid(object.get("UUID")).equals(uuid))
                found.add(new SavedPokemon(null, object));
            for (String key : object.getAllKeys()) findPokemon(object.get(key), uuid, found);
        } else if (node instanceof ListTag list) for (Tag child : list) findPokemon(child, uuid, found);
    }
}
