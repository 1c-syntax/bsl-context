package com.github._1c_syntax.bsl.context;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.FilterInputStream;
import java.io.FilterOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.zip.CRC32C;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SnapshotFrameTest {
    private static final String KEY = "0123456789abcdef".repeat(4);
    private static final int HEADER_BYTES = 44;
    private static final int FOOTER_BYTES = 4;

    @Test
    void roundTripsTypedPayloadAndChecksWireFormat() throws IOException {
        var frame = frame(data -> {
            data.writeInt(7);
            data.writeUTF("context");
            data.writeBoolean(true);
        });
        var wire = ByteBuffer.wrap(frame);
        var magic = new byte[8];
        wire.get(magic);
        assertThat(new String(magic, StandardCharsets.US_ASCII)).isEqualTo("BSLCSNAP");
        assertThat(wire.getInt()).isEqualTo(HbkFingerprint.FORMAT_VERSION);
        var key = new byte[32];
        wire.get(key);
        assertThat(HexFormat.of().formatHex(key)).isEqualTo(KEY);
        var crc = new CRC32C();
        crc.update(frame, 0, frame.length - FOOTER_BYTES);
        assertThat(wire.getInt(frame.length - FOOTER_BYTES)).isEqualTo((int) crc.getValue());

        var result = read(frame, data -> data.readInt() + ":" + data.readUTF() + ":" + data.readBoolean());
        assertThat(result).isEqualTo("7:context:true");
    }

    @Test
    void acceptsEmptyPayloadAtTheExactLimitAndLeavesStreamsOpen() throws IOException {
        var limit = HEADER_BYTES + FOOTER_BYTES;
        var bytes = new ByteArrayOutputStream();
        class Destination extends FilterOutputStream {
            boolean flushed;

            Destination() {
                super(bytes);
            }

            @Override
            public void flush() throws IOException {
                flushed = true;
                super.flush();
            }

            @Override
            public void close() {
                throw new AssertionError("Closed caller's output");
            }
        }
        var destination = new Destination();
        SnapshotFrame.write(destination, KEY, limit, data -> {});
        assertThat(destination.flushed).isTrue();
        assertThat(bytes.size()).isEqualTo(limit);

        var source = new ByteArrayInputStream(bytes.toByteArray()) {
            @Override
            public void close() {
                throw new AssertionError("Closed caller's input");
            }
        };
        var result = SnapshotFrame.read(source, KEY, limit, data -> "empty");
        assertThat(result).isEqualTo("empty");
    }

    @Test
    void streamsAcrossBufferBoundaries() throws IOException {
        var payload = new byte[20_000];
        for (int i = 0; i < payload.length; i++) {
            payload[i] = (byte) i;
        }
        var destination = new ByteArrayOutputStream();
        SnapshotFrame.write(destination, KEY, data -> {
            data.write(payload);
            assertThat(destination.size()).isGreaterThan(0);
        });
        var source = new ByteArrayInputStream(destination.toByteArray()) {
            @Override
            public synchronized int read(byte[] bytes, int offset, int length) {
                return super.read(bytes, offset, Math.min(7, length));
            }
        };
        var actual = SnapshotFrame.read(source, KEY, data -> {
            var value = new byte[payload.length];
            data.readFully(value);
            return value;
        });
        assertThat(actual).containsExactly(payload);
    }

    @Test
    void rejectsWrongMagicVersionAndKeyBeforeCallingReader() throws IOException {
        var original = frame(data -> data.writeInt(7));
        for (int index : new int[]{0, 11, 12}) {
            var damaged = original.clone();
            damaged[index] ^= 1;
            assertThatThrownBy(() -> read(damaged, data -> {
                throw new AssertionError("Called reader with invalid header");
            })).as("header byte %s", index).isInstanceOf(IOException.class);
        }
        assertThatThrownBy(() -> SnapshotFrame.read(new ByteArrayInputStream(original), "00".repeat(32), data -> {
            throw new AssertionError("Called reader with wrong expected fingerprint");
        })).isInstanceOf(IOException.class).hasMessageContaining("fingerprint mismatch");
    }

    @Test
    void rejectsInvalidHexFingerprintOnReadAndWrite() {
        for (var key : new String[]{null, "00", "zz".repeat(32)}) {
            var destination = new ByteArrayOutputStream();
            assertThatThrownBy(() -> SnapshotFrame.write(destination, key, data -> {}))
                .isInstanceOf(IOException.class);
            assertThat(destination.size()).isZero();
            assertThatThrownBy(() -> SnapshotFrame.read(new ByteArrayInputStream(new byte[0]), key, data -> 0))
                .isInstanceOf(IOException.class).hasMessageContaining("fingerprint");
        }
    }

    @Test
    void rejectsPayloadAndFooterCorruptionIncludingSkippedPayloadBytes() throws IOException {
        var original = frame(data -> data.writeInt(7));
        SnapshotFrame.PayloadReader<Integer> skipPayload = data -> data.skipBytes(Integer.BYTES);
        var skipped = read(original, skipPayload);
        assertThat(skipped).isEqualTo(Integer.BYTES);
        for (int index : new int[]{HEADER_BYTES, original.length - 1}) {
            var damaged = original.clone();
            damaged[index] ^= 1;
            assertThatThrownBy(() -> read(damaged, skipPayload))
                .isInstanceOf(IOException.class).hasMessageContaining("checksum mismatch");
        }
    }

    @Test
    void rejectsEveryTruncationAndTrailingData() throws IOException {
        var original = frame(data -> data.writeInt(7));
        for (int length = 0; length < original.length; length++) {
            var truncated = Arrays.copyOf(original, length);
            assertThatThrownBy(() -> read(truncated, data -> data.readInt()))
                .as("prefix of length %s", length).isInstanceOf(IOException.class);
        }
        var withTail = Arrays.copyOf(original, original.length + 1);
        assertThatThrownBy(() -> read(withTail, data -> data.readInt()))
            .isInstanceOf(IOException.class).hasMessageContaining("Trailing data");
        assertThatThrownBy(() -> read(original, data -> 0))
            .isInstanceOf(IOException.class).hasMessageContaining("checksum mismatch");
    }

    @Test
    void countsHeaderPayloadAndFooterAgainstBothLimits() throws IOException {
        SnapshotFrame.PayloadWriter writer = data -> data.writeInt(7);
        var original = frame(writer);
        var limit = original.length;
        var destination = new ByteArrayOutputStream();
        SnapshotFrame.write(destination, KEY, limit, writer);
        assertThat(destination.toByteArray()).containsExactly(original);
        var value = SnapshotFrame.read(new ByteArrayInputStream(original), KEY, limit, data -> data.readInt());
        assertThat(value).isEqualTo(7);

        assertThatThrownBy(() -> SnapshotFrame.write(new ByteArrayOutputStream(), KEY, limit - 1, writer))
            .isInstanceOf(IOException.class).hasMessageContaining("size limit");
        var source = new ByteArrayInputStream(original);
        assertThatThrownBy(() -> SnapshotFrame.read(source, KEY, limit - 1, data -> data.readInt()))
            .isInstanceOf(IOException.class);
        assertThat(source.available()).isEqualTo(1);

        var oversized = new ByteArrayInputStream(Arrays.copyOf(original, limit + 2));
        assertThatThrownBy(() -> SnapshotFrame.read(oversized, KEY, limit, data -> data.readInt()))
            .isInstanceOf(IOException.class).hasMessageContaining("size limit");
        assertThat(oversized.available()).isEqualTo(1);
    }

    @Test
    void propagatesSourceAndDestinationErrorsWithoutClosing() throws IOException {
        var failure = new IOException("injected I/O failure");
        var original = frame(data -> {});
        var source = new FilterInputStream(new ByteArrayInputStream(original)) {
            @Override
            public int read() throws IOException {
                throw failure;
            }

            @Override
            public void close() {
                throw new AssertionError("Closed caller's input");
            }
        };
        assertThatThrownBy(() -> SnapshotFrame.read(source, KEY, original.length, data -> 0)).isSameAs(failure);

        var unreadable = new InputStream() {
            @Override
            public int read() throws IOException {
                throw failure;
            }
        };
        assertThatThrownBy(() -> SnapshotFrame.read(unreadable, KEY, data -> 0)).isSameAs(failure);

        var unwritable = new OutputStream() {
            @Override
            public void write(int value) throws IOException {
                throw failure;
            }

            @Override
            public void close() {
                throw new AssertionError("Closed caller's output");
            }
        };
        assertThatThrownBy(() -> SnapshotFrame.write(unwritable, KEY, data -> {})).isSameAs(failure);

        var unflushable = new FilterOutputStream(new ByteArrayOutputStream()) {
            @Override
            public void flush() throws IOException {
                throw failure;
            }

            @Override
            public void close() {
                throw new AssertionError("Closed caller's output");
            }
        };
        assertThatThrownBy(() -> SnapshotFrame.write(unflushable, KEY, data -> {})).isSameAs(failure);
    }

    @Test
    void propagatesCodecErrors() throws IOException {
        var failure = new IOException("injected codec failure");
        var original = frame(data -> {});
        assertThatThrownBy(() -> read(original, data -> {
            throw failure;
        })).isSameAs(failure);
        assertThatThrownBy(() -> frame(data -> {
            throw failure;
        })).isSameAs(failure);
    }

    private static byte[] frame(SnapshotFrame.PayloadWriter writer) throws IOException {
        var destination = new ByteArrayOutputStream();
        SnapshotFrame.write(destination, KEY, writer);
        return destination.toByteArray();
    }

    private static <T> T read(byte[] bytes, SnapshotFrame.PayloadReader<T> reader) throws IOException {
        return SnapshotFrame.read(new ByteArrayInputStream(bytes), KEY, reader);
    }
}
