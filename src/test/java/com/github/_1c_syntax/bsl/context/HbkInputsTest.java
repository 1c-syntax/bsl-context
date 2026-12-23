package com.github._1c_syntax.bsl.context;

import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.DynamicTest.dynamicTest;

class HbkInputsTest {
    private static final List<String> NEIGHBORS = List.of(
        "shcntx_root.hbk", "shlang_ru.hbk", "shlang_root.hbk", "shquery_ru.hbk", "shquery_root.hbk");

    @TestFactory
    Stream<DynamicTest> resolvesEveryCombinationOfNeighborFiles(@TempDir Path tempDir) {
        return IntStream.range(0, 1 << NEIGHBORS.size()).mapToObj(mask -> {
            var present = IntStream.range(0, NEIGHBORS.size())
                .filter(index -> (mask & (1 << index)) != 0)
                .mapToObj(NEIGHBORS::get)
                .toList();
            return dynamicTest("Neighbors: " + present, () -> {
                var dir = Files.createDirectory(tempDir.resolve(Integer.toString(mask)));
                var main = Files.createFile(dir.resolve("shcntx_ru.hbk"));
                for (var name : present) {
                    Files.createFile(dir.resolve(name));
                }

                var shcntxEn = expected(dir, present, "shcntx_root.hbk");
                var shlangRu = expected(dir, present, "shlang_ru.hbk");
                var shqueryRu = expected(dir, present, "shquery_ru.hbk");
                assertThat(HbkInputs.resolve(main)).isEqualTo(new HbkInputs(
                    main, shcntxEn, shlangRu, shlangRu == null ? null : expected(dir, present, "shlang_root.hbk"),
                    shqueryRu, shqueryRu == null ? null : expected(dir, present, "shquery_root.hbk")));
            });
        });
    }

    @Test
    void ignoresOrphanLanguageAndQueryRoots(@TempDir Path dir) throws IOException {
        var main = Files.createFile(dir.resolve("shcntx_ru.hbk"));
        var en = Files.createFile(dir.resolve("shcntx_root.hbk"));
        Files.createFile(dir.resolve("shlang_root.hbk"));
        Files.createFile(dir.resolve("shquery_root.hbk"));

        assertThat(HbkInputs.resolve(main)).isEqualTo(new HbkInputs(main, en, null, null, null, null));
    }

    @Test
    void ignoresDirectoriesNamedLikeHbkFiles(@TempDir Path dir) throws IOException {
        var main = Files.createFile(dir.resolve("shcntx_ru.hbk"));
        Files.createDirectory(dir.resolve("shcntx_root.hbk"));
        Files.createDirectory(dir.resolve("shlang_ru.hbk"));
        Files.createFile(dir.resolve("shlang_root.hbk"));
        var queryRu = Files.createFile(dir.resolve("shquery_ru.hbk"));
        Files.createDirectory(dir.resolve("shquery_root.hbk"));

        assertThat(HbkInputs.resolve(main)).isEqualTo(new HbkInputs(main, null, null, null, queryRu, null));
    }

    @Test
    void doesNotLookForNeighborsWhenPathHasNoParent() {
        var main = Path.of("shcntx_ru.hbk");

        assertThat(HbkInputs.resolve(main)).isEqualTo(new HbkInputs(main, null, null, null, null, null));
    }

    @Test
    void preservesExplicitMainPathWithNonstandardName(@TempDir Path dir) throws IOException {
        var main = dir.resolve("custom.hbk");
        Files.createFile(dir.resolve("shcntx_ru.hbk"));
        var en = Files.createFile(dir.resolve("shcntx_root.hbk"));

        assertThat(HbkInputs.resolve(main)).isEqualTo(new HbkInputs(main, en, null, null, null, null));
    }

    @Test
    void keepsExplicitEnglishPathAndFindsOtherInputsNextToMain(@TempDir Path dir) throws IOException {
        var ruDir = Files.createDirectory(dir.resolve("ru"));
        var enDir = Files.createDirectory(dir.resolve("en"));
        var main = Files.createFile(ruDir.resolve("shcntx_ru.hbk"));
        Files.createFile(ruDir.resolve("shcntx_root.hbk"));
        var languageRu = Files.createFile(ruDir.resolve("shlang_ru.hbk"));
        var languageEn = Files.createFile(ruDir.resolve("shlang_root.hbk"));
        var queryRu = Files.createFile(ruDir.resolve("shquery_ru.hbk"));
        Files.createFile(enDir.resolve("shquery_root.hbk"));
        var explicitEn = enDir.resolve("custom-en.hbk");

        assertThat(HbkInputs.resolveBilingual(main, explicitEn))
            .isEqualTo(new HbkInputs(main, explicitEn, languageRu, languageEn, queryRu, null));
    }

    private static Path expected(Path dir, List<String> present, String name) {
        return present.contains(name) ? dir.resolve(name) : null;
    }
}
