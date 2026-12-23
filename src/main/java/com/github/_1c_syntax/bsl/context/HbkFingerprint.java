package com.github._1c_syntax.bsl.context;

import java.io.DataOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.channels.Channels;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.DigestOutputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Objects;

/**
 * Fingerprint of the resolved HBK inputs, independent of their paths and timestamps.
 * The stream is domain (ASCII with trailing NUL), version (u32), then six fixed slots.
 * Each slot is role (u8), presence (u8: 0 or 1), length (u64, zero if absent), then
 * exactly length bytes. Integers are big-endian.
 */
final class HbkFingerprint {
    // Bump when the format or parser semantics change; shared with snapshot framing.
    static final int FORMAT_VERSION = 1;
    private static final byte[] DOMAIN = "BSL-CONTEXT/HBK-FINGERPRINT\0".getBytes(StandardCharsets.US_ASCII);

    private HbkFingerprint() {
    }

    static String compute(HbkInputs inputs) throws IOException {
        var main = Objects.requireNonNull(inputs.shcntx(), "Missing required shcntx path");
        var digest = sha256();
        var buffer = new byte[8192];
        try (var out = new DataOutputStream(new DigestOutputStream(OutputStream.nullOutputStream(), digest))) {
            out.write(DOMAIN);
            out.writeInt(FORMAT_VERSION);
            writeSlot(out, 1, main, buffer);
            writeSlot(out, 2, inputs.shcntxEn(), buffer);
            writeSlot(out, 3, inputs.shlangRu(), buffer);
            writeSlot(out, 4, inputs.shlangEn(), buffer);
            writeSlot(out, 5, inputs.shqueryRu(), buffer);
            writeSlot(out, 6, inputs.shqueryEn(), buffer);
        }
        return HexFormat.of().formatHex(digest.digest());
    }

    private static void writeSlot(DataOutputStream out, int role, Path path, byte[] buffer) throws IOException {
        out.writeByte(role);
        out.writeBoolean(path != null);
        if (path == null) {
            out.writeLong(0);
            return;
        }
        try (var file = Files.newByteChannel(path)) {
            var input = Channels.newInputStream(file);
            var length = file.size();
            out.writeLong(length);
            for (long remaining = length; remaining > 0; ) {
                var count = input.read(buffer, 0, (int) Math.min(buffer.length, remaining));
                if (count < 0) {
                    throw lengthChanged(path);
                }
                out.write(buffer, 0, count);
                remaining -= count;
            }
            if (input.read() != -1 || file.size() != length) {
                throw lengthChanged(path);
            }
        }
    }

    private static IOException lengthChanged(Path path) {
        return new IOException("HBK length changed while reading: " + path);
    }

    private static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }
}
