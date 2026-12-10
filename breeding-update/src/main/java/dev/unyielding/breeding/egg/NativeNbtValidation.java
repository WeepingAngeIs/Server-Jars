package dev.unyielding.breeding.egg;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.EOFException;
import java.io.IOException;
import java.util.HashSet;
import java.util.Set;
import java.util.zip.CRC32;
import java.util.zip.DataFormatException;
import java.util.zip.Inflater;

/** Structural preflight only; NbtIo must still decode the returned native NBT bytes. */
final class NativeNbtValidation {
    // Minecraft 1.21.1 NbtAccounter.create/unlimitedHeap both use this container limit.
    private static final int MAX_DEPTH = 512;

    private NativeNbtValidation() {}

    /**
     * Validates complete gzip framing and one named compound root, without creating a Tag tree.
     * The same bound is applied to inflated bytes and native NbtAccounter heap estimates.
     * This method neither opens nor changes a file.
     */
    static byte[] decompressAndValidate(byte[] compressed, long maxUncompressedBytes) throws IOException {
        if (maxUncompressedBytes < 4 || maxUncompressedBytes > Integer.MAX_VALUE - 8L)
            throw new IOException("Invalid Pokemon NBT receipt limit");
        byte[] raw = decompress(compressed, maxUncompressedBytes);
        try (DataInputStream input = new DataInputStream(new ByteArrayInputStream(raw))) {
            if (input.readUnsignedByte() != 10) throw new IOException("Pokemon NBT root is not a compound");
            input.readUTF(); // Native named-root encoding uses DataInput's modified UTF-8.
            new Structure(input, maxUncompressedBytes).payload(10, 0);
            if (input.read() != -1) throw new IOException("Trailing Pokemon NBT data");
        }
        return raw;
    }

    private static byte[] decompress(byte[] compressed, long limit) throws IOException {
        if (compressed == null || compressed.length < 18) throw new EOFException("Incomplete Pokemon gzip image");
        ByteArrayOutputStream output = new ByteArrayOutputStream((int) Math.min(limit, 8192));
        Cursor cursor = new Cursor(compressed);
        byte[] buffer = new byte[8192];
        // GZIPInputStream accepts concatenated members, but can ignore non-member trailing
        // bytes. Parse the framing explicitly so every compressed byte is accounted for.
        while (cursor.remaining() != 0) {
            int header = cursor.position;
            if (cursor.u8() != 0x1f || cursor.u8() != 0x8b || cursor.u8() != 8)
                throw new IOException("Invalid or trailing Pokemon gzip data");
            int flags = cursor.u8();
            if ((flags & 0xe0) != 0) throw new IOException("Invalid Pokemon gzip flags");
            cursor.skip(6); // MTIME, XFL and OS do not change the uncompressed data.
            if ((flags & 4) != 0) cursor.skip(cursor.u16());
            if ((flags & 8) != 0) cursor.terminated();
            if ((flags & 16) != 0) cursor.terminated();
            if ((flags & 2) != 0) {
                CRC32 headerCrc = new CRC32();
                headerCrc.update(compressed, header, cursor.position - header);
                if (cursor.u16() != (headerCrc.getValue() & 0xffffL))
                    throw new IOException("Pokemon gzip header checksum differs");
            }

            CRC32 bodyCrc = new CRC32();
            Inflater inflater = new Inflater(true);
            long size;
            try {
                inflater.setInput(compressed, cursor.position, cursor.remaining());
                while (!inflater.finished()) {
                    int count = inflater.inflate(buffer);
                    if (count > 0) {
                        if (count > limit - output.size()) throw new IOException("Pokemon NBT exceeds byte limit");
                        output.write(buffer, 0, count);
                        bodyCrc.update(buffer, 0, count);
                    } else if (!inflater.finished()) {
                        if (inflater.needsInput()) throw new EOFException("Truncated Pokemon gzip body");
                        throw new IOException("Invalid Pokemon gzip body");
                    }
                }
                cursor.position = compressed.length - inflater.getRemaining();
                size = inflater.getBytesWritten();
            } catch (DataFormatException failure) {
                throw new IOException("Malformed Pokemon gzip body", failure);
            } finally {
                inflater.end();
            }
            if (cursor.u32() != bodyCrc.getValue() || cursor.u32() != (size & 0xffffffffL))
                throw new IOException("Pokemon gzip checksum or length differs");
        }
        return output.toByteArray();
    }

    private static final class Cursor {
        private final byte[] bytes;
        private int position;

        private Cursor(byte[] bytes) { this.bytes = bytes; }
        private int remaining() { return bytes.length - position; }
        private int u8() throws IOException {
            if (remaining() == 0) throw new EOFException("Truncated Pokemon gzip framing");
            return bytes[position++] & 0xff;
        }
        private int u16() throws IOException { return u8() | u8() << 8; }
        private long u32() throws IOException { return Integer.toUnsignedLong(u8() | u8() << 8 | u8() << 16 | u8() << 24); }
        private void skip(int count) throws IOException {
            if (count < 0 || count > remaining()) throw new EOFException("Truncated Pokemon gzip header");
            position += count;
        }
        private void terminated() throws IOException { while (u8() != 0) { /* gzip name/comment */ } }
    }

    private static final class Structure {
        private final DataInputStream input;
        private long heapRemaining;

        private Structure(DataInputStream input, long limit) {
            this.input = input;
            this.heapRemaining = limit;
        }

        private void payload(int type, int containers) throws IOException {
            switch (type) {
                case 1 -> scalar(1, 9);
                case 2 -> scalar(2, 10);
                case 3, 5 -> scalar(4, 12);
                case 4, 6 -> scalar(8, 16);
                case 7 -> array(1);
                case 8 -> {
                    account(36);
                    account(2L * input.readUTF().length());
                }
                case 9 -> list(containers);
                case 10 -> compound(containers);
                case 11 -> array(4);
                case 12 -> array(8);
                default -> throw new IOException("Invalid Pokemon NBT tag type");
            }
        }

        private void compound(int containers) throws IOException {
            depth(containers);
            account(48);
            Set<String> names = new HashSet<>();
            for (int type; (type = input.readUnsignedByte()) != 0;) {
                if (type > 12) throw new IOException("Invalid Pokemon NBT compound type");
                String name = input.readUTF();
                // Exact 1.21.1 CompoundTag accounting: name28+2/char and new map entry36.
                account(28L + 2L * name.length() + 36L);
                if (!names.add(name)) throw new IOException("Duplicate Pokemon NBT compound name");
                payload(type, containers + 1);
            }
        }

        private void list(int containers) throws IOException {
            depth(containers);
            account(37);
            int element = input.readUnsignedByte();
            int length = input.readInt();
            if (element > 12 || length < 0 || element == 0 && length != 0)
                throw new IOException("Invalid Pokemon NBT list");
            account(4L * length);
            // Reject impossible lengths before iteration; no element array is allocated here.
            int minimum = switch (element) {
                case 0 -> 0;
                case 1, 10 -> 1;
                case 2, 8 -> 2;
                case 3, 5, 7, 11, 12 -> 4;
                case 4, 6 -> 8;
                case 9 -> 5;
                default -> throw new IOException("Invalid Pokemon NBT list element");
            };
            requireBytes((long) length * minimum);
            for (int index = 0; index < length; index++) payload(element, containers + 1);
        }

        private void array(int width) throws IOException {
            int length = input.readInt();
            if (length < 0) throw new IOException("Negative Pokemon NBT array length");
            long bytes = (long) length * width;
            account(24L + bytes);
            requireBytes(bytes);
            input.skipNBytes(bytes);
        }

        private void scalar(int bytes, int heap) throws IOException {
            account(heap);
            input.skipNBytes(bytes);
        }

        private void requireBytes(long bytes) throws IOException {
            // This stream is backed only by the bounded immutable byte[] above.
            if (bytes > input.available()) throw new EOFException("Truncated Pokemon NBT payload");
        }

        private void account(long bytes) throws IOException {
            if (bytes < 0 || bytes > heapRemaining) throw new IOException("Pokemon NBT exceeds structural limit");
            heapRemaining -= bytes;
        }

        private static void depth(int containers) throws IOException {
            if (containers >= MAX_DEPTH) throw new IOException("Pokemon NBT exceeds native depth limit");
        }
    }
}
