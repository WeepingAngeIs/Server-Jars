package dev.unyielding.breedingreview;

import com.google.gson.JsonObject;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.UUID;
import java.util.zip.GZIPOutputStream;

/** In-memory native-codec compatibility and three strict-preflight refusal checks. */
public final class NbtChecks {
    private static final long LIMIT = 64L * 1024 * 1024;

    private NbtChecks() {}

    public static JsonObject run() throws Exception {
        Method validate = Class.forName("dev.unyielding.breeding.egg.NativeNbtValidation")
                .getDeclaredMethod("decompressAndValidate", byte[].class, long.class);
        validate.setAccessible(true);
        CompoundTag expected = representative();
        ByteArrayOutputStream encoded = new ByteArrayOutputStream();
        NbtIo.writeCompressed(expected, encoded);
        byte[] compressed = encoded.toByteArray();
        byte[] original = compressed.clone();
        byte[] raw = preflight(validate, compressed);
        ReviewCommon.check(Arrays.equals(original, compressed), "NBT_POSITIVE_INPUT_UNCHANGED");
        try (DataInputStream input = new DataInputStream(new ByteArrayInputStream(raw))) {
            CompoundTag decoded = NbtIo.read(input, NbtAccounter.create(LIMIT));
            ReviewCommon.check(input.read() == -1 && expected.equals(decoded), "NBT_NATIVE_ROUND_TRIP");
            ReviewCommon.check(decoded.getString("text\0key").equals(expected.getString("text\0key")), "NBT_MODIFIED_UTF_ROUND_TRIP");
        }

        rejectUnchanged(validate, duplicateNested(), "NESTED_DUPLICATE");
        rejectUnchanged(validate, Arrays.copyOf(compressed, compressed.length - 3), "TRUNCATED_COMPRESSED");
        byte[] trailing = Arrays.copyOf(raw, raw.length + 1);
        trailing[raw.length] = Tag.TAG_BYTE;
        rejectUnchanged(validate, gzip(trailing), "TRAILING_RAW");

        JsonObject result = new JsonObject();
        result.addProperty("native_writer_round_trip", true);
        result.addProperty("native_tag_types", 12);
        result.addProperty("modified_utf_round_trip", true);
        result.addProperty("nested_duplicate_rejected", true);
        result.addProperty("truncated_compressed_rejected", true);
        result.addProperty("trailing_raw_rejected", true);
        result.addProperty("input_arrays_unchanged", true);
        result.addProperty("negative_cases", 3);
        return result;
    }

    private static CompoundTag representative() {
        CompoundTag tag = new CompoundTag();
        tag.putByte("byte", Byte.MIN_VALUE);
        tag.putShort("short", Short.MIN_VALUE);
        tag.putInt("int", Integer.MAX_VALUE);
        tag.putLong("long", Long.MIN_VALUE);
        tag.putFloat("float", 1.25f);
        tag.putDouble("double", -2.5d);
        tag.putByteArray("bytes", new byte[] {Byte.MIN_VALUE, 0, Byte.MAX_VALUE});
        tag.putIntArray("ints", new int[] {Integer.MIN_VALUE, 0, Integer.MAX_VALUE});
        tag.putLongArray("longs", new long[] {Long.MIN_VALUE, 0, Long.MAX_VALUE});
        tag.putUUID("uuid", UUID.fromString("bd174792-0c02-45a1-8a69-7f25e5dd3d73"));
        tag.putString("text\0key", "nul\0 accent é supplementary 🐎");
        ListTag strings = new ListTag();
        strings.add(StringTag.valueOf("first"));
        strings.add(StringTag.valueOf("second\0é🐎"));
        tag.put("strings", strings);
        tag.put("empty_list", new ListTag());
        CompoundTag child = new CompoundTag();
        child.putBoolean("flag", true);
        child.putString("name", "nested");
        tag.put("compound", child);
        ListTag compounds = new ListTag();
        compounds.add(child.copy());
        tag.put("compounds", compounds);
        return tag;
    }

    private static byte[] duplicateNested() throws IOException {
        ByteArrayOutputStream raw = new ByteArrayOutputStream();
        try (DataOutputStream out = new DataOutputStream(raw)) {
            out.writeByte(Tag.TAG_COMPOUND); out.writeUTF("");
            out.writeByte(Tag.TAG_COMPOUND); out.writeUTF("nested");
            out.writeByte(Tag.TAG_INT); out.writeUTF("same"); out.writeInt(1);
            out.writeByte(Tag.TAG_INT); out.writeUTF("same"); out.writeInt(2);
            out.writeByte(Tag.TAG_END);
            out.writeByte(Tag.TAG_END);
        }
        return gzip(raw.toByteArray());
    }

    private static byte[] gzip(byte[] raw) throws IOException {
        ByteArrayOutputStream compressed = new ByteArrayOutputStream();
        try (GZIPOutputStream out = new GZIPOutputStream(compressed)) { out.write(raw); }
        return compressed.toByteArray();
    }

    private static void rejectUnchanged(Method validate, byte[] input, String label) throws Exception {
        byte[] original = input.clone();
        boolean refused = false;
        try {
            preflight(validate, input);
        } catch (IOException expected) {
            refused = true;
        } finally {
            ReviewCommon.check(Arrays.equals(original, input), "NBT_" + label + "_INPUT_UNCHANGED");
        }
        ReviewCommon.check(refused, "NBT_" + label + "_REFUSED");
    }

    private static byte[] preflight(Method validate, byte[] input) throws Exception {
        try {
            return (byte[]) validate.invoke(null, input, LIMIT);
        } catch (InvocationTargetException failure) {
            if (failure.getCause() instanceof IOException io) throw io;
            throw failure;
        }
    }
}
