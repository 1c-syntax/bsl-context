package com.github._1c_syntax.bsl.context;

import com.github._1c_syntax.bsl.context.api.ContextName;
import com.github._1c_syntax.bsl.context.api.ContextProvider;
import com.github._1c_syntax.bsl.context.api.QueryContextProvider;
import com.github._1c_syntax.bsl.context.api.QueryElementCategory;
import com.github._1c_syntax.bsl.context.platform.PlatformGlobalContext;
import com.github._1c_syntax.bsl.context.platform.PlatformQueryElement;
import com.github._1c_syntax.bsl.context.platform.PlatformQueryTable;
import com.github._1c_syntax.bsl.context.platform.primitive.AnyRefType;
import com.github._1c_syntax.bsl.context.platform.primitive.ArbitraryType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

class PlatformContextGrabberTest {

    // Синтетическое оглавление в формате справки (с BOM, как в настоящем HBK): одна страница.
    private static final String TOC = "﻿{1,\r\n"
        + "{1,0,0,{0,0,{1,0,{\"ru\",\"Глобальный контекст\"},{\"en\",\"Global context\"}},\"Global context.html\"}}}";

    @TempDir
    Path tempDir;

    @Test
    void tableOfContentTempFileIsDeletedAfterReading() throws IOException {
        // given
        var before = packBlockTempFiles();

        // when
        var tree = PlatformContextGrabber.getTreeSyntaxHelper(packBlock(TOC));

        // then
        assertThat(tree.getPages()).hasSize(1);
        assertThat(tree.getPages().get(0).title().ru()).isEqualTo("Глобальный контекст");
        assertThat(packBlockTempFiles()).isSubsetOf(before);
    }

    @Test
    void linksSingleSideAndKeepsGlobalContextInExtractedData() throws IOException {
        var ru = extractFixtureSide("Описание");
        var global = ru.contexts().getLast();
        assertThat(global).isInstanceOf(PlatformGlobalContext.class);
        assertThat(ru.contexts().get(0)).isInstanceOf(ArbitraryType.class);
        assertThat(ru.contexts().get(1)).isInstanceOf(AnyRefType.class);

        var grabber = new PlatformContextGrabber(null, null);
        grabber.link(new PlatformContextGrabber.PrelinkData(ru, null, List.of()));

        assertThat(grabber.getProvider().getGlobalContext()).isSameAs(global);
        assertThat(grabber.getProvider().getContexts()).containsExactly(ru.contexts().get(0), ru.contexts().get(1));
        assertThat(ru.contexts().getLast()).isSameAs(global);
        assertThat(grabber.getQueryProvider().getTables()).singleElement()
            .satisfies(table -> assertThat(table.descriptionEn()).isEmpty());
    }

    @Test
    void linksBothSidesAndMergesEnglishQueryTableIntoRussianResult() throws IOException {
        var ru = extractFixtureSide("Описание");
        var en = extractFixtureSide("English description");
        var grabber = new PlatformContextGrabber(null, null);

        grabber.link(new PlatformContextGrabber.PrelinkData(ru, en, List.of()));

        assertThat(grabber.getProvider().getGlobalContext()).isSameAs(ru.contexts().getLast());
        assertThat(grabber.getQueryProvider().getTables()).singleElement().satisfies(table -> {
            assertThat(table).isSameAs(ru.queryTables().getFirst());
            assertThat(table.description()).isEqualTo("Описание");
            assertThat(table.descriptionEn()).isEqualTo("English description");
        });
    }

    @Test
    void roundTripsAutomaticMonoAndBilingualSnapshotsWithoutHbkOnRead() throws IOException {
        var path = writeHbk("shcntx_ru.hbk");
        writeHbk("shquery_ru.hbk");
        for (boolean bilingual : List.of(false, true)) {
            if (bilingual) {
                writeHbk("shcntx_root.hbk");
            }
            var cold = new SnapshotGrabber(path);
            var oldCold = cold.seedProviders();
            var key = cold.snapshotFingerprint();
            assertThat(key).matches("[0-9a-f]{64}");
            oldCold.assertUnchanged(cold);
            cold.assertCalls(0, 0);

            var output = new SnapshotOutput(cold);
            assertThat(cold.parseAndWriteSnapshot(output, key.toUpperCase(Locale.ROOT))).isEmpty();
            oldCold.assertReplaced(cold);
            cold.assertLinkedExtract();
            assertThat(output.flushes).isEqualTo(1);
            assertThat(output.closed).isFalse();
            assertSnapshotProviders(cold, bilingual);

            var warm = new SnapshotGrabber(tempDir.resolve("absent/shcntx_ru.hbk"));
            var oldWarm = warm.seedProviders();
            var input = new SnapshotInput(output.bytes.toByteArray());
            warm.beforeLink = () -> assertThat(input.atEof).isTrue();
            warm.readSnapshot(input, key.toUpperCase(Locale.ROOT));
            warm.assertCalls(0, 1);
            oldWarm.assertReplaced(warm);
            assertThat(input.closed).isFalse();
            assertThat(warm.getProvider().getGlobalContext()).isNotSameAs(cold.getProvider().getGlobalContext());
            assertSnapshotProviders(warm, bilingual);
        }
    }

    @Test
    void rejectsStaleKeyBeforeExtractionAfterSameLengthChangeOrNewSibling() throws IOException {
        var path = writeHbk("shcntx_ru.hbk");
        var grabber = new SnapshotGrabber(path);
        var old = grabber.seedProviders();
        var originalKey = grabber.snapshotFingerprint();
        Files.write(path, new byte[]{3, 2, 1});
        assertRejectedWrite(grabber, old, originalKey, 0, "does not match");

        var newKey = grabber.snapshotFingerprint();
        writeHbk("shcntx_root.hbk");
        assertRejectedWrite(grabber, old, newKey, 0, "does not match");
    }

    @Test
    void rejectsSameLengthChangeEnAdditionAndQueryRemovalDuringExtraction() throws IOException {
        var path = writeHbk("shcntx_ru.hbk");
        var query = writeHbk("shquery_ru.hbk");
        List<DuringExtract> changes = List.of(
            () -> Files.write(path, new byte[]{3, 2, 1}),
            () -> writeHbk("shcntx_root.hbk"),
            () -> Files.delete(query)
        );
        for (var change : changes) {
            var grabber = new SnapshotGrabber(path);
            var old = grabber.seedProviders();
            var key = grabber.snapshotFingerprint();
            grabber.duringExtract = change;
            assertRejectedWrite(grabber, old, key, 1, "changed during snapshot extraction");
        }
    }

    @Test
    void validatesArgumentsBeforeTouchingHbk() throws IOException {
        var grabber = new SnapshotGrabber(tempDir.resolve("missing.hbk"));
        var old = grabber.seedProviders();
        assertThat(assertThrows(IOException.class, () -> grabber.parseAndWriteSnapshot(null, "0".repeat(64))))
            .hasMessageContaining("output stream");
        assertRejectedWrite(grabber, old, null, 0, "64-digit");
        assertRejectedWrite(grabber, old, "0".repeat(63), 0, "64-digit");
        assertRejectedWrite(grabber, old, "0".repeat(63) + "ａ", 0, "Invalid hexadecimal");
        assertThat(assertThrows(IOException.class, () -> grabber.readSnapshot(null, "0".repeat(64))))
            .hasMessageContaining("input stream");
    }

    @Test
    void preservesProvidersAndOutputOnExtractionFailure() throws IOException {
        var grabber = new SnapshotGrabber(writeHbk("shcntx_ru.hbk"));
        var old = grabber.seedProviders();
        var output = new SnapshotOutput(grabber);
        var key = grabber.snapshotFingerprint();
        var failure = new IllegalArgumentException("parse failed");
        grabber.duringExtract = () -> { throw failure; };

        assertThat(assertThrows(IOException.class, () -> grabber.parseAndWriteSnapshot(output, key)))
            .hasCauseReference(failure);
        grabber.assertCalls(1, 0);
        output.assertUntouched();
        old.assertUnchanged(grabber);
    }

    @Test
    void linksOriginalExtractOnceOnWriteOrFlushFailureAndReturnsOriginalException() throws IOException {
        var path = writeHbk("shcntx_ru.hbk");
        writeHbk("shcntx_root.hbk");
        writeHbk("shquery_ru.hbk");
        for (boolean failOnFlush : List.of(false, true)) {
            var grabber = new SnapshotGrabber(path);
            var old = grabber.seedProviders();
            var output = new SnapshotOutput(grabber);
            var failure = new IOException("stream failed");
            if (failOnFlush) {
                output.flushFailure = failure;
            } else {
                output.writeFailure = failure;
            }

            var result = grabber.parseAndWriteSnapshot(output, grabber.snapshotFingerprint());
            assertThat(result.orElseThrow()).isSameAs(failure);
            grabber.assertLinkedExtract();
            old.assertReplaced(grabber);
            assertSnapshotProviders(grabber, true);
            assertThat(output.flushes).isEqualTo(failOnFlush ? 1 : 0);
            assertThat(output.closed).isFalse();
        }
    }

    @Test
    void linksOriginalExtractOnSerializationIOException() throws IOException {
        var grabber = new SnapshotGrabber(writeHbk("shcntx_ru.hbk"));
        var old = grabber.seedProviders();
        var output = new SnapshotOutput(grabber);
        grabber.ruDescription = "Invalid UTF-16: \uD800";

        var result = grabber.parseAndWriteSnapshot(output, grabber.snapshotFingerprint());
        assertThat(result.orElseThrow()).hasMessageContaining("Invalid UTF-16");
        grabber.assertLinkedExtract();
        old.assertReplaced(grabber);
        assertThat(output.flushes).isZero();
        assertThat(output.closed).isFalse();
    }

    @Test
    void rejectsChecksumTailTruncationAndWrongKeyBeforeLink() throws IOException {
        var cold = new SnapshotGrabber(writeHbk("shcntx_ru.hbk"));
        var output = new SnapshotOutput(cold);
        var key = cold.snapshotFingerprint();
        assertThat(cold.parseAndWriteSnapshot(output, key)).isEmpty();
        var frame = output.bytes.toByteArray();
        var checksumError = frame.clone();
        checksumError[checksumError.length - 1] ^= 1;
        var warm = new SnapshotGrabber(null);
        var old = warm.seedProviders();
        assertRejectedRead(warm, old, checksumError, key, "checksum mismatch");
        assertRejectedRead(warm, old, Arrays.copyOf(frame, frame.length + 1), key, "Trailing data");
        assertRejectedRead(warm, old, Arrays.copyOf(frame, frame.length - 1), key, null);
        var wrongKey = (key.startsWith("0") ? "1" : "0") + key.substring(1);
        assertRejectedRead(warm, old, frame, wrongKey, "fingerprint mismatch");
    }

    @Test
    void linkFailureKeepsOldPairAndTakesPrecedenceOverFlushFailure() throws IOException {
        var path = writeHbk("shcntx_ru.hbk");
        var linkFailure = new IllegalStateException("link failed");
        for (boolean failOnFlush : List.of(false, true)) {
            var cold = new SnapshotGrabber(path);
            var old = cold.seedProviders();
            cold.linkFailure = linkFailure;
            var output = new SnapshotOutput(cold);
            if (failOnFlush) {
                output.flushFailure = new IOException("flush failed");
            }
            var key = cold.snapshotFingerprint();

            var error = assertThrows(IOException.class, () -> cold.parseAndWriteSnapshot(output, key));
            assertThat(error).hasCauseReference(linkFailure);
            if (failOnFlush) {
                assertThat(error.getSuppressed()).containsExactly(output.flushFailure);
            } else {
                assertThat(error.getSuppressed()).isEmpty();
            }
            cold.assertCalls(1, 1);
            old.assertUnchanged(cold);
            assertThat(output.flushes).isEqualTo(1);
            assertThat(output.closed).isFalse();

            // Intentionally reuse the complete fixture despite the cold failure to test the read path.
            if (!failOnFlush) {
                var warm = new SnapshotGrabber(null);
                var oldWarm = warm.seedProviders();
                warm.linkFailure = linkFailure;
                var input = new SnapshotInput(output.bytes.toByteArray());
                warm.beforeLink = () -> assertThat(input.atEof).isTrue();
                assertThat(assertThrows(IOException.class, () -> warm.readSnapshot(input, key)))
                    .hasCauseReference(linkFailure);
                warm.assertCalls(0, 1);
                oldWarm.assertUnchanged(warm);
                assertThat(input.closed).isFalse();
            }
        }
    }

    private Path writeHbk(String name) throws IOException {
        return Files.write(tempDir.resolve(name), new byte[]{1, 2, 3});
    }

    private static void assertRejectedWrite(SnapshotGrabber grabber, ProviderPair old, String key,
                                            int extracts, String message) {
        var output = new SnapshotOutput(grabber);
        assertThat(assertThrows(IOException.class, () -> grabber.parseAndWriteSnapshot(output, key)))
            .hasMessageContaining(message);
        grabber.assertCalls(extracts, 0);
        output.assertUntouched();
        old.assertUnchanged(grabber);
    }

    private static void assertRejectedRead(SnapshotGrabber grabber, ProviderPair old, byte[] bytes,
                                           String key, String message) {
        var input = new SnapshotInput(bytes);
        var error = assertThrows(IOException.class, () -> grabber.readSnapshot(input, key));
        if (message != null) {
            assertThat(error).hasMessageContaining(message);
        }
        grabber.assertCalls(0, 0);
        assertThat(input.closed).isFalse();
        old.assertUnchanged(grabber);
    }

    private static void assertSnapshotProviders(SnapshotGrabber grabber, boolean bilingual) {
        assertThat(grabber.getProvider().getGlobalContext()).isInstanceOf(PlatformGlobalContext.class);
        assertThat(grabber.getProvider().getContexts()).hasSize(2);
        assertThat(grabber.getQueryProvider().getTableByName("Table")).hasValueSatisfying(table -> {
            assertThat(table.description()).isEqualTo("Описание");
            assertThat(table.descriptionEn()).isEqualTo(bilingual ? "English description" : "");
        });
        assertThat(grabber.getQueryProvider().getElementByName("SELECT")).hasValueSatisfying(element ->
            assertThat(element.category()).isEqualTo(QueryElementCategory.SECTION));
    }

    @FunctionalInterface
    private interface DuringExtract {
        void run() throws IOException;
    }

    private static final class SnapshotGrabber extends PlatformContextGrabber {
        private int extracts;
        private int links;
        private PrelinkData extracted;
        private PrelinkData linked;
        private String ruDescription = "Описание";
        private DuringExtract duringExtract = () -> {};
        private Runnable beforeLink = () -> {};
        private RuntimeException linkFailure;

        SnapshotGrabber(Path path) {
            super(path, null);
        }

        ProviderPair seedProviders() throws IOException {
            super.link(new PrelinkData(extractFixtureSide("Прежнее описание"), null, List.of()));
            return new ProviderPair(getProvider(), getQueryProvider());
        }

        @Override
        PrelinkData extractAuto(HbkInputs inputs) throws IOException {
            extracts++;
            var elements = inputs.shqueryRu() == null ? List.<PlatformQueryElement>of() : List.of(
                PlatformQueryElement.builder().name(new ContextName("ВЫБРАТЬ", "SELECT"))
                    .category(QueryElementCategory.SECTION).build());
            extracted = new PrelinkData(extractFixtureSide(ruDescription),
                inputs.shcntxEn() == null ? null : extractFixtureSide("English description"), List.copyOf(elements));
            duringExtract.run();
            return extracted;
        }

        @Override
        void link(PrelinkData data) {
            links++;
            linked = data;
            beforeLink.run();
            if (linkFailure != null) {
                throw linkFailure;
            }
            super.link(data);
        }

        void assertCalls(int expectedExtracts, int expectedLinks) {
            assertThat(extracts).isEqualTo(expectedExtracts);
            assertThat(links).isEqualTo(expectedLinks);
        }

        void assertLinkedExtract() {
            assertCalls(1, 1);
            assertThat(linked).isSameAs(extracted);
            assertThat(getProvider().getGlobalContext()).isSameAs(extracted.ru().contexts().getLast());
            assertThat(getQueryProvider().getTables().getFirst()).isSameAs(extracted.ru().queryTables().getFirst());
        }
    }

    private record ProviderPair(ContextProvider context, QueryContextProvider query) {
        void assertUnchanged(PlatformContextGrabber grabber) {
            assertThat(grabber.getProvider()).isSameAs(context);
            assertThat(grabber.getQueryProvider()).isSameAs(query);
        }

        void assertReplaced(PlatformContextGrabber grabber) {
            assertThat(grabber.getProvider()).isNotSameAs(context);
            assertThat(grabber.getQueryProvider()).isNotSameAs(query);
        }
    }

    private static final class SnapshotInput extends ByteArrayInputStream {
        private boolean atEof;
        private boolean closed;

        SnapshotInput(byte[] bytes) {
            super(bytes);
        }

        @Override
        public int read(byte[] destination, int offset, int length) {
            return observeEof(super.read(destination, offset, length));
        }

        @Override
        public int read() {
            return observeEof(super.read());
        }

        private int observeEof(int count) {
            atEof |= count == -1;
            return count;
        }

        @Override
        public void close() {
            closed = true;
        }
    }

    private static final class SnapshotOutput extends OutputStream {
        private final SnapshotGrabber grabber;
        private final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        private IOException writeFailure;
        private IOException flushFailure;
        private int flushes;
        private boolean closed;

        SnapshotOutput(SnapshotGrabber grabber) {
            this.grabber = grabber;
        }

        @Override
        public void write(int value) throws IOException {
            assertThat(grabber.links).isZero();
            if (writeFailure != null) {
                throw writeFailure;
            }
            bytes.write(value);
        }

        @Override
        public void flush() throws IOException {
            assertThat(grabber.links).isZero();
            flushes++;
            if (flushFailure != null) {
                throw flushFailure;
            }
        }

        @Override
        public void close() {
            closed = true;
        }

        void assertUntouched() {
            assertThat(bytes.size()).isZero();
            assertThat(flushes).isZero();
            assertThat(closed).isFalse();
        }
    }

    private static PlatformContextGrabber.ParsedSide extractFixtureSide(String tableDescription) throws IOException {
        var side = PlatformContextGrabber.extractSide(Map.of(
            "PackBlock", packBlock(TOC),
            "FileStorage", zipEntry("Global context.html", "<html></html>")
        ), List.of());
        var table = PlatformQueryTable.builder()
            .name(new ContextName("Таблица", "Table"))
            .pagePath("tables/table.html")
            .description(tableDescription)
            .build();
        return new PlatformContextGrabber.ParsedSide(side.contexts(), List.of(table));
    }

    private static byte[] packBlock(String toc) throws IOException {
        return zipEntry("PackBlock", toc);
    }

    private static byte[] zipEntry(String name, String content) throws IOException {
        var bytes = new ByteArrayOutputStream();
        try (var zip = new ZipOutputStream(bytes)) {
            zip.putNextEntry(new ZipEntry(name));
            zip.write(content.getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
        }
        return bytes.toByteArray();
    }

    private static Set<Path> packBlockTempFiles() throws IOException {
        try (var files = Files.list(Path.of(System.getProperty("java.io.tmpdir")))) {
            return files
                .filter(path -> path.getFileName().toString().startsWith("packBlock"))
                .collect(Collectors.toSet());
        }
    }
}
