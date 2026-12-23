package com.github._1c_syntax.bsl.context;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInput;
import java.io.DataInputStream;
import java.io.DataOutput;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.Objects;
import java.util.zip.CRC32C;
import java.util.zip.CheckedInputStream;
import java.util.zip.CheckedOutputStream;

/**
 * BSL context snapshot envelope: ASCII {@code BSLCSNAP}, u32 format version,
 * 32 raw fingerprint bytes, one self-delimiting payload, u32 CRC32C of everything
 * before the checksum, and EOF. Integers are big-endian.
 */
final class SnapshotFrame {
    private static final long MAGIC = 0x42534c43534e4150L;
    private static final int KEY_BYTES = 32;
    private static final int MIN_FRAME_BYTES = Long.BYTES + Integer.BYTES + KEY_BYTES + Integer.BYTES;
    // More than four times the observed ~28 MB snapshot; includes header and checksum.
    private static final int MAX_FRAME_BYTES = 128 * 1024 * 1024;

    private SnapshotFrame() {
    }

    @FunctionalInterface
    interface PayloadWriter {
        void write(DataOutput output) throws IOException;
    }

    @FunctionalInterface
    interface PayloadReader<T> {
        // Consume exactly one payload. No read-ahead (including readLine) or external publication.
        T read(DataInput input) throws IOException;
    }

    static void write(OutputStream destination, String fingerprint, PayloadWriter writer) throws IOException {
        write(destination, fingerprint, MAX_FRAME_BYTES, writer);
    }

    static <T> T read(InputStream source, String fingerprint, PayloadReader<T> reader) throws IOException {
        return read(source, fingerprint, MAX_FRAME_BYTES, reader);
    }

    static void write(OutputStream destination, String fingerprint, int limit, PayloadWriter writer) throws IOException {
        checkLimit(limit);
        var key = parseKey(fingerprint);
        var checksum = new CRC32C();
        var bounded = new BoundedOutput(new BufferedOutputStream(destination), limit);
        var data = new DataOutputStream(new CheckedOutputStream(bounded, checksum));
        data.writeLong(MAGIC);
        data.writeInt(HbkFingerprint.FORMAT_VERSION);
        data.write(key);
        writer.write(data);
        data.writeInt((int) checksum.getValue());
        data.flush();
    }

    static <T> T read(InputStream source, String fingerprint, int limit, PayloadReader<T> reader) throws IOException {
        checkLimit(limit);
        var key = parseKey(fingerprint);
        var checksum = new CRC32C();
        var bounded = new BoundedInput(source, limit);
        // The buffer may prefetch footer bytes, but only logically consumed bytes reach the checksum.
        var data = new DataInputStream(new CheckedInputStream(new BufferedInputStream(bounded), checksum));
        if (data.readLong() != MAGIC) {
            throw new IOException("Invalid snapshot magic");
        }
        if (data.readInt() != HbkFingerprint.FORMAT_VERSION) {
            throw new IOException("Unsupported snapshot version");
        }
        var actualKey = new byte[KEY_BYTES];
        data.readFully(actualKey);
        if (!Arrays.equals(actualKey, key)) {
            throw new IOException("Snapshot fingerprint mismatch");
        }
        var result = reader.read(data);
        var calculated = (int) checksum.getValue();
        if (data.readInt() != calculated) {
            throw new IOException("Snapshot checksum mismatch");
        }
        if (data.read() != -1) {
            throw new IOException("Trailing data after snapshot");
        }
        // At the exact limit, bounded EOF is synthetic. Probe one byte to require real EOF.
        if (bounded.remaining == 0 && source.read() != -1) {
            throw limitExceeded();
        }
        return result;
    }

    private static byte[] parseKey(String fingerprint) throws IOException {
        if (fingerprint == null || fingerprint.length() != 2 * KEY_BYTES) {
            throw new IOException("Expected a 64-digit hexadecimal snapshot fingerprint");
        }
        try {
            return HexFormat.of().parseHex(fingerprint);
        } catch (IllegalArgumentException e) {
            throw new IOException("Invalid hexadecimal snapshot fingerprint", e);
        }
    }

    private static void checkLimit(int limit) throws IOException {
        if (limit < MIN_FRAME_BYTES) {
            throw limitExceeded();
        }
    }

    private static IOException limitExceeded() {
        return new IOException("Snapshot frame size limit exceeded");
    }

    private static final class BoundedInput extends InputStream {
        private final InputStream source;
        private int remaining;

        BoundedInput(InputStream source, int limit) {
            this.source = source;
            remaining = limit;
        }

        @Override
        public int read() throws IOException {
            if (remaining == 0) {
                return -1;
            }
            var value = source.read();
            if (value >= 0) {
                remaining--;
            }
            return value;
        }

        @Override
        public int read(byte[] bytes, int offset, int length) throws IOException {
            Objects.checkFromIndexSize(offset, length, bytes.length);
            if (length == 0) {
                return 0;
            }
            if (remaining == 0) {
                return -1;
            }
            var count = source.read(bytes, offset, Math.min(length, remaining));
            if (count > 0) {
                remaining -= count;
            }
            return count;
        }
    }

    private static final class BoundedOutput extends OutputStream {
        private final OutputStream destination;
        private int remaining;

        BoundedOutput(OutputStream destination, int limit) {
            this.destination = destination;
            remaining = limit;
        }

        @Override
        public void write(int value) throws IOException {
            reserve(1);
            destination.write(value);
        }

        @Override
        public void write(byte[] bytes, int offset, int length) throws IOException {
            Objects.checkFromIndexSize(offset, length, bytes.length);
            reserve(length);
            destination.write(bytes, offset, length);
        }

        @Override
        public void flush() throws IOException {
            destination.flush();
        }

        private void reserve(int length) throws IOException {
            if (length > remaining) {
                throw limitExceeded();
            }
            remaining -= length;
        }
    }
}
