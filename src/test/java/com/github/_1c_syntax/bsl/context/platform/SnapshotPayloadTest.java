package com.github._1c_syntax.bsl.context.platform;

import com.github._1c_syntax.bsl.context.api.Context;
import com.github._1c_syntax.bsl.context.api.ContextName;
import com.github._1c_syntax.bsl.context.api.ContextQueryElement;
import com.github._1c_syntax.bsl.context.api.ContextQueryTable;
import com.github._1c_syntax.bsl.context.api.QueryElementCategory;
import com.github._1c_syntax.bsl.context.platform.primitive.ArbitraryType;
import com.github._1c_syntax.bsl.context.platform.primitive.PrimitivePlaceholderType;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.fail;

class SnapshotPayloadTest {
    @Test
    void roundTripsMonolingualDataInOrderWithoutRemovingGlobal() throws IOException {
        var source = new Sections(List.of(type("RU1"), global("ru-global"), type("RU2"), type("RU1")),
            List.of(table("RU-Z"), table("RU-A"), table("RU-Z")), null, null,
            List.of(element("SELECT"), element("FROM"), element("SELECT")));
        var restored = readFixtureAndCheckWrite(source);

        assertThat(restored.ruContexts()).extracting(c -> c.name().getName())
            .containsExactly("RU1", "Глобальный контекст", "RU2", "RU1");
        assertThat(restored.ruContexts().get(1)).isExactlyInstanceOf(PlatformGlobalContext.class);
        assertThat(restored.ruContexts().get(1).sinceVersion()).isEqualTo("ru-global");
        assertThat(restored.ruTables()).extracting(t -> t.name().getName()).containsExactly("RU-Z", "RU-A", "RU-Z");
        assertThat(restored.enContexts()).isNull();
        assertThat(restored.enTables()).isNull();
        assertThat(restored.elements()).extracting(e -> e.name().getAlias()).containsExactly("SELECT", "FROM", "SELECT");
    }

    @Test
    void roundTripsBilingualDataWithSeparateSectionsAndOneShqueryList() throws IOException {
        var source = new Sections(List.of(global("ru-global"), type("RU")),
            List.of(table("RU-table")), List.of(type("EN2"), type("EN1"), global("en-global")),
            List.of(table("EN-table2"), table("EN-table1")), List.of(element("SELECT")));
        var restored = readFixtureAndCheckWrite(source);

        assertThat(restored.ruContexts()).extracting(c -> c.name().getName()).containsExactly("Глобальный контекст", "RU");
        assertThat(restored.ruContexts().getFirst().sinceVersion()).isEqualTo("ru-global");
        assertThat(restored.ruTables()).extracting(t -> t.name().getName()).containsExactly("RU-table");
        assertThat(restored.enContexts()).extracting(c -> c.name().getName())
            .containsExactly("EN2", "EN1", "Глобальный контекст");
        assertThat(restored.enContexts().getLast()).isExactlyInstanceOf(PlatformGlobalContext.class);
        assertThat(restored.enContexts().getLast().sinceVersion()).isEqualTo("en-global");
        assertThat(restored.enTables()).extracting(t -> t.name().getName()).containsExactly("EN-table2", "EN-table1");
        assertThat(restored.elements()).extracting(e -> e.name().getAlias()).containsExactly("SELECT");
    }

    @Test
    void retainsPresentButEmptyEnglishSide() throws IOException {
        var source = new Sections(List.of(), List.of(), List.of(), List.of(), List.of(element("SELECT")));
        var restored = readFixtureAndCheckWrite(source);
        assertThat(restored.ruContexts()).isEmpty();
        assertThat(restored.ruTables()).isEmpty();
        assertThat(restored.enContexts()).isNotNull().isEmpty();
        assertThat(restored.enTables()).isNotNull().isEmpty();
        assertThat(restored.elements()).extracting(e -> e.name().getAlias()).containsExactly("SELECT");
    }

    @Test
    void rejectsNonBinaryEnglishPresenceFlagBeforeAssembly() throws IOException {
        var source = new Sections(List.of(), List.of(), null, null, List.of());
        var fixture = fixture(source);
        fixture.bytes()[fixture.lastSectionStart() - 1] = 2;
        var error = assertThrows(IOException.class, () -> SnapshotPayload.read(input(fixture.bytes()),
            (ruContexts, ruTables, enContexts, enTables, elements) -> fail("Factory must not see an invalid flag")));
        assertThat(error).hasMessageContaining("Invalid snapshot flag");
    }

    @Test
    void rejectsEitherUnpairedEnglishListWithoutWritingAnyField() {
        for (boolean onlyContexts : List.of(true, false)) {
            var source = new Sections(List.of(type("RU")), List.of(table("RU")),
                onlyContexts ? List.of() : null, onlyContexts ? null : List.of(), List.of());
            var bytes = new ByteArrayOutputStream();
            var error = assertThrows(IOException.class, () -> write(new DataOutputStream(bytes), source));
            assertThat(error).hasMessageContaining("EN contexts and query tables");
            assertThat(bytes.size()).isZero();
        }
    }

    @Test
    void acceptsExactlyTheTotalBudgetAndRejectsOneMoreElementOnlyInTheLastSection() throws IOException {
        int max = SnapshotIO.MAX_COLLECTION_SIZE;
        var contexts = Collections.<Context>nCopies(max, new ArbitraryType());
        var table = PlatformQueryTable.builder().name(new ContextName("T", "T"))
            .examples(Collections.nCopies(max, "")).build();
        var ruTables = Collections.<ContextQueryTable>nCopies(7, table);
        var enTables = Collections.<ContextQueryTable>nCopies(6, table);
        // 2 context lists of max and 13 tables, each with max examples; shquery uses one root plus examples.
        int lastExamples = SnapshotIO.MAX_TOTAL_ELEMENTS - (15 * max + 13) - 1;
        var exact = new Sections(contexts, ruTables, contexts, enTables, List.of(budgetElement(lastExamples)));
        var restored = readFixtureAndCheckWrite(exact);
        assertThat(restored.ruContexts()).hasSize(max);
        assertThat(restored.ruTables()).hasSize(7);
        assertThat(restored.enContexts()).hasSize(max);
        assertThat(restored.enTables()).hasSize(6);
        assertThat(restored.elements().getFirst().examples()).hasSize(lastExamples);

        var over = new Sections(contexts, ruTables, contexts, enTables, List.of(budgetElement(lastExamples + 1)));
        var wire = fixture(over); // Fresh final-section budget permits constructing the oversized input.
        var partial = new ByteArrayOutputStream();
        var writeError = assertThrows(IOException.class, () -> write(new DataOutputStream(partial), over));
        assertThat(writeError).hasMessageContaining("element budget exceeded");
        assertThat(partial.size()).isGreaterThan(wire.lastSectionStart() + Integer.BYTES);
        assertArrayEquals(Arrays.copyOf(wire.bytes(), partial.size()), partial.toByteArray());

        var input = input(wire.bytes());
        var readError = assertThrows(IOException.class, () -> SnapshotPayload.read(input,
            (ruContexts, readRuTables, enContexts, readEnTables, elements) -> fail("Factory must not see excess data")));
        assertThat(readError).hasMessageContaining("element budget exceeded");
        // The rejected nested count was read, but its examples were not.
        assertThat(wire.bytes().length - input.available()).isEqualTo(partial.size() + Integer.BYTES);
    }

    private static Context type(String name) {
        return new PrimitivePlaceholderType(new ContextName(name, ""));
    }

    private static Context global(String since) {
        return PlatformGlobalContext.builder().properties(List.of()).methods(List.of()).applicationEvents(List.of())
            .ordinaryApplicationEvents(List.of()).sessionModuleEvents(List.of()).externalConnectionModuleEvents(List.of())
            .sinceVersion(since).build();
    }

    private static ContextQueryTable table(String name) {
        return PlatformQueryTable.builder().name(new ContextName(name, "")).build();
    }

    private static ContextQueryElement element(String alias) {
        return PlatformQueryElement.builder().name(new ContextName("", alias)).category(QueryElementCategory.KEYWORD)
            .build();
    }

    private static ContextQueryElement budgetElement(int examples) {
        return PlatformQueryElement.builder().name(new ContextName("Q", "Q")).category(QueryElementCategory.ARTICLE)
            .examples(Collections.nCopies(examples, "")).build();
    }

    private static Sections readFixtureAndCheckWrite(Sections source) throws IOException {
        var fixture = fixture(source);
        var input = input(fixture.bytes());
        var restored = SnapshotPayload.read(input, Sections::new);
        assertThat(input.readUnsignedByte()).isEqualTo(0x5a); // Caller owns the stream boundary.
        assertThat(input.read()).isEqualTo(-1);
        var actual = new ByteArrayOutputStream();
        write(new DataOutputStream(actual), restored);
        assertArrayEquals(Arrays.copyOf(fixture.bytes(), fixture.bytes().length - 1), actual.toByteArray());
        return restored;
    }

    private static Fixture fixture(Sections source) throws IOException {
        var bytes = new ByteArrayOutputStream();
        var output = new DataOutputStream(bytes);
        var prefixBudget = new SnapshotIO.ElementBudget();
        SnapshotContexts.writeContexts(output, source.ruContexts(), prefixBudget);
        SnapshotQueryTables.writeTables(output, source.ruTables(), prefixBudget);
        output.writeByte(source.enContexts() == null ? 0 : 1);
        if (source.enContexts() != null) {
            SnapshotContexts.writeContexts(output, source.enContexts(), prefixBudget);
            SnapshotQueryTables.writeTables(output, source.enTables(), prefixBudget);
        }
        int lastSection = bytes.size();
        SnapshotQueryElements.writeElements(output, source.elements(), new SnapshotIO.ElementBudget());
        output.writeByte(0x5a);
        return new Fixture(bytes.toByteArray(), lastSection);
    }

    private static void write(DataOutputStream output, Sections source) throws IOException {
        SnapshotPayload.write(output, source.ruContexts(), source.ruTables(),
            source.enContexts(), source.enTables(), source.elements());
    }

    private static DataInputStream input(byte[] bytes) {
        return new DataInputStream(new ByteArrayInputStream(bytes));
    }

    private record Sections(List<Context> ruContexts, List<ContextQueryTable> ruTables,
                            List<Context> enContexts, List<ContextQueryTable> enTables,
                            List<ContextQueryElement> elements) {
    }

    private record Fixture(byte[] bytes, int lastSectionStart) {
    }
}
