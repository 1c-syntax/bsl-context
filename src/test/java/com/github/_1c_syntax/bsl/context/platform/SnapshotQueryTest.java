package com.github._1c_syntax.bsl.context.platform;

import com.github._1c_syntax.bsl.context.api.Context;
import com.github._1c_syntax.bsl.context.api.ContextName;
import com.github._1c_syntax.bsl.context.api.ContextQueryElement;
import com.github._1c_syntax.bsl.context.api.ContextQueryTable;
import com.github._1c_syntax.bsl.context.api.ContextQueryTableField;
import com.github._1c_syntax.bsl.context.api.ContextQueryTableParameter;
import com.github._1c_syntax.bsl.context.api.QueryElementCategory;
import com.github._1c_syntax.bsl.context.api.QueryFunctionGroup;
import com.github._1c_syntax.bsl.context.platform.internal.PlatformContextStorage;
import com.github._1c_syntax.bsl.context.platform.primitive.PrimitivePlaceholderType;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

class SnapshotQueryTest {
    private static final ContextName TABLE = new ContextName("Регистр.<Имя>", "Register.<Name>");
    private static final ContextName FUNCTION = new ContextName("ПОДСТРОКА", "SUBSTRING");
    private static final ContextName SIMPLE = new ContextName("Q", "Q");
    private static final String TABLE_PATH = "tables/table.html";
    private static final String FIELD_PATH = "tables/table/fields/value.html";
    private static final String PARAMETER_PATH = "tables/table/params/date.html";

    @Test
    void roundTripsTablesAndMembersWithAllCorrespondenceStatesAndRawValues() throws IOException {
        var firstField = field(new ContextName("Сумма", ""), "Поле", "", "Примечание",
            List.of("Число", "Другое", "Число"));
        var secondField = PlatformQueryTableField.builder().name(new ContextName("Активность", "Active")).build();
        var required = tableParameter(new ContextName("Период", ""), "Дата", null, true, List.of("Дата", "Дата"));
        var optional = PlatformQueryTableParameter.builder().name(new ContextName("Отбор", "Filter"))
            .descriptionEn("").build();
        var with = PlatformQueryTable.builder().name(TABLE).correspondence(true)
            .description("Таблица").descriptionEn("Table").syntaxText("Регистр.<Имя>(Период)")
            .examples(List.of("первый", "", "первый")).examplesEn(List.of("second", "first", "second"))
            .pagePath(TABLE_PATH).fields(List.of(firstField, secondField, firstField))
            .parameters(List.of(required, optional, required)).build();
        var without = PlatformQueryTable.builder().name(TABLE).correspondence(false)
            .descriptionEn("").examplesEn(List.of()).build();
        var ordinary = PlatformQueryTable.builder().name(SIMPLE).build();
        var bytes = encode(new Sections(List.of(with, without, ordinary, with), List.of(), List.of()));
        var restored = decode(bytes);
        var tables = restored.ru();
        assertThat(tables).extracting(t -> t.correspondence().orElse(null)).containsExactly(true, false, null, true);
        assertThat(tables).extracting(t -> t.name().getName()).containsExactly("Регистр.<Имя>", "Регистр.<Имя>",
            "Q", "Регистр.<Имя>");
        assertNotSame(tables.getFirst(), tables.getLast());

        var table = (PlatformQueryTable) tables.getFirst();
        assertThat(table.name().getAlias()).isEqualTo("Register.<Name>");
        assertThat(table.syntaxText()).isEqualTo("Регистр.<Имя>(Период)");
        assertThat(table.description()).isEqualTo("Таблица");
        assertThat(table.rawDescriptionEn()).isEqualTo("Table");
        assertThat(table.examples()).containsExactly("первый", "", "первый");
        assertThat(table.rawExamplesEn()).containsExactly("second", "first", "second");
        assertThat(table.pagePath()).isEqualTo(TABLE_PATH);
        assertThat(table.fields()).extracting(f -> f.name().getName()).containsExactly("Сумма", "Активность", "Сумма");
        var field = (PlatformQueryTableField) table.fields().getFirst();
        assertThat(field.name().getAlias()).isEmpty();
        assertThat(field.description()).isEqualTo("Поле");
        assertThat(field.rawDescriptionEn()).isEmpty();
        assertThat(field.notes()).isEqualTo("Примечание");
        assertThat(field.pagePath()).isEqualTo(FIELD_PATH);
        assertThat(field.rawTypes()).containsExactly("Число", "Другое", "Число");
        assertThat(field.types()).isEmpty();
        assertThat(((PlatformQueryTableField) table.fields().get(1)).rawDescriptionEn()).isNull();

        assertThat(table.parameters()).extracting(p -> p.name().getName()).containsExactly("Период", "Отбор", "Период");
        var parameter = (PlatformQueryTableParameter) table.parameters().getFirst();
        assertThat(parameter.name().getAlias()).isEmpty();
        assertThat(parameter.description()).isEqualTo("Дата");
        assertThat(parameter.rawDescriptionEn()).isNull();
        assertThat(parameter.isRequired()).isTrue();
        assertThat(parameter.pagePath()).isEqualTo(PARAMETER_PATH);
        assertThat(parameter.rawTypes()).containsExactly("Дата", "Дата");
        assertThat(parameter.types()).isEmpty();
        var optionalRestored = (PlatformQueryTableParameter) table.parameters().get(1);
        assertThat(optionalRestored.name().getAlias()).isEqualTo("Filter");
        assertThat(optionalRestored.rawDescriptionEn()).isEmpty();
        assertThat(optionalRestored.isRequired()).isFalse();
        assertThat(optionalRestored.rawTypes()).isEmpty();

        var empty = (PlatformQueryTable) tables.get(1);
        assertThat(empty.rawDescriptionEn()).isEmpty();
        assertThat(empty.rawExamplesEn()).isEmpty();
        var absent = (PlatformQueryTable) tables.get(2);
        assertThat(absent.rawDescriptionEn()).isNull();
        assertThat(absent.rawExamplesEn()).isNull();
        assertThat(absent.fields()).isEmpty();
        assertThat(absent.parameters()).isEmpty();
        assertArrayEquals(bytes, encode(restored));
    }

    @Test
    void roundTripsAllCategoriesAndGroupsAndShqueryMetadata() throws IOException {
        var source = new ArrayList<ContextQueryElement>();
        var function = function();
        source.add(function);
        for (var category : QueryElementCategory.values()) {
            if (category != QueryElementCategory.FUNCTION) {
                source.add(PlatformQueryElement.builder().name(SIMPLE).category(category).build());
            }
        }
        for (var group : QueryFunctionGroup.values()) {
            if (group != QueryFunctionGroup.NONE) {
                source.add(PlatformQueryElement.builder().name(SIMPLE).category(QueryElementCategory.FUNCTION)
                    .functionGroup(group).build());
            }
        }
        source.add(function);
        var bytes = encode(new Sections(List.of(), List.of(), source));
        var restored = decode(bytes);
        var elements = restored.elements();
        assertThat(elements).extracting(ContextQueryElement::category)
            .containsExactlyElementsOf(source.stream().map(ContextQueryElement::category).toList());
        assertThat(elements).extracting(ContextQueryElement::functionGroup)
            .containsExactlyElementsOf(source.stream().map(ContextQueryElement::functionGroup).toList());
        assertNotSame(elements.getFirst(), elements.getLast());
        var element = (PlatformQueryElement) elements.getFirst();
        assertThat(element.name().getName()).isEqualTo("ПОДСТРОКА");
        assertThat(element.name().getAlias()).isEqualTo("SUBSTRING");
        assertThat(element.parent().getName()).isEqualTo("ВЫБРАТЬ");
        assertThat(element.parent().getAlias()).isEqualTo("SELECT");
        assertThat(element.children()).extracting(ContextName::getName).containsExactly("А", "Б", "А");
        assertThat(element.children()).extracting(ContextName::getAlias).containsExactly("A", "B", "A");
        assertThat(element.syntaxRule()).isEqualTo("ПОДСТРОКА(Строка, [Начало])");
        assertThat(element.description()).isEqualTo("Функция");
        assertThat(element.descriptionEn()).isEqualTo("Function");
        assertThat(element.examples()).containsExactly("пример", "пример");
        assertThat(element.examplesEn()).containsExactly("example");
        assertThat(element.seeAlso()).containsExactly("Б", "А");
        assertThat(element.seeAlsoEn()).containsExactly("A", "B");
        assertThat(element.pagePath()).isEqualTo("query/substr.html");
        assertThat(element.parameters()).extracting(p -> p.position()).containsExactly(1, 2, 4);
        var first = (PlatformQueryParameter) element.parameters().getFirst();
        assertThat(first.description()).isEqualTo("Первый параметр");
        assertThat(first.rawDescriptionEn()).isEqualTo("The first parameter");
        assertThat(first.types()).containsExactly("СТРОКА", "ЧИСЛО", "СТРОКА");
        assertThat(first.isOptional()).isFalse();
        var second = (PlatformQueryParameter) element.parameters().get(1);
        assertThat(second.rawDescriptionEn()).isEmpty();
        assertThat(second.isOptional()).isTrue();
        var fourth = (PlatformQueryParameter) element.parameters().getLast();
        assertThat(fourth.rawDescriptionEn()).isNull();
        assertThat(fourth.types()).isEmpty();
        assertThat(elements.get(1).parent()).isNull();
        assertThat(elements.get(1).children()).isEmpty();
        assertArrayEquals(bytes, encode(restored));
    }

    @Test
    void restoredSidesBehaveLikeParserOutputInProvidersAndBilingualMerge() throws IOException {
        var ru = PlatformQueryTable.builder().name(TABLE).pagePath(TABLE_PATH).correspondence(true)
            .fields(List.of(
                field(new ContextName("Сумма", ""), "Сумма", null, "", List.of("Число", "Unknown", "NUMBER")),
                PlatformQueryTableField.builder().name(new ContextName("Другое", "")).build()))
            .parameters(List.of(tableParameter(new ContextName("Период", ""), "Дата", null, true, List.of("Дата"))))
            .build();
        var ruOther = PlatformQueryTable.builder().name(TABLE).correspondence(false).build();
        var en = PlatformQueryTable.builder().name(new ContextName("Register.<Name>", "")).pagePath(TABLE_PATH)
            .correspondence(true).description("English table").examples(List.of("English example"))
            // Deliberately not in the same order as the RU fields.
            .fields(List.of(PlatformQueryTableField.builder().name(new ContextName("Other", "")).build(),
                field(new ContextName("Amount", ""), "English field", null, "", List.of("Number"))))
            .parameters(List.of(tableParameter(new ContextName("Period", ""), "English parameter", null, true,
                List.of("Date")))).build();
        var original = new Sections(List.of(ru, ruOther), List.of(en), List.of(function()));
        var restored = decode(encode(original));
        for (var data : List.of(original, restored)) {
            var ruNumber = new PrimitivePlaceholderType(new ContextName("Число", "Number"));
            var ruDate = new PrimitivePlaceholderType(new ContextName("Дата", "Date"));
            var enNumber = new PrimitivePlaceholderType(new ContextName("Number", ""));
            var enDate = new PrimitivePlaceholderType(new ContextName("Date", ""));
            var ruProvider = new PlatformQueryContextProvider(platform(ruNumber, ruDate), data.ru(), data.elements());
            var enProvider = new PlatformQueryContextProvider(platform(enNumber, enDate), data.en(), List.of());
            BilingualMerger.mergeQueryTables(ruProvider, enProvider);

            var table = ruProvider.getTableByName("register.<name>").orElseThrow();
            assertSame(data.ru().getFirst(), table);
            assertSame(table, ruProvider.getTableByName("регистр.<имя>").orElseThrow());
            assertThat(ruProvider.getTablesByName("register.<name>")).containsExactlyElementsOf(data.ru());
            assertThat(ruProvider.getTableByName("missing")).isEmpty();
            assertThat(table.isGeneric()).isTrue();
            assertThat(table.typeParameters()).containsExactly("Имя");
            assertThat(table.descriptionEn()).isEqualTo("English table");
            assertThat(table.examplesEn()).containsExactly("English example");
            assertThat(table.fields().getFirst().name().getAlias()).isEqualTo("Amount");
            assertThat(table.fields().getFirst().descriptionEn()).isEqualTo("English field");
            assertThat(table.fields().getFirst().types()).containsExactly(ruNumber, ruNumber);
            assertThat(table.fields().get(1).name().getAlias()).isEmpty();
            assertThat(table.parameters().getFirst().name().getAlias()).isEqualTo("Period");
            assertThat(table.parameters().getFirst().descriptionEn()).isEqualTo("English parameter");
            assertThat(table.parameters().getFirst().types()).containsExactly(ruDate);
            assertThat(enProvider.getTables().getFirst().fields().get(1).types()).containsExactly(enNumber);
            assertThat(enProvider.getTables().getFirst().parameters().getFirst().types()).containsExactly(enDate);
            assertThat(enProvider.getElements()).isEmpty();
            assertSame(data.elements().getFirst(), ruProvider.getElementByName("substring").orElseThrow());
            assertSame(data.elements().getFirst(), ruProvider.getElementByName("подстрока").orElseThrow());
            assertThat(ruProvider.getElementByName("register.<name>")).isEmpty();
        }
    }

    @Test
    void rejectsBadTagsFlagsCountsUnsupportedValuesAndTruncation() throws IOException {
        var table = PlatformQueryTable.builder().name(SIMPLE).build();
        var element = PlatformQueryElement.builder().name(SIMPLE).category(QueryElementCategory.ARTICLE).build();
        var tableBytes = encode(new Sections(List.of(table), List.of(), List.of()));
        var elementBytes = encode(new Sections(List.of(), List.of(), List.of(element)));
        var nameEnd = Integer.BYTES + 2 * (Integer.BYTES + 1); // count and two one-byte names
        assertInvalidByte(tableBytes, nameEnd, "correspondence tag");
        assertInvalidByte(elementBytes, 2 * Integer.BYTES + nameEnd, "category tag");
        assertInvalidByte(elementBytes, 2 * Integer.BYTES + nameEnd + 1, "function group tag");
        assertInvalidByte(elementBytes, 2 * Integer.BYTES + nameEnd + 2, "snapshot flag");
        var nestedCount = tableBytes.clone();
        ByteBuffer.wrap(nestedCount).putInt(nestedCount.length - 3 * Integer.BYTES,
            SnapshotIO.MAX_COLLECTION_SIZE + 1); // table parameter count before the two empty root lists
        assertThat(assertThrows(IOException.class, () -> decode(nestedCount))).hasMessageContaining("collection size");
        for (var bytes : List.of(tableBytes, elementBytes)) {
            assertThrows(EOFException.class, () -> decode(Arrays.copyOf(bytes, bytes.length - 1)));
        }
        var unsupported = new ContextQueryElement() {
            @Override
            public ContextName name() {
                return SIMPLE;
            }

            @Override
            public QueryElementCategory category() {
                return QueryElementCategory.ARTICLE;
            }

            @Override
            public String description() {
                return "";
            }
        };
        assertThat(assertThrows(IOException.class, () -> encode(new Sections(List.of(), List.of(),
            List.of(unsupported))))).hasMessageContaining("Unsupported snapshot query element");
    }

    @Test
    void sharesOneReadAndWriteBudgetAcrossBothSidesAndNestedElements() throws IOException {
        var ru = PlatformQueryTable.builder().name(SIMPLE).examples(List.of("example"))
            .fields(List.of(field(SIMPLE, "", null, "", List.of("Type")))).build();
        var en = PlatformQueryTable.builder().name(SIMPLE).examplesEn(List.of("example"))
            .parameters(List.of(tableParameter(SIMPLE, "", null, false, List.of("Type")))).build();
        var element = PlatformQueryElement.builder().name(SIMPLE).category(QueryElementCategory.FUNCTION)
            .functionGroup(QueryFunctionGroup.OTHER).children(List.of(SIMPLE))
            .parameters(List.of(PlatformQueryParameter.builder().position(1).types(List.of("Type")).build()))
            .examples(List.of("ru")).examplesEn(List.of("en")).seeAlso(List.of("ru")).seeAlsoEn(List.of("en")).build();
        var sections = new Sections(List.of(ru), List.of(en), List.of(element));
        // 4 RU + 4 EN (root, example, member, raw type) + 8 shquery (root, child, parameter, type, 4 texts).
        var bytes = encode(sections, budgetWithRemaining(16));
        assertThat(decode(bytes, budgetWithRemaining(16)).elements()).hasSize(1);
        assertThat(assertThrows(IOException.class, () -> encode(sections, budgetWithRemaining(15))))
            .hasMessageContaining("element budget exceeded");
        assertThat(assertThrows(IOException.class, () -> decode(bytes, budgetWithRemaining(15))))
            .hasMessageContaining("element budget exceeded");
    }

    private static PlatformContextProvider platform(Context... types) {
        return new PlatformContextProvider(new PlatformContextStorage(new ArrayList<>(List.of(types))));
    }

    private static PlatformQueryElement function() {
        var a = new ContextName("А", "A");
        var b = new ContextName("Б", "B");
        return PlatformQueryElement.builder().name(FUNCTION).category(QueryElementCategory.FUNCTION)
            .functionGroup(QueryFunctionGroup.STRING).parent(new ContextName("ВЫБРАТЬ", "SELECT"))
            .children(List.of(a, b, a)).syntaxRule("ПОДСТРОКА(Строка, [Начало])")
            .parameters(List.of(
                PlatformQueryParameter.builder().position(1).description("Первый параметр")
                    .descriptionEn("The first parameter").types(List.of("СТРОКА", "ЧИСЛО", "СТРОКА")).build(),
                PlatformQueryParameter.builder().position(2).descriptionEn("").optional(true).build(),
                PlatformQueryParameter.builder().position(4).build()))
            .description("Функция").descriptionEn("Function").examples(List.of("пример", "пример"))
            .examplesEn(List.of("example")).seeAlso(List.of("Б", "А")).seeAlsoEn(List.of("A", "B"))
            .pagePath("query/substr.html").build();
    }

    private static ContextQueryTableField field(ContextName name, String description, String descriptionEn,
                                                String notes, List<String> types) {
        return PlatformQueryTableField.builder().name(name).description(description).descriptionEn(descriptionEn)
            .notes(notes).rawTypes(types).pagePath(FIELD_PATH).build();
    }

    private static ContextQueryTableParameter tableParameter(ContextName name, String description, String descriptionEn,
                                                              boolean required, List<String> types) {
        return PlatformQueryTableParameter.builder().name(name).description(description).descriptionEn(descriptionEn)
            .required(required).rawTypes(types).pagePath(PARAMETER_PATH).build();
    }

    private static void assertInvalidByte(byte[] bytes, int offset, String message) {
        var corrupt = bytes.clone();
        corrupt[offset] = (byte) 255;
        assertThat(assertThrows(IOException.class, () -> decode(corrupt))).hasMessageContaining(message);
    }

    private static SnapshotIO.ElementBudget budgetWithRemaining(int remaining) throws IOException {
        var budget = new SnapshotIO.ElementBudget();
        var output = new DataOutputStream(OutputStream.nullOutputStream());
        for (int used = SnapshotIO.MAX_TOTAL_ELEMENTS - remaining; used > 0; ) {
            int count = Math.min(used, SnapshotIO.MAX_COLLECTION_SIZE);
            SnapshotIO.writeCount(output, count, budget);
            used -= count;
        }
        return budget;
    }

    private static byte[] encode(Sections sections) throws IOException {
        return encode(sections, new SnapshotIO.ElementBudget());
    }

    private static byte[] encode(Sections sections, SnapshotIO.ElementBudget budget) throws IOException {
        var bytes = new ByteArrayOutputStream();
        var output = new DataOutputStream(bytes);
        SnapshotQueryTables.writeTables(output, sections.ru(), budget);
        SnapshotQueryTables.writeTables(output, sections.en(), budget);
        SnapshotQueryElements.writeElements(output, sections.elements(), budget);
        return bytes.toByteArray();
    }

    private static Sections decode(byte[] bytes) throws IOException {
        return decode(bytes, new SnapshotIO.ElementBudget());
    }

    private static Sections decode(byte[] bytes, SnapshotIO.ElementBudget budget) throws IOException {
        var input = new DataInputStream(new ByteArrayInputStream(bytes));
        var sections = new Sections(SnapshotQueryTables.readTables(input, budget),
            SnapshotQueryTables.readTables(input, budget), SnapshotQueryElements.readElements(input, budget));
        assertThat(input.read()).isEqualTo(-1);
        return sections;
    }

    private record Sections(List<ContextQueryTable> ru, List<ContextQueryTable> en,
                            List<ContextQueryElement> elements) {
    }
}
