package dev.unyielding.breedingreview;

import com.google.gson.JsonObject;
import dev.unyielding.breeding.egg.EggService;
import java.io.IOException;
import java.io.OutputStream;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.nbt.TagParser;

/** Isolated journal-format probes. Never writes the real service journal or native Pokemon stores. */
final class LedgerChecks {
    private static final int HEADER = 0x55424531, FRAME = 0x45474731;

    static JsonObject run(EggService service, UUID eggId, Path probeRoot) throws Exception {
        Access access = new Access();
        Field field = EggService.class.getDeclaredField("ledger");
        field.setAccessible(true);
        Object liveLedger = field.get(service);
        CompoundTag ready = access.egg(liveLedger, eggId).copy();
        ReviewCommon.check(ready.getString("state").equals("READY") && !ready.getBoolean("issued")
                && ready.getLong("remaining") > 2, "LEDGER_PROBE_AUTHENTIC_READY_RECORD");
        // CONTROL is excluded from uploaded artifacts. CREATE_NEW semantics prevent
        // a probe from reusing or overwriting an earlier journal, including the live one.
        Files.createDirectory(probeRoot);
        Path legacy = probeRoot.resolve("legacy-and-progress");
        writeJournal(legacy, List.of(full(ready)));
        long readyBytes = Files.size(file(legacy));
        try (Opened opened = access.open(legacy)) {
            access.put(opened.value, ready.copy());
            ReviewCommon.check(Files.size(file(legacy)) == readyBytes, "IDENTICAL_READY_PUT_NO_GROWTH");
        }

        CompoundTag claiming = ready.copy();
        claiming.putString("state", "CLAIMING");
        claiming.putString("claim_phase", "PREPARED");
        claiming.putUUID("collector", ready.getUUID("recipient"));
        CompoundTag attempted = claiming.copy(); attempted.putString("claim_phase", "ATTEMPTED");
        CompoundTag issued = attempted.copy(); issued.putBoolean("issued", true); issued.putString("state", "ISSUED");
        CompoundTag legacyProgress = issued.copy(); legacyProgress.putLong("remaining", issued.getLong("remaining") - 1);
        List<CompoundTag> oldFrames = List.of(full(claiming), full(attempted), full(issued), full(legacyProgress));
        append(file(legacy), oldFrames);
        long legacyBytes = Files.size(file(legacy));
        long fullProgressBytes = encode(full(legacyProgress)).length;
        CompoundTag current = legacyProgress.copy(); current.putLong("remaining", current.getLong("remaining") - 1);
        try (Opened opened = access.open(legacy)) {
            ReviewCommon.check(access.egg(opened.value, eggId).equals(legacyProgress), "LEGACY_FULL_PROGRESS_REPLAY");
            access.put(opened.value, legacyProgress.copy());
            ReviewCommon.check(Files.size(file(legacy)) == legacyBytes, "IDENTICAL_ISSUED_PUT_NO_GROWTH");
            access.put(opened.value, current.copy());
            ReviewCommon.check(access.egg(opened.value, eggId).equals(current), "PROGRESS_PRESERVES_FULL_RECORD");
        }
        byte[] complete = Files.readAllBytes(file(legacy));
        CompoundTag delta = decodeSingle(Arrays.copyOfRange(complete, Math.toIntExact(legacyBytes), complete.length));
        ReviewCommon.check(delta.getAllKeys().equals(Set.of("kind", "id", "from", "to"))
                && delta.getString("kind").equals("progress") && delta.hasUUID("id") && delta.getUUID("id").equals(eggId)
                && delta.contains("from", Tag.TAG_LONG) && delta.contains("to", Tag.TAG_LONG)
                && delta.getLong("from") == legacyProgress.getLong("remaining")
                && delta.getLong("to") == current.getLong("remaining"), "ONLY_PROGRESS_DELTA_APPENDED");
        long deltaBytes = complete.length - legacyBytes;
        ReviewCommon.check(deltaBytes > 0 && deltaBytes < fullProgressBytes, "PROGRESS_FRAME_SMALLER_THAN_FULL_RECORD");
        try (Opened opened = access.open(legacy)) {
            ReviewCommon.check(access.egg(opened.value, eggId).equals(current), "LEGACY_PLUS_DELTA_REPLAY_EXACT");
            access.put(opened.value, current.copy());
            ReviewCommon.check(Files.size(file(legacy)) == complete.length, "IDENTICAL_REPLAYED_PUT_NO_GROWTH");
        }

        Path wrongState = probeRoot.resolve("wrong-state");
        writeJournal(wrongState, List.of(full(ready), progress(eggId, ready.getLong("remaining"), ready.getLong("remaining") - 1)));
        rejectPreservingBytes(access, wrongState, "PROGRESS_READY_PREDECESSOR_REJECTED");
        Path wrongPrior = probeRoot.resolve("wrong-prior");
        writeJournal(wrongPrior, List.of(full(ready), full(claiming), full(attempted), full(issued), full(legacyProgress),
                progress(eggId, legacyProgress.getLong("remaining") + 1, legacyProgress.getLong("remaining") - 1)));
        rejectPreservingBytes(access, wrongPrior, "PROGRESS_WRONG_PRIOR_REJECTED");
        ReviewCommon.check(access.egg(liveLedger, eggId).equals(ready), "LIVE_READY_RECORD_UNCHANGED_BY_PROBE");

        JsonObject result = new JsonObject();
        result.addProperty("authentic_ready_record_copied_read_only", true);
        result.addProperty("legacy_full_frames_replayed", true);
        result.addProperty("legacy_and_progress_replay_exact", true);
        result.addProperty("immutable_record_preserved", true);
        result.addProperty("identical_ready_issued_replayed_put_no_growth", true);
        result.addProperty("ready_predecessor_rejected_without_rewrite", true);
        result.addProperty("wrong_prior_rejected_without_rewrite", true);
        result.addProperty("live_record_unchanged", true);
        result.addProperty("ready_journal_bytes", readyBytes);
        result.addProperty("legacy_prefix_bytes", legacyBytes);
        result.addProperty("full_progress_frame_bytes", fullProgressBytes);
        result.addProperty("new_progress_frame_bytes", deltaBytes);
        result.addProperty("replayed_journal_bytes", complete.length);
        return result;
    }

    private static CompoundTag full(CompoundTag record) {
        CompoundTag frame = new CompoundTag(); frame.putString("kind", "egg"); frame.put("data", record.copy()); return frame;
    }
    private static CompoundTag progress(UUID id, long from, long to) {
        CompoundTag frame = new CompoundTag(); frame.putString("kind", "progress"); frame.putUUID("id", id);
        frame.putLong("from", from); frame.putLong("to", to); return frame;
    }
    private static Path file(Path directory) { return directory.resolve("eggs.v1"); }
    private static byte[] encode(CompoundTag frame) throws Exception {
        byte[] body = frame.toString().getBytes(StandardCharsets.UTF_8);
        byte[] checksum = MessageDigest.getInstance("SHA-256").digest(body);
        return ByteBuffer.allocate(8 + body.length + checksum.length).putInt(FRAME).putInt(body.length).put(body).put(checksum).array();
    }
    private static void writeJournal(Path directory, List<CompoundTag> frames) throws Exception {
        Files.createDirectory(directory);
        try (OutputStream output = Files.newOutputStream(file(directory), StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)) {
            output.write(ByteBuffer.allocate(8).putInt(HEADER).putInt(1).array());
            for (CompoundTag frame : frames) output.write(encode(frame));
        }
    }
    private static void append(Path path, List<CompoundTag> frames) throws Exception {
        try (OutputStream output = Files.newOutputStream(path, StandardOpenOption.APPEND)) {
            for (CompoundTag frame : frames) output.write(encode(frame));
        }
    }
    private static CompoundTag decodeSingle(byte[] bytes) throws Exception {
        ByteBuffer frame = ByteBuffer.wrap(bytes);
        ReviewCommon.check(frame.remaining() >= 40 && frame.getInt() == FRAME, "PROGRESS_FRAME_HEADER");
        int size = frame.getInt();
        ReviewCommon.check(size > 0 && frame.remaining() == size + 32, "EXACTLY_ONE_PROGRESS_FRAME");
        byte[] body = new byte[size], checksum = new byte[32]; frame.get(body); frame.get(checksum);
        ReviewCommon.check(MessageDigest.isEqual(checksum, MessageDigest.getInstance("SHA-256").digest(body)), "PROGRESS_FRAME_CHECKSUM");
        return TagParser.parseTag(new String(body, StandardCharsets.UTF_8));
    }
    private static void rejectPreservingBytes(Access access, Path directory, String check) throws Exception {
        byte[] before = Files.readAllBytes(file(directory));
        boolean rejected = false;
        Opened opened = null;
        try { opened = access.open(directory); }
        catch (IOException expected) { rejected = true; }
        if (opened != null) opened.close();
        ReviewCommon.check(rejected, check);
        ReviewCommon.check(Arrays.equals(before, Files.readAllBytes(file(directory))), "REJECTED_JOURNAL_NOT_REWRITTEN");
    }

    private static final class Access {
        private final Constructor<?> constructor;
        private final Method egg, put;
        Access() throws Exception {
            Class<?> type = Class.forName("dev.unyielding.breeding.egg.EggLedger");
            constructor = type.getDeclaredConstructor(Path.class); constructor.setAccessible(true);
            egg = type.getDeclaredMethod("egg", UUID.class); egg.setAccessible(true);
            put = type.getDeclaredMethod("putEgg", CompoundTag.class); put.setAccessible(true);
        }
        Opened open(Path directory) throws Exception {
            try { return new Opened(constructor.newInstance(directory)); }
            catch (InvocationTargetException failure) { throw cause(failure); }
        }
        CompoundTag egg(Object ledger, UUID id) throws Exception {
            try { return (CompoundTag) egg.invoke(ledger, id); }
            catch (InvocationTargetException failure) { throw cause(failure); }
        }
        void put(Object ledger, CompoundTag record) throws Exception {
            try { put.invoke(ledger, record); }
            catch (InvocationTargetException failure) { throw cause(failure); }
        }
        private static Exception cause(InvocationTargetException failure) {
            if (failure.getCause() instanceof Exception exception) return exception;
            if (failure.getCause() instanceof Error error) throw error;
            return new IllegalStateException("LEDGER_PROBE_REFLECTION_FAILURE");
        }
    }
    private record Opened(Object value) implements AutoCloseable {
        @Override public void close() throws Exception { ((AutoCloseable) value).close(); }
    }
}
