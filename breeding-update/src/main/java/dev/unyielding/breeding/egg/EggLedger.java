package dev.unyielding.breeding.egg;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.nbt.TagParser;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Breeding-only append log. Each acknowledged change has a complete forced frame. */
final class EggLedger implements AutoCloseable {
    private static final int HEADER = 0x55424531, FRAME = 0x45474731, MAX_FRAME = 4 * 1024 * 1024;
    private final FileChannel channel;
    private final FileLock lock;
    private final Map<UUID, CompoundTag> eggs = new LinkedHashMap<>();
    private final Map<String, UUID> creationKeys = new LinkedHashMap<>();
    private final Map<String, CompoundTag> stations = new LinkedHashMap<>();
    private boolean poisoned;

    EggLedger(Path directory) throws IOException {
        Path path = directory.toAbsolutePath().normalize();
        boolean fresh = !Files.exists(path, LinkOption.NOFOLLOW_LINKS);
        if (fresh) {
            Files.createDirectories(path.getParent());
            Files.createDirectory(path);
            try (FileChannel init = FileChannel.open(path.resolve("eggs.v1"),
                    StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)) {
                ByteBuffer header = ByteBuffer.allocate(8).putInt(HEADER).putInt(1); header.flip();
                while (header.hasRemaining()) init.write(header);
                init.force(true);
            }
        }
        Path file = path.resolve("eggs.v1");
        if (!Files.isDirectory(path, LinkOption.NOFOLLOW_LINKS) || !Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS))
            throw new IOException("Breeding history is missing; preserve the directory and restore its ledger");
        FileChannel opened = FileChannel.open(file, StandardOpenOption.READ, StandardOpenOption.WRITE);
        FileLock acquired = null;
        try {
            acquired = opened.tryLock();
            if (acquired == null) throw new IOException("Breeding history is already open");
            channel = opened; lock = acquired;
            replay();
        } catch (Exception failure) {
            if (acquired != null) acquired.release();
            opened.close();
            if (failure instanceof IOException io) throw io;
            throw new IOException("Cannot read breeding history", failure);
        }
    }

    synchronized CompoundTag egg(UUID id) { CompoundTag tag = eggs.get(id); return tag == null ? null : tag.copy(); }
    synchronized UUID byKey(String key) { return creationKeys.get(key); }
    synchronized List<CompoundTag> eggs() { return eggs.values().stream().map(CompoundTag::copy).toList(); }
    synchronized CompoundTag station(UUID station, UUID owner) {
        CompoundTag tag = stations.get(station + "/" + owner);
        return tag == null ? new CompoundTag() : tag.getCompound("data").copy();
    }
    synchronized List<CompoundTag> stations() { return stations.values().stream().map(CompoundTag::copy).toList(); }

    synchronized void putEgg(CompoundTag egg) throws IOException {
        check(); validateEgg(egg);
        // The map advances only after append + force succeeds. Identical state is
        // already durable; a ready egg waiting for space must not append each tick.
        CompoundTag durable = eggs.get(egg.getUUID("id"));
        if (durable != null && durable.equals(egg)) return;
        if (durable != null && durable.getString("state").equals("ISSUED")
                && egg.getLong("remaining") < durable.getLong("remaining")) {
            CompoundTag unchanged = egg.copy();
            unchanged.put("remaining", durable.get("remaining").copy());
            if (unchanged.equals(durable)) {
                CompoundTag frame = new CompoundTag(); frame.putString("kind", "progress");
                frame.putUUID("id", egg.getUUID("id"));
                frame.putLong("from", durable.getLong("remaining")); frame.putLong("to", egg.getLong("remaining"));
                validateProgress(frame);
                append(frame); apply(frame);
                return;
            }
        }
        CompoundTag frame = new CompoundTag(); frame.putString("kind", "egg"); frame.put("data", egg.copy());
        append(frame); apply(frame);
    }

    synchronized void putStation(UUID id, UUID owner, CompoundTag data) throws IOException {
        check();
        CompoundTag frame = new CompoundTag(); frame.putString("kind", "station");
        frame.putUUID("station", id); frame.putUUID("owner", owner); frame.put("data", data.copy());
        append(frame); apply(frame);
    }

    private void validateEgg(CompoundTag egg) throws IOException {
        if (!egg.hasUUID("id") || !egg.hasUUID("pokemon") || !egg.hasUUID("recipient") || egg.getString("key").isEmpty())
            throw new IOException("Incomplete egg identity");
        String payload = egg.getString("payload");
        if (payload.isEmpty() || !digest(payload).equals(egg.getString("digest")))
            throw new IOException("Egg payload checksum mismatch");
        String state = egg.getString("state");
        if (!List.of("READY", "CLAIMING", "ISSUED", "HATCHING", "HATCHED", "HELD").contains(state)
                || !List.of("pasture", "command").contains(egg.getString("provenance")))
            throw new IOException("Unknown egg state or provenance");
        if (egg.getLong("duration") < 1 || egg.getLong("remaining") < 0 || egg.getLong("remaining") > egg.getLong("duration"))
            throw new IOException("Invalid saved incubation progress");
        UUID id = egg.getUUID("id");
        UUID keyOwner = creationKeys.get(egg.getString("key"));
        if (keyOwner != null && !keyOwner.equals(id)) throw new IOException("Repeated egg creation key");
        CompoundTag previous = eggs.get(id);
        if (previous != null) {
            for (String key : List.of("key", "payload", "digest", "json", "provenance"))
                if (!previous.getString(key).equals(egg.getString(key))) throw new IOException("Egg payload changed: " + key);
            for (String key : List.of("id", "pokemon", "recipient"))
                if (!previous.getUUID(key).equals(egg.getUUID(key))) throw new IOException("Egg identity changed");
            if (!previous.getCompound("summary").equals(egg.getCompound("summary"))) throw new IOException("Saved egg summary changed");
            if (previous.getBoolean("issued") && !egg.getBoolean("issued")) throw new IOException("Egg issuance reopened");
            if (egg.getLong("remaining") > previous.getLong("remaining")) throw new IOException("Egg progress moved backwards");
            String from = previous.getString("state");
            boolean allowed = from.equals(state) || switch (from) {
                case "READY" -> state.equals("CLAIMING") || state.equals("HELD");
                case "CLAIMING" -> state.equals("ISSUED") || state.equals("HELD");
                case "ISSUED" -> state.equals("HATCHING") || state.equals("HELD");
                case "HATCHING" -> state.equals("HATCHED") || state.equals("HELD");
                default -> false;
            };
            if (!allowed) throw new IOException("Invalid egg state transition");
            if (previous.hasUUID("hatcher") && (!egg.hasUUID("hatcher") || !previous.getUUID("hatcher").equals(egg.getUUID("hatcher"))))
                throw new IOException("Pending hatch recipient changed");
            if (previous.contains("stores") && !previous.get("stores").equals(egg.get("stores")))
                throw new IOException("Pending hatch destinations changed");
        } else if (!state.equals("READY") || egg.getBoolean("issued")) {
            throw new IOException("Missing initial egg record");
        }
        try {
            EggSummary summary = EggSummary.fromTag(egg.getCompound("summary"));
            if (!summary.eggId().equals(id) || !summary.pokemonId().equals(egg.getUUID("pokemon")) || !summary.digest().equals(egg.getString("digest")))
                throw new IllegalArgumentException("Egg summary identity mismatch");
        }
        catch (RuntimeException invalid) { throw new IOException("Invalid egg summary", invalid); }
    }

    private void check() throws IOException {
        if (poisoned || !channel.isOpen()) throw new IOException("Breeding history unavailable; breeding is paused");
    }

    /** A delta can change only progress of an existing, exactly matching issued egg. */
    private void validateProgress(CompoundTag frame) throws IOException {
        if (!frame.getAllKeys().equals(Set.of("kind", "id", "from", "to")) || !frame.hasUUID("id")
                || !frame.contains("from", Tag.TAG_LONG) || !frame.contains("to", Tag.TAG_LONG))
            throw new IOException("Invalid egg progress record");
        CompoundTag durable = eggs.get(frame.getUUID("id"));
        if (durable == null || !durable.getString("state").equals("ISSUED"))
            throw new IOException("Egg progress has no issued predecessor");
        long previous = frame.getLong("from"), next = frame.getLong("to");
        if (previous != durable.getLong("remaining") || next < 0 || next >= previous)
            throw new IOException("Egg progress predecessor or range mismatch");
    }

    private void append(CompoundTag frame) throws IOException {
        byte[] body = frame.toString().getBytes(StandardCharsets.UTF_8);
        if (body.length == 0 || body.length > MAX_FRAME) throw new IOException("Breeding record exceeds limit");
        ByteBuffer bytes = ByteBuffer.allocate(8 + body.length + 32).putInt(FRAME).putInt(body.length).put(body).put(hash(body));
        bytes.flip();
        try {
            channel.position(channel.size());
            while (bytes.hasRemaining()) channel.write(bytes);
            channel.force(true);
        } catch (IOException failure) { poisoned = true; throw failure; }
    }

    private void replay() throws IOException {
        ByteBuffer header = ByteBuffer.allocate(8);
        readFully(header); header.flip();
        if (header.getInt() != HEADER || header.getInt() != 1) throw new IOException("Unknown breeding journal format");
        while (channel.position() < channel.size()) {
            long start = channel.position();
            // An incomplete tail is ambiguous evidence. Preserve the complete file and
            // pause breeding rather than truncating it or replaying another delivery.
            if (channel.size() - start < 8) { preserveTail(start); break; }
            header.clear(); readFully(header); header.flip();
            int magic = header.getInt(), size = header.getInt();
            if (magic != FRAME || size < 1 || size > MAX_FRAME) throw new IOException("Corrupt breeding frame header");
            if (channel.size() - channel.position() < size + 32L) { preserveTail(start); break; }
            ByteBuffer data = ByteBuffer.allocate(size + 32); readFully(data); data.flip();
            byte[] body = new byte[size], checksum = new byte[32]; data.get(body); data.get(checksum);
            if (!MessageDigest.isEqual(hash(body), checksum)) throw new IOException("Corrupt breeding frame checksum");
            try {
                CompoundTag frame = TagParser.parseTag(new String(body, StandardCharsets.UTF_8));
                if (frame.getString("kind").equals("egg")) validateEgg(frame.getCompound("data"));
                apply(frame);
            } catch (IOException failure) { throw failure; }
            catch (Exception failure) { throw new IOException("Invalid breeding frame", failure); }
        }
    }

    private void preserveTail(long start) throws IOException {
        // Do not truncate or rewrite evidence automatically. An incomplete record holds
        // breeding; the verified prefix remains available only for pending guards.
        throw new IOException("Incomplete breeding journal tail at byte " + start + "; preserve history for recovery");
    }

    private void apply(CompoundTag frame) throws IOException {
        if (frame.getString("kind").equals("egg")) {
            CompoundTag egg = frame.getCompound("data").copy();
            eggs.put(egg.getUUID("id"), egg); creationKeys.put(egg.getString("key"), egg.getUUID("id"));
        } else if (frame.getString("kind").equals("progress")) {
            validateProgress(frame);
            UUID id = frame.getUUID("id");
            CompoundTag egg = eggs.get(id).copy(); egg.putLong("remaining", frame.getLong("to"));
            eggs.put(id, egg);
        } else if (frame.getString("kind").equals("station")) {
            if (!frame.hasUUID("station") || !frame.hasUUID("owner")) throw new IOException("Invalid station identity");
            stations.put(frame.getUUID("station") + "/" + frame.getUUID("owner"), frame.copy());
        } else throw new IOException("Unknown breeding record kind");
    }

    private void readFully(ByteBuffer bytes) throws IOException {
        while (bytes.hasRemaining()) if (channel.read(bytes) < 0) throw new IOException("Incomplete breeding journal");
    }
    static String digest(String text) { return HexFormat.of().formatHex(hash(text.getBytes(StandardCharsets.UTF_8))); }
    private static byte[] hash(byte[] bytes) {
        try { return MessageDigest.getInstance("SHA-256").digest(bytes); }
        catch (NoSuchAlgorithmException impossible) { throw new AssertionError(impossible); }
    }
    @Override public synchronized void close() throws IOException { try { lock.release(); } finally { channel.close(); } }
}
