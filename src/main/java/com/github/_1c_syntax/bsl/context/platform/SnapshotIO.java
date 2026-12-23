package com.github._1c_syntax.bsl.context.platform;

import java.io.DataInput;
import java.io.DataOutput;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;

/**
 * Primitives for one snapshot payload. Flags are one byte (0 or 1); string byte lengths
 * and collection counts are big-endian ints. Only nullable strings accept length -1.
 * The frame bounds wire bytes separately. These methods do not own the streams.
 */
final class SnapshotIO {
    // Allow large documentation fields but bound per-string decode scratch space to a few MiB.
    static final int MAX_STRING_BYTES = 1024 * 1024;
    // Bound a single collection's preallocation and the total possible element allocations,
    // including collections of small records that would barely count towards frame bytes.
    // These provisional limits must be checked against real HBK data.
    static final int MAX_COLLECTION_SIZE = 65_536;
    static final int MAX_TOTAL_ELEMENTS = 1_000_000;

    private SnapshotIO() {
    }

    static boolean readFlag(DataInput input) throws IOException {
        return switch (input.readUnsignedByte()) {
            case 0 -> false;
            case 1 -> true;
            default -> throw new IOException("Invalid snapshot flag");
        };
    }

    static void writeFlag(DataOutput output, boolean value) throws IOException {
        output.writeByte(value ? 1 : 0);
    }

    static String readString(DataInput input) throws IOException {
        return readStringBytes(input, input.readInt());
    }

    static String readNullableString(DataInput input) throws IOException {
        var length = input.readInt();
        return length == -1 ? null : readStringBytes(input, length);
    }

    static void writeString(DataOutput output, String value) throws IOException {
        if (value == null) {
            throw new IOException("Required snapshot string is null");
        }
        var length = utf8Length(value);
        output.writeInt(length);
        output.write(value.getBytes(StandardCharsets.UTF_8));
    }

    static void writeNullableString(DataOutput output, String value) throws IOException {
        if (value == null) {
            output.writeInt(-1);
        } else {
            writeString(output, value);
        }
    }

    static int readCount(DataInput input, ElementBudget budget) throws IOException {
        var count = input.readInt();
        budget.reserve(count);
        return count;
    }

    static void writeCount(DataOutput output, int count, ElementBudget budget) throws IOException {
        budget.reserve(count);
        output.writeInt(count);
    }

    private static String readStringBytes(DataInput input, int length) throws IOException {
        if (length < 0 || length > MAX_STRING_BYTES) {
            throw invalidStringLength(length);
        }
        if (length == 0) {
            return "";
        }
        var bytes = new byte[length];
        input.readFully(bytes);
        return StandardCharsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
            .decode(ByteBuffer.wrap(bytes))
            .toString();
    }

    // Before the encoder allocates or replaces malformed UTF-16, count and validate its input.
    private static int utf8Length(String value) throws IOException {
        if (value.length() > MAX_STRING_BYTES) {
            throw invalidStringLength(value.length());
        }
        var length = 0;
        for (int i = 0; i < value.length(); i++) {
            var ch = value.charAt(i);
            if (ch < 0x80) {
                length++;
            } else if (ch < 0x800) {
                length += 2;
            } else if (Character.isHighSurrogate(ch)) {
                if (++i == value.length() || !Character.isLowSurrogate(value.charAt(i))) {
                    throw new IOException("Invalid UTF-16 in snapshot string");
                }
                length += 4;
            } else if (Character.isLowSurrogate(ch)) {
                throw new IOException("Invalid UTF-16 in snapshot string");
            } else {
                length += 3;
            }
            if (length > MAX_STRING_BYTES) {
                throw invalidStringLength(length);
            }
        }
        return length;
    }

    private static IOException invalidStringLength(int length) {
        return new IOException("Invalid snapshot string length: " + length);
    }

    /** Use one budget for all collection counts (including nested counts) in each payload traversal. */
    static final class ElementBudget {
        private int remaining = MAX_TOTAL_ELEMENTS;

        private void reserve(int count) throws IOException {
            if (count < 0 || count > MAX_COLLECTION_SIZE) {
                throw new IOException("Invalid snapshot collection size: " + count);
            }
            if (count > remaining) {
                throw new IOException("Snapshot element budget exceeded");
            }
            remaining -= count;
        }
    }
}
