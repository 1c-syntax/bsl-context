package com.github._1c_syntax.bsl.context;

import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Instant;
import java.util.List;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.DynamicTest.dynamicTest;

class HbkFingerprintTest {
    private static final List<String> HBK_FILES = List.of(
        "shcntx_ru.hbk", "shcntx_root.hbk", "shlang_ru.hbk", "shlang_root.hbk", "shquery_ru.hbk", "shquery_root.hbk");

    @Test
    void matchesControlVectorOnRepeatedReads(@TempDir Path dir) throws IOException {
        var main = Files.writeString(dir.resolve("shcntx_ru.hbk"), "abc");
        Files.write(dir.resolve("shcntx_root.hbk"), new byte[]{0, (byte) 0xff});
        Files.createFile(dir.resolve("shlang_ru.hbk"));
        Files.write(dir.resolve("shquery_ru.hbk"), new byte[]{1});
        var expected = "085e824e4d49db3414a8a976260755801d49f523473ff56c05bb1d111f3761cb";

        assertThat(HbkFingerprint.compute(HbkInputs.resolve(main))).isEqualTo(expected);
        assertThat(HbkFingerprint.compute(HbkInputs.resolve(main))).isEqualTo(expected);
    }

    @Test
    void ignoresPathsAndModificationTimes(@TempDir Path dir) throws IOException {
        var original = Files.createDirectory(dir.resolve("original"));
        var relocated = Files.createDirectory(dir.resolve("relocated"));
        var timestamp = FileTime.from(Instant.parse("2000-01-01T00:00:00Z"));
        for (var name : HBK_FILES) {
            var source = Files.writeString(original.resolve(name), name);
            var copy = Files.copy(source, relocated.resolve(name.equals("shcntx_ru.hbk") ? "main.hbk" : name));
            Files.setLastModifiedTime(copy, timestamp);
            assertThat(Files.getLastModifiedTime(copy)).isNotEqualTo(Files.getLastModifiedTime(source));
        }

        assertThat(fingerprint(relocated.resolve("main.hbk")))
            .isEqualTo(fingerprint(original.resolve("shcntx_ru.hbk")));
    }

    @Test
    void distinguishesAbsentFromEmptyAndDoesNotReselect(@TempDir Path dir) throws IOException {
        var main = Files.writeString(dir.resolve("shcntx_ru.hbk"), "main");
        var inputs = HbkInputs.resolve(main);
        var absent = HbkFingerprint.compute(inputs);
        Files.createFile(dir.resolve("shcntx_root.hbk"));

        assertThat(HbkFingerprint.compute(inputs)).isEqualTo(absent);
        assertThat(fingerprint(main)).isNotEqualTo(absent);
    }

    @Test
    void ignoresOrphanLanguageAndQueryRoots(@TempDir Path dir) throws IOException {
        var main = Files.writeString(dir.resolve("shcntx_ru.hbk"), "main");
        var withoutRoots = fingerprint(main);
        Files.writeString(dir.resolve("shlang_root.hbk"), "language");
        Files.writeString(dir.resolve("shquery_root.hbk"), "query");

        assertThat(fingerprint(main)).isEqualTo(withoutRoots);
    }

    @TestFactory
    Stream<DynamicTest> changingAnySelectedFileChangesTheFingerprint(@TempDir Path dir) {
        return HBK_FILES.stream().map(changed -> dynamicTest(changed, () -> {
            var pack = Files.createDirectory(dir.resolve(changed));
            for (var name : HBK_FILES) {
                Files.write(pack.resolve(name), new byte[20_000]);
            }
            var inputs = HbkInputs.resolve(pack.resolve("shcntx_ru.hbk"));
            var before = HbkFingerprint.compute(inputs);
            var modified = new byte[20_000];
            modified[modified.length - 1] = 1;
            Files.write(pack.resolve(changed), modified);

            assertThat(HbkFingerprint.compute(inputs)).isNotEqualTo(before);
        }));
    }

    @Test
    void distinguishesRepartitioningAcrossTheSameRoles(@TempDir Path dir) throws IOException {
        var main = Files.writeString(dir.resolve("shcntx_ru.hbk"), "ab");
        var english = Files.writeString(dir.resolve("shcntx_root.hbk"), "c");
        var before = fingerprint(main);
        Files.writeString(main, "a");
        Files.writeString(english, "bc");

        assertThat(fingerprint(main)).isNotEqualTo(before);
    }

    @Test
    void distinguishesEqualOptionalContentInDifferentRoles(@TempDir Path dir) throws IOException {
        var main = Files.writeString(dir.resolve("shcntx_ru.hbk"), "main");
        var language = Files.writeString(dir.resolve("shlang_ru.hbk"), "optional");
        var before = fingerprint(main);
        Files.move(language, dir.resolve("shquery_ru.hbk"));

        assertThat(fingerprint(main)).isNotEqualTo(before);
    }

    @Test
    void failsIfTheRequiredFileIsMissing(@TempDir Path dir) throws IOException {
        Files.createFile(dir.resolve("shcntx_root.hbk"));

        assertThatThrownBy(() -> fingerprint(dir.resolve("shcntx_ru.hbk"))).isInstanceOf(NoSuchFileException.class);
    }

    @Test
    void failsIfASelectedOptionalFileDisappears(@TempDir Path dir) throws IOException {
        var main = Files.createFile(dir.resolve("shcntx_ru.hbk"));
        var english = Files.createFile(dir.resolve("shcntx_root.hbk"));
        var inputs = HbkInputs.resolve(main);
        Files.delete(english);

        assertThatThrownBy(() -> HbkFingerprint.compute(inputs)).isInstanceOf(NoSuchFileException.class);
    }

    private static String fingerprint(Path main) throws IOException {
        return HbkFingerprint.compute(HbkInputs.resolve(main));
    }
}
