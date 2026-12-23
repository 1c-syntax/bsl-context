package com.github._1c_syntax.bsl.context.platform;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SnapshotIOTest {
    @Test
    void roundTripsStrictPrimitivesWithoutClosingStreams() throws IOException {
        var text = "Снимок\u0000漢\uD83D\uDE80";
        var longText = "Д".repeat(40_000); // 80,000 UTF-8 bytes
        var bytes = new ByteArrayOutputStream();
        var output = new DataOutputStream(bytes) {
            @Override
            public void close() {
                throw new AssertionError("Closed caller's output");
            }
        };
        SnapshotIO.writeString(output, text);
        SnapshotIO.writeString(output, longText);
        SnapshotIO.writeNullableString(output, "");
        SnapshotIO.writeNullableString(output, null);
        SnapshotIO.writeNullableString(output, text);
        SnapshotIO.writeFlag(output, false);
        SnapshotIO.writeFlag(output, true);
        SnapshotIO.writeCount(output, 0, new SnapshotIO.ElementBudget());

        var wire = ByteBuffer.wrap(bytes.toByteArray());
        var utf8 = text.getBytes(StandardCharsets.UTF_8);
        assertThat(wire.getInt()).isEqualTo(utf8.length);
        var encoded = new byte[utf8.length];
        wire.get(encoded);
        assertThat(encoded).containsExactly(utf8);
        assertThat(wire.getInt()).isEqualTo(80_000);
        assertThat(wire.getInt(wire.position() + 80_000)).isZero();
        assertThat(wire.getInt(wire.position() + 80_000 + Integer.BYTES)).isEqualTo(-1);

        var input = new DataInputStream(new ByteArrayInputStream(bytes.toByteArray())) {
            @Override
            public void close() {
                throw new AssertionError("Closed caller's input");
            }
        };
        assertThat(SnapshotIO.readString(input)).isEqualTo(text);
        assertThat(SnapshotIO.readString(input)).isEqualTo(longText);
        assertThat(SnapshotIO.readNullableString(input)).isEmpty();
        assertThat(SnapshotIO.readNullableString(input)).isNull();
        assertThat(SnapshotIO.readNullableString(input)).isEqualTo(text);
        assertThat(SnapshotIO.readFlag(input)).isFalse();
        assertThat(SnapshotIO.readFlag(input)).isTrue();
        assertThat(SnapshotIO.readCount(input, new SnapshotIO.ElementBudget())).isZero();
        assertThat(input.read()).isEqualTo(-1);
    }

    @Test
    void rejectsMalformedUtf8AndTruncatedStrings() {
        for (var invalid : new byte[][]{
            {(byte) 0x80},                                // stray continuation
            {(byte) 0xc0, (byte) 0x80},                   // overlong NUL
            {(byte) 0xed, (byte) 0xa0, (byte) 0x80},       // encoded surrogate
            {(byte) 0xe2, (byte) 0x82}                     // incomplete sequence at declared end
        }) {
            assertThatThrownBy(() -> SnapshotIO.readString(input(invalid.length, invalid)))
                .isInstanceOf(CharacterCodingException.class);
        }
        assertThatThrownBy(() -> SnapshotIO.readString(input(2, new byte[]{'a'})))
            .isInstanceOf(EOFException.class);
    }

    @Test
    void rejectsMalformedUtf16AndRequiredNullBeforeWriting() {
        var bytes = new ByteArrayOutputStream();
        var output = new DataOutputStream(bytes);
        for (var invalid : new String[]{"\uD800", "\uDC00", "\uD800x"}) {
            assertThatThrownBy(() -> SnapshotIO.writeString(output, invalid))
                .isInstanceOf(IOException.class).hasMessageContaining("UTF-16");
        }
        assertThatThrownBy(() -> SnapshotIO.writeString(output, null)).isInstanceOf(IOException.class);
        assertThat(bytes.size()).isZero();
    }

    @Test
    void rejectsNonCanonicalFlagsAndWritesOnlyZeroOrOne() throws IOException {
        for (var invalid : new int[]{2, 127, 128, 255}) {
            var input = new DataInputStream(new ByteArrayInputStream(new byte[]{(byte) invalid}));
            assertThatThrownBy(() -> SnapshotIO.readFlag(input))
                .isInstanceOf(IOException.class).hasMessageContaining("flag");
        }
        var bytes = new ByteArrayOutputStream();
        var output = new DataOutputStream(bytes);
        SnapshotIO.writeFlag(output, false);
        SnapshotIO.writeFlag(output, true);
        assertThat(bytes.toByteArray()).containsExactly((byte) 0, (byte) 1);
    }

    @Test
    void rejectsInvalidStringLengthsBeforeReadingBody() {
        for (var invalid : new int[]{-2, Integer.MIN_VALUE, SnapshotIO.MAX_STRING_BYTES + 1, Integer.MAX_VALUE}) {
            assertThatThrownBy(() -> SnapshotIO.readNullableString(input(invalid, new byte[0])))
                .isInstanceOf(IOException.class).hasMessageContaining("string length");
        }
        assertThatThrownBy(() -> SnapshotIO.readString(input(-1, new byte[0])))
            .isInstanceOf(IOException.class).hasMessageContaining("string length");
    }

    @Test
    void enforcesStringLimitInUtf8BytesInBothDirections() throws IOException {
        var atLimit = "Д".repeat(SnapshotIO.MAX_STRING_BYTES / 2);
        var bytes = new ByteArrayOutputStream();
        var output = new DataOutputStream(bytes);
        SnapshotIO.writeString(output, atLimit);
        assertThat(bytes.size()).isEqualTo(Integer.BYTES + SnapshotIO.MAX_STRING_BYTES);
        var input = new DataInputStream(new ByteArrayInputStream(bytes.toByteArray()));
        assertThat(SnapshotIO.readString(input)).isEqualTo(atLimit);
        assertThatThrownBy(() -> SnapshotIO.writeString(output, atLimit + "a"))
            .isInstanceOf(IOException.class).hasMessageContaining("string length");
        assertThat(bytes.size()).isEqualTo(Integer.BYTES + SnapshotIO.MAX_STRING_BYTES);
    }

    @Test
    void rejectsInvalidCountsInBothDirections() {
        var bytes = new ByteArrayOutputStream();
        var output = new DataOutputStream(bytes);
        var budget = new SnapshotIO.ElementBudget();
        for (var invalid : new int[]{-1, Integer.MIN_VALUE, SnapshotIO.MAX_COLLECTION_SIZE + 1, Integer.MAX_VALUE}) {
            assertThatThrownBy(() -> SnapshotIO.readCount(input(invalid, new byte[0]), budget))
                .isInstanceOf(IOException.class).hasMessageContaining("collection size");
            assertThatThrownBy(() -> SnapshotIO.writeCount(output, invalid, budget))
                .isInstanceOf(IOException.class).hasMessageContaining("collection size");
        }
        assertThat(bytes.size()).isZero();
    }

    @Test
    void enforcesAggregateElementBudgetInBothDirections() throws IOException {
        var bytes = new ByteArrayOutputStream();
        var output = new DataOutputStream(bytes);
        var writeBudget = new SnapshotIO.ElementBudget();
        var fullCounts = SnapshotIO.MAX_TOTAL_ELEMENTS / SnapshotIO.MAX_COLLECTION_SIZE;
        var remainder = SnapshotIO.MAX_TOTAL_ELEMENTS % SnapshotIO.MAX_COLLECTION_SIZE;
        for (int i = 0; i < fullCounts; i++) {
            SnapshotIO.writeCount(output, SnapshotIO.MAX_COLLECTION_SIZE, writeBudget);
        }
        SnapshotIO.writeCount(output, remainder, writeBudget);
        SnapshotIO.writeCount(output, 0, writeBudget);
        assertThatThrownBy(() -> SnapshotIO.writeCount(output, 1, writeBudget))
            .isInstanceOf(IOException.class).hasMessageContaining("element budget");
        assertThat(bytes.size()).isEqualTo((fullCounts + 2) * Integer.BYTES);

        output.writeInt(1); // Append a count the writer refused.
        var input = new DataInputStream(new ByteArrayInputStream(bytes.toByteArray()));
        var readBudget = new SnapshotIO.ElementBudget();
        for (int i = 0; i < fullCounts; i++) {
            assertThat(SnapshotIO.readCount(input, readBudget)).isEqualTo(SnapshotIO.MAX_COLLECTION_SIZE);
        }
        assertThat(SnapshotIO.readCount(input, readBudget)).isEqualTo(remainder);
        assertThat(SnapshotIO.readCount(input, readBudget)).isZero();
        assertThatThrownBy(() -> SnapshotIO.readCount(input, readBudget))
            .isInstanceOf(IOException.class).hasMessageContaining("element budget");
    }

    private static DataInputStream input(int prefix, byte[] body) {
        var wire = ByteBuffer.allocate(Integer.BYTES + body.length).putInt(prefix).put(body);
        return new DataInputStream(new ByteArrayInputStream(wire.array()));
    }
}
