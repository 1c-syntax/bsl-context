package com.github._1c_syntax.bsl.context.platform;

import com.github._1c_syntax.bsl.context.api.AccessMode;
import com.github._1c_syntax.bsl.context.api.Availability;
import com.github._1c_syntax.bsl.context.api.Context;
import com.github._1c_syntax.bsl.context.api.ContextKind;
import com.github._1c_syntax.bsl.context.api.ContextName;
import com.github._1c_syntax.bsl.context.api.LanguageKeywordCategory;
import com.github._1c_syntax.bsl.context.api.LanguageKeywordSnippet;
import com.github._1c_syntax.bsl.context.platform.internal.LinkedTypeNames;
import com.github._1c_syntax.bsl.context.platform.internal.PlatformContextStorage;
import com.github._1c_syntax.bsl.context.platform.primitive.AnyRefType;
import com.github._1c_syntax.bsl.context.platform.primitive.ArbitraryType;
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
import java.util.Collections;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

class SnapshotContextsTest {
    private static final String HOMONYM = "ОбщийТип";
    private static final String TYPE_PATH = "objects/catalog1/Shared.html";
    private static final String COLLECTION_PATH = "objects/catalog2/SharedCollection.html";
    private static final String ENUM_PATH = "objects/enums/Library.html";

    @Test
    void roundTripsAllRootVariantsWithOrderRepeatsAndPrelinkFields() throws IOException {
        var source = roots();
        var bytes = encode(source);
        var restored = decode(bytes);
        List<Class<?>> kinds = List.of(
            ArbitraryType.class, AnyRefType.class, PrimitivePlaceholderType.class, PlatformLanguageKeyword.class,
            PlatformContextType.class, PlatformGlobalContext.class, PlatformContextCollection.class,
            PlatformContextEnum.class, ArbitraryType.class);
        assertThat(restored).extracting(c -> c.name().getAlias()).containsExactly(
            "Arbitrary", "AnyRef", "String", "If", "Shared", "Global context", "SharedCollection",
            "Library", "Arbitrary");
        for (int i = 0; i < source.size(); i++) {
            assertThat(restored.get(i)).isExactlyInstanceOf(kinds.get(i));
            assertNotSame(source.get(i), restored.get(i));
        }
        assertNotSame(restored.getFirst(), restored.getLast());
        assertThat(restored.get(2).description()).isEqualTo("Строковое значение");
        assertThat(((PlatformContextType) restored.get(4)).pagePath()).isEqualTo(TYPE_PATH);
        assertGlobal((PlatformGlobalContext) restored.get(5));
        assertCollection((PlatformContextCollection) restored.get(6));
        assertEnum((PlatformContextEnum) restored.get(7));

        var keyword = (PlatformLanguageKeyword) restored.get(3);
        assertThat(keyword.category()).isEqualTo(LanguageKeywordCategory.STATEMENT);
        assertThat(keyword.description()).isEqualTo("Условие");
        assertThat(keyword.descriptionEn()).isEqualTo("Condition");
        assertThat(keyword.snippet()).isEqualTo(new LanguageKeywordSnippet("Если <?>", "If <?>"));
        assertThat(keyword.descriptionByParent().keySet()).containsExactly("Функция", "Процедура");
        assertThat(keyword.descriptionByParent()).containsEntry("Функция", "Описание функции")
            .containsEntry("Процедура", "Описание процедуры");
        assertThat(keyword.descriptionByParentEn()).containsExactlyEntriesOf(Map.of("Функция", "Function description"));
        assertArrayEquals(bytes, encode(restored));
    }

    @Test
    void restoresOnlyEmptySnippetAsSingletonOnBothPayloadSides() throws IOException {
        var expected = List.of(
            new LanguageKeywordSnippet("", ""),
            new LanguageKeywordSnippet("Если <?>", "If <?>"),
            new LanguageKeywordSnippet("Если <?>", "If <?>"),
            new LanguageKeywordSnippet("Если <?>", ""),
            new LanguageKeywordSnippet("", "If <?>"),
            new LanguageKeywordSnippet(" \t", " "));
        var keywords = new ArrayList<Context>(expected.size());
        for (int i = 0; i < expected.size(); i++) {
            keywords.add(PlatformLanguageKeyword.builder()
                .name(new ContextName("Слово" + i, "Keyword" + i))
                .category(LanguageKeywordCategory.STATEMENT)
                .snippet(expected.get(i))
                .build());
        }

        var bytes = new ByteArrayOutputStream();
        SnapshotPayload.write(new DataOutputStream(bytes), keywords, List.of(), keywords, List.of(), List.of());
        var input = new DataInputStream(new ByteArrayInputStream(bytes.toByteArray()));
        var sides = SnapshotPayload.read(input, (ru, ruTables, en, enTables, elements) -> List.of(ru, en));
        assertThat(input.read()).isEqualTo(-1);
        for (var side : sides) {
            var snippets = side.stream().map(context -> ((PlatformLanguageKeyword) context).snippet()).toList();
            assertThat(snippets).containsExactlyElementsOf(expected);
            assertThat(snippets.getFirst()).isSameAs(LanguageKeywordSnippet.EMPTY);
            assertThat(snippets.get(1)).isEqualTo(snippets.get(2)).isNotSameAs(snippets.get(2));
            assertThat(snippets.getLast().isEmpty()).isFalse();
        }
    }

    @Test
    void bindsEachDecodedSideOnceUsingItsOwnRootsAndPositionalHrefs() throws IOException {
        for (var reverse : List.of(false, true)) {
            var source = new ArrayList<>(roots());
            if (reverse) {
                Collections.swap(source, 4, 6);
            }
            var restored = decode(encode(source));
            var global = (PlatformGlobalContext) restored.get(5);
            var collection = (PlatformContextCollection) restored.get(reverse ? 4 : 6);
            var ordinaryType = (PlatformContextType) restored.get(reverse ? 6 : 4);
            var enumeration = (PlatformContextEnum) restored.get(7);
            var arbitrary = restored.getFirst();
            var anyRef = restored.get(1);
            var primitive = restored.get(2);
            var keyword = restored.get(3);
            var leading = restored.get(4);
            var expectedOrder = new ArrayList<>(restored);
            expectedOrder.remove(5);

            var provider = new PlatformContextProvider(new PlatformContextStorage(restored));
            assertSame(global, provider.getGlobalContext());
            assertIdentityOrder(provider.getContexts(), expectedOrder.toArray(Context[]::new));
            assertSame(leading, provider.getContextByName(HOMONYM).orElseThrow());
            assertSame(collection, provider.getContextByName("SharedCollection").orElseThrow());
            assertSame(arbitrary, provider.getContextByName("Произвольный").orElseThrow());
            assertSame(anyRef, provider.getContextByName("ЛюбаяСсылка").orElseThrow());
            assertSame(primitive, provider.getContextByName("Строка").orElseThrow());
            assertSame(keyword, provider.getContextByName("Если").orElseThrow());

            assertIdentityOrder(collection.collectionElementTypes(), collection, leading, ordinaryType);
            assertIdentityOrder(collection.properties().getFirst().types(), collection, leading, ordinaryType);
            assertIdentityOrder(global.properties().getFirst().types(), arbitrary, anyRef, primitive);
            assertIdentityOrder(global.methods().getFirst().returnValues(), enumeration);
            for (var group : List.of(global.applicationEvents(), global.ordinaryApplicationEvents(),
                global.sessionModuleEvents(), global.externalConnectionModuleEvents())) {
                assertIdentityOrder(group.getFirst().signatures().getFirst().parameters().getFirst().types(),
                    collection, leading, ordinaryType);
            }
            assertThat(enumeration.valueType().orElseThrow().getAlias()).isEqualTo(leading.name().getAlias());
        }
    }

    @Test
    void rejectsUnknownRootsTagsAndTruncation() throws IOException {
        var unsupported = new Context() {
            @Override
            public ContextName name() {
                return new ContextName("Неизвестный", "Unknown");
            }

            @Override
            public ContextKind kind() {
                return ContextKind.TYPE;
            }
        };
        assertThat(assertThrows(IOException.class, () -> encode(List.of(unsupported))))
            .hasMessageContaining("Unsupported snapshot context");
        var bytes = encode(roots());
        assertThrows(EOFException.class, () -> decode(Arrays.copyOf(bytes, bytes.length - 1)));
        var corrupt = bytes.clone();
        corrupt[Integer.BYTES] = (byte) 255;
        assertThat(assertThrows(IOException.class, () -> decode(corrupt))).hasMessageContaining("context tag");
        ByteBuffer.wrap(corrupt).putInt(SnapshotIO.MAX_COLLECTION_SIZE + 1);
        assertThat(assertThrows(IOException.class, () -> decode(corrupt))).hasMessageContaining("collection size");
        assertThat(decode(encode(List.of()))).isEmpty();
    }

    @Test
    void checksKeywordCategoryTagsAndRejectsDuplicateMapKeys() throws IOException {
        for (var category : LanguageKeywordCategory.values()) {
            var keyword = keyword(category);
            var bytes = encode(List.of(keyword));
            assertThat(((PlatformLanguageKeyword) decode(bytes).getFirst()).category()).isEqualTo(category);
        }
        var bytes = encode(List.of(keyword(LanguageKeywordCategory.STATEMENT)));
        var input = new DataInputStream(new ByteArrayInputStream(bytes));
        input.readInt();
        input.readUnsignedByte();
        SnapshotFields.readName(input);
        var categoryOffset = bytes.length - input.available();
        var corrupt = bytes.clone();
        corrupt[categoryOffset] = 0;
        assertThat(assertThrows(IOException.class, () -> decode(corrupt))).hasMessageContaining("keyword category tag");

        var keyword = PlatformLanguageKeyword.builder().name(new ContextName("Если", "If"))
            .category(LanguageKeywordCategory.STATEMENT).build();
        keyword.putDescriptionForParent("P1", "one");
        keyword.putDescriptionForParent("P2", "two");
        var duplicate = encode(List.of(keyword));
        var mapInput = new DataInputStream(new ByteArrayInputStream(duplicate));
        mapInput.skipNBytes(categoryOffset + 1L);
        SnapshotIO.readNullableString(mapInput);
        for (int i = 0; i < 3; i++) {
            SnapshotIO.readString(mapInput);
        }
        assertThat(mapInput.readInt()).isEqualTo(2);
        assertThat(SnapshotIO.readString(mapInput)).isEqualTo("P1");
        SnapshotIO.readString(mapInput);
        duplicate[duplicate.length - mapInput.available() + Integer.BYTES + 1] = '1';
        assertThat(assertThrows(IOException.class, () -> decode(duplicate))).hasMessageContaining("Duplicate");
    }

    @Test
    void chargesOneBudgetForRootsAndForNestedListsAndMapsAcrossRoots() throws IOException {
        var global = global().properties(List.of(property("Prop", List.of("Строка")))).build();
        var collection = collection().rawCollectionElementTypes(linkedTypes(COLLECTION_PATH, null)).build();
        var value = new PlatformContextEnumValue(new ContextName("Значение", "Value"), "", "", "", List.of("Замена"));
        var enumeration = PlatformContextEnum.builder().name(new ContextName("Набор", "Library"))
            .values(List.of(value)).build();
        var keyword = PlatformLanguageKeyword.builder().name(new ContextName("Если", "If"))
            .category(LanguageKeywordCategory.STATEMENT).descriptionByParent(Map.of("If", "ru"))
            .descriptionByParentEn(Map.of("If", "en")).build();
        List<Context> contexts = List.of(global, collection, enumeration, keyword);
        // 4 roots; 2 slots in each payload: property + name, 2 raw names, value + replacement, two map entries.
        var bytes = encode(contexts, budgetWithRemaining(12));
        var restored = decode(bytes, budgetWithRemaining(12));
        assertThat(restored).hasSize(4);
        assertThat(((PlatformContextEnum) restored.get(2)).valueType()).isEmpty();
        assertThat(assertThrows(IOException.class, () -> encode(contexts, budgetWithRemaining(11))))
            .hasMessageContaining("element budget");
        assertThat(assertThrows(IOException.class, () -> decode(bytes, budgetWithRemaining(11))))
            .hasMessageContaining("element budget");
    }

    private static void assertGlobal(PlatformGlobalContext global) {
        assertThat(global.sinceVersion()).isEqualTo("8.0");
        assertThat(global.deprecatedSinceVersion()).isEqualTo("8.3.8");
        assertThat(global.methods()).extracting(m -> m.name().getAlias()).containsExactly("ZMethod", "AMethod");
        assertThat(global.methods().getFirst().returnValues()).isEmpty();
        assertThat(global.properties().getFirst().types()).isEmpty();
        assertThat(global.applicationEvents().getFirst().name().getAlias()).isEqualTo("App");
        assertThat(global.ordinaryApplicationEvents().getFirst().name().getAlias()).isEqualTo("Ordinary");
        assertThat(global.sessionModuleEvents().getFirst().name().getAlias()).isEqualTo("Session");
        assertThat(global.externalConnectionModuleEvents().getFirst().name().getAlias()).isEqualTo("External");
    }

    private static void assertCollection(PlatformContextCollection collection) {
        assertThat(collection.pagePath()).isEqualTo(COLLECTION_PATH);
        assertThat(collection.description()).isEqualTo("Описание коллекции");
        assertThat(collection.notes()).isEqualTo("Примечание");
        assertThat(collection.availabilities()).containsExactly(Availability.WEB_CLIENT, Availability.SERVER);
        assertThat(collection.sinceVersion()).isEqualTo("8.1");
        assertThat(collection.deprecatedSinceVersion()).isEqualTo("8.3.9");
        assertThat(collection.examples()).containsExactly("Пример 2", "Пример 1");
        assertThat(collection.seeAlso()).containsExactly("СвязанныйТип");
        assertThat(collection.recommendedReplacements()).containsExactly("НоваяКоллекция");
        assertThat(collection.supportsForEach()).isTrue();
        assertThat(collection.forEachDescription()).isEqualTo("Обход по порядку");
        assertThat(collection.supportsIndexAccess()).isTrue();
        assertThat(collection.indexAccessDescription()).isEqualTo("Индекс с нуля");
        assertThat(collection.methods().getFirst().name().getAlias()).isEqualTo("Insert");
        assertThat(collection.constructors().getFirst().name().getAlias()).isEqualTo("New");
        assertThat(collection.events().getFirst().name().getAlias()).isEqualTo("Change");
        assertThat(collection.properties().getFirst().name().getAlias()).isEqualTo("Item");
        assertThat(collection.formParameters()).isEmpty();
        assertThat(collection.collectionElementTypes()).isEmpty();
        var names = collection.rawCollectionElementTypes();
        assertThat(names).containsExactly(HOMONYM, HOMONYM, HOMONYM);
        var linked = (LinkedTypeNames) names;
        assertThat(linked.pagePathAt(0)).isEqualTo(COLLECTION_PATH);
        assertThat(linked.pagePathAt(1)).isNull();
        assertThat(linked.pagePathAt(2)).isEqualTo(TYPE_PATH);
    }

    private static void assertEnum(PlatformContextEnum enumeration) {
        assertThat(enumeration.pagePath()).isEqualTo(ENUM_PATH);
        assertThat(enumeration.valueType()).contains(new ContextName(HOMONYM, ""));
        assertThat(enumeration.description()).isEqualTo("Описание набора");
        assertThat(enumeration.notes()).isEqualTo("Примечание к набору");
        assertThat(enumeration.availabilities()).containsExactly(Availability.THIN_CLIENT);
        assertThat(enumeration.sinceVersion()).isEqualTo("8.2");
        assertThat(enumeration.deprecatedSinceVersion()).isEqualTo("8.3.15");
        assertThat(enumeration.examples()).containsExactly("Пример набора");
        assertThat(enumeration.seeAlso()).containsExactly("Ссылка набора");
        assertThat(enumeration.recommendedReplacements()).containsExactly("Новый набор");
        assertThat(enumeration.values()).extracting(v -> v.name().getAlias()).containsExactly("ZValue", "AValue");
        var value = enumeration.values().getFirst();
        assertThat(value.description()).isEqualTo("Описание значения");
        assertThat(value.sinceVersion()).isEqualTo("8.3.1");
        assertThat(value.deprecatedSinceVersion()).isEqualTo("8.3.16");
        assertThat(value.recommendedReplacements()).containsExactly("Другой");
    }

    private static List<Context> roots() {
        var ordinaryType = PlatformContextType.builder().name(new ContextName(HOMONYM, "Shared"))
            .pagePath(TYPE_PATH).methods(List.of()).constructors(List.of()).events(List.of()).properties(List.of())
            .build();
        var collection = collection().description("Описание коллекции").notes("Примечание")
            .availabilities(List.of(Availability.WEB_CLIENT, Availability.SERVER))
            .sinceVersion("8.1").deprecatedSinceVersion("8.3.9").examples(List.of("Пример 2", "Пример 1"))
            .seeAlso(List.of("СвязанныйТип")).recommendedReplacements(List.of("НоваяКоллекция"))
            .supportsForEach(true).forEachDescription("Обход по порядку")
            .supportsIndexAccess(true).indexAccessDescription("Индекс с нуля")
            .rawCollectionElementTypes(linkedTypes(COLLECTION_PATH, null, TYPE_PATH))
            .methods(List.of(method("Insert", List.of()))).constructors(List.of(
                PlatformContextConstructor.builder().name(new ContextName("", "New")).parameters(List.of()).build()))
            .events(List.of(event("Change")))
            .properties(List.of(property("Item", linkedTypes(COLLECTION_PATH, null, TYPE_PATH))))
            .build();
        var global = global().sinceVersion("8.0").deprecatedSinceVersion("8.3.8")
            .methods(List.of(method("ZMethod", List.of("Набор")), method("AMethod", List.of())))
            .properties(List.of(property("Special", List.of("Произвольный", "ЛюбаяСсылка", "Строка"))))
            .applicationEvents(List.of(event("App"))).ordinaryApplicationEvents(List.of(event("Ordinary")))
            .sessionModuleEvents(List.of(event("Session"))).externalConnectionModuleEvents(List.of(event("External")))
            .build();
        var enumeration = PlatformContextEnum.builder().name(new ContextName("Набор", "Library"))
            .pagePath(ENUM_PATH).valueType(new ContextName(HOMONYM, ""))
            .description("Описание набора").notes("Примечание к набору")
            .availabilities(List.of(Availability.THIN_CLIENT))
            .sinceVersion("8.2").deprecatedSinceVersion("8.3.15").examples(List.of("Пример набора"))
            .seeAlso(List.of("Ссылка набора")).recommendedReplacements(List.of("Новый набор"))
            .values(List.of(
                new PlatformContextEnumValue(new ContextName("Значение", "ZValue"),
                    "Описание значения", "8.3.1", "8.3.16", List.of("Другой")),
                new PlatformContextEnumValue(new ContextName("Другой", "AValue")))).build();
        return List.of(new ArbitraryType(), new AnyRefType(),
            new PrimitivePlaceholderType(new ContextName("Строка", "String"), "Строковое значение"),
            keyword(LanguageKeywordCategory.STATEMENT), ordinaryType, global, collection, enumeration,
            new ArbitraryType());
    }

    private static PlatformLanguageKeyword keyword(LanguageKeywordCategory category) {
        var keyword = PlatformLanguageKeyword.builder().name(new ContextName("Если", "If"))
            .category(category).description("Условие").descriptionEn("Condition")
            .snippet(new LanguageKeywordSnippet("Если <?>", "If <?>")).build();
        keyword.putDescriptionForParent("Функция", "Описание функции");
        keyword.putDescriptionForParent("Процедура", "Описание процедуры");
        keyword.putDescriptionForParentEn("Функция", "Function description");
        return keyword;
    }

    private static PlatformContextCollection.PlatformContextCollectionBuilder collection() {
        return PlatformContextCollection.builder().name(new ContextName(HOMONYM, "SharedCollection"))
            .pagePath(COLLECTION_PATH)
            .methods(List.of()).constructors(List.of()).events(List.of()).properties(List.of());
    }

    private static PlatformGlobalContext.PlatformGlobalContextBuilder global() {
        return PlatformGlobalContext.builder().methods(List.of()).properties(List.of()).applicationEvents(List.of())
            .ordinaryApplicationEvents(List.of()).sessionModuleEvents(List.of())
            .externalConnectionModuleEvents(List.of());
    }

    private static PlatformContextMethod method(String alias, List<String> types) {
        return PlatformContextMethod.builder().name(new ContextName("", alias)).availabilities(List.of())
            .signatures(List.of()).rawReturnValues(types).build();
    }

    private static PlatformContextProperty property(String alias, List<String> types) {
        return PlatformContextProperty.builder().name(new ContextName("", alias)).availabilities(List.of())
            .accessMode(AccessMode.READ).rawTypes(types).build();
    }

    private static PlatformContextEvent event(String alias) {
        var parameter = PlatformContextSignatureParameter.builder().name(new ContextName("Аргумент", "Argument"))
            .rawTypes(linkedTypes(COLLECTION_PATH, null, TYPE_PATH)).build();
        var signature = PlatformContextMethodSignature.builder().name(new ContextName("", ""))
            .parameters(List.of(parameter)).build();
        return PlatformContextEvent.builder().name(new ContextName("", alias)).availabilities(List.of())
            .signatures(List.of(signature)).build();
    }

    private static List<String> linkedTypes(String... paths) {
        List<String> names = new ArrayList<>();
        for (var path : paths) {
            names = LinkedTypeNames.append(names, HOMONYM, path);
        }
        return names;
    }

    private static void assertIdentityOrder(List<Context> actual, Context... expected) {
        assertThat(actual).hasSize(expected.length);
        for (int i = 0; i < expected.length; i++) {
            assertSame(expected[i], actual.get(i), "slot " + i);
        }
    }

    private static byte[] encode(List<Context> contexts) throws IOException {
        return encode(contexts, new SnapshotIO.ElementBudget());
    }

    private static byte[] encode(List<Context> contexts, SnapshotIO.ElementBudget budget) throws IOException {
        var bytes = new ByteArrayOutputStream();
        SnapshotContexts.writeContexts(new DataOutputStream(bytes), contexts, budget);
        return bytes.toByteArray();
    }

    private static List<Context> decode(byte[] bytes) throws IOException {
        return decode(bytes, new SnapshotIO.ElementBudget());
    }

    private static List<Context> decode(byte[] bytes, SnapshotIO.ElementBudget budget) throws IOException {
        var input = new DataInputStream(new ByteArrayInputStream(bytes));
        var contexts = SnapshotContexts.readContexts(input, budget);
        assertThat(input.read()).isEqualTo(-1);
        return contexts;
    }

    private static SnapshotIO.ElementBudget budgetWithRemaining(int available) throws IOException {
        var budget = new SnapshotIO.ElementBudget();
        var sink = new DataOutputStream(OutputStream.nullOutputStream());
        for (int remaining = SnapshotIO.MAX_TOTAL_ELEMENTS - available; remaining > 0;) {
            var count = Math.min(remaining, SnapshotIO.MAX_COLLECTION_SIZE);
            SnapshotIO.writeCount(sink, count, budget);
            remaining -= count;
        }
        return budget;
    }
}
