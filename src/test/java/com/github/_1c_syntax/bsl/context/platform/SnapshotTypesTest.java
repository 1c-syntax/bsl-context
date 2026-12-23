package com.github._1c_syntax.bsl.context.platform;

import com.github._1c_syntax.bsl.context.api.AccessMode;
import com.github._1c_syntax.bsl.context.api.Availability;
import com.github._1c_syntax.bsl.context.api.Context;
import com.github._1c_syntax.bsl.context.api.ContextName;
import com.github._1c_syntax.bsl.context.platform.internal.LinkedTypeNames;
import com.github._1c_syntax.bsl.context.platform.internal.PlatformContextStorage;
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

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

class SnapshotTypesTest {
    private static final String HOMONYM = "ОбщийТип";
    private static final String FIRST_PATH = "objects/catalog1/Shared.html";
    private static final String SECOND_PATH = "objects/catalog2/Shared.html";

    @Test
    void roundTripsFieldsAndKeepsEachMemberListInParserOrder() throws IOException {
        var bytes = encode(formType());
        var restored = decode(bytes);

        assertThat(restored.name().getName()).isEqualTo("Форма");
        assertThat(restored.name().getAlias()).isEqualTo("Form");
        assertThat(restored.pagePath()).isEqualTo("objects/forms/Form.html");
        assertThat(restored.description()).isEqualTo("Описание формы");
        assertThat(restored.notes()).isEqualTo("Примечание");
        assertThat(restored.availabilities()).containsExactly(Availability.WEB_CLIENT, Availability.THIN_CLIENT);
        assertThat(restored.sinceVersion()).isEqualTo("8.2");
        assertThat(restored.deprecatedSinceVersion()).isEqualTo("8.3.8");
        assertThat(restored.examples()).containsExactly("Пример 2", "Пример 1");
        assertThat(restored.seeAlso()).containsExactly("Форма.Событие", "ДругойТип");
        assertThat(restored.recommendedReplacements()).containsExactly("НоваяФорма", "ДругаяФорма");

        assertThat(restored.methods()).extracting(m -> m.name().getAlias()).containsExactly("ZMethod", "AMethod");
        assertThat(restored.constructors()).extracting(c -> c.name().getAlias()).containsExactly("ZCtor", "ACtor");
        assertThat(restored.events()).extracting(e -> e.name().getAlias()).containsExactly("ZEvent", "AEvent");
        assertThat(restored.properties()).extracting(p -> p.name().getAlias()).containsExactly("ZProp", "AProp");
        assertThat(restored.formParameters()).extracting(p -> p.name().getAlias()).containsExactly("ZKey", "AKey");
        assertThat(restored.methods().getFirst().signatures().getFirst().syntaxText()).isEqualTo("Вариант(Аргумент)");
        assertThat(restored.methods().getFirst().description()).isNull();
        assertThat(restored.methods().getLast().description()).isEmpty();
        assertThat(((PlatformContextMethod) restored.methods().getLast()).rawReturnValues()).isNull();
        assertThat(restored.constructors().getFirst().syntaxText()).isEqualTo("Новый Форма(Аргумент)");
        assertThat(restored.events().getFirst().notes()).isEqualTo("Событие формы");
        assertThat(restored.properties().getFirst().accessMode()).isEqualTo(AccessMode.READ_WRITE);

        var parameter = (PlatformContextFormParameter) restored.formParameters().getFirst();
        assertThat(parameter.name().getName()).isEqualTo("КлючФормы");
        assertThat(parameter.description()).isEqualTo("Ключ уникальности");
        assertThat(parameter.isKey()).isTrue();
        assertThat(parameter.sinceVersion()).isEqualTo("8.3.1");
        assertThat(parameter.deprecatedSinceVersion()).isEqualTo("8.3.9");
        assertThat(parameter.recommendedReplacements()).containsExactly("НовыйКлюч", "ДругойКлюч");
        assertThat(parameter.seeAlso()).containsExactly("Форма.Открыть", "Форма.Ключ");
        assertThat(parameter.types()).isEmpty();
        assertThat(parameter.rawTypes()).containsExactly(HOMONYM, HOMONYM, HOMONYM);
        var linked = (LinkedTypeNames) parameter.rawTypes();
        assertThat(linked.pagePathAt(0)).isEqualTo(SECOND_PATH);
        assertThat(linked.pagePathAt(1)).isNull();
        assertThat(linked.pagePathAt(2)).isEqualTo(FIRST_PATH);
        var empty = (PlatformContextFormParameter) restored.formParameters().getLast();
        assertThat(empty.isKey()).isFalse();
        assertThat(empty.description()).isEmpty();
        assertThat(empty.rawTypes()).isEmpty();
        assertArrayEquals(bytes, encode(restored));
    }

    @Test
    void keepsEmptyTypeDefaultsAndDistinguishesNullFromEmptyRawNames() throws IOException {
        var empty = type(new ContextName("ПустойТип", "")).build();
        assertThat(decode(encode(empty))).isEqualTo(empty);

        var withParameters = type(empty.name()).formParameters(List.of(
            formParameter("НетТипа", "NoType").rawTypes(null).build(),
            formParameter("ПустойСписок", "EmptyList").rawTypes(List.of()).build())).build();
        var restored = decode(encode(withParameters));
        assertThat(((PlatformContextFormParameter) restored.formParameters().getFirst()).rawTypes()).isNull();
        assertThat(((PlatformContextFormParameter) restored.formParameters().getLast()).rawTypes()).isEmpty();
    }

    @Test
    void bindsReconstructedMembersByHrefDespiteHomonymsAndRootReordering() throws IOException {
        var bytes = encode(formType());
        var sameName = new ContextName(HOMONYM, "Shared");
        var firstBytes = encode(type(sameName).pagePath(FIRST_PATH).build());
        var secondBytes = encode(type(sameName).pagePath(SECOND_PATH).build());
        for (var reverse : List.of(false, true)) {
            var form = decode(bytes);
            var first = decode(firstBytes);
            var second = decode(secondBytes);
            var leading = reverse ? second : first;
            var trailing = reverse ? first : second;
            var provider = new PlatformContextProvider(new PlatformContextStorage(List.of(leading, form, trailing)));
            assertSame(leading, provider.getContextByName(HOMONYM).orElseThrow());
            assertSame(form, provider.getContextByName("Форма").orElseThrow());

            var method = form.methods().getFirst();
            assertTypes(method.returnValues(), second, leading, first);
            assertTypes(method.signatures().getFirst().parameters().getFirst().types(), second, leading, first);
            assertTypes(form.constructors().getFirst().parameters().getFirst().types(), second, leading, first);
            assertTypes(form.events().getFirst().signatures().getFirst().parameters().getFirst().types(),
                second, leading, first);
            var property = form.properties().getFirst();
            assertTypes(property.types(), second, leading, first);
            assertTypes(property.collectionElementTypes(), first, leading, second);
            assertTypes(form.formParameters().getFirst().types(), second, leading, first);
        }
    }

    @Test
    void rejectsTruncationInvalidCountInvalidFlagAndInvalidMember() throws IOException {
        var bytes = encode(formType());
        assertThrows(EOFException.class, () -> decode(Arrays.copyOf(bytes, bytes.length - 1)));

        var input = input(bytes);
        SnapshotFields.readName(input);
        var firstCountOffset = bytes.length - input.available();
        for (int badCount : new int[]{-1, SnapshotIO.MAX_COLLECTION_SIZE + 1}) {
            var corrupt = bytes.clone();
            ByteBuffer.wrap(corrupt).putInt(firstCountOffset, badCount);
            assertThat(assertThrows(IOException.class, () -> decode(corrupt)))
                .hasMessageContaining("collection size");
        }

        var formOnly = encode(type(new ContextName("Форма", ""))
            .formParameters(List.of(formParameter("Ключ", "Key").build())).build());
        var formInput = input(formOnly);
        SnapshotFields.readName(formInput);
        for (int i = 0; i < 4; i++) {
            assertThat(formInput.readInt()).isZero();
        }
        assertThat(formInput.readInt()).isEqualTo(1);
        SnapshotFields.readName(formInput);
        SnapshotIO.readString(formInput);
        formOnly[formOnly.length - formInput.available()] = 2;
        assertThat(assertThrows(IOException.class, () -> decode(formOnly))).hasMessageContaining("flag");

        var invalid = type(new ContextName("Тип", "")).formParameters(Collections.singletonList(null)).build();
        assertThat(assertThrows(IOException.class, () -> encode(invalid))).hasMessageContaining("form parameter");
    }

    @Test
    void sharesTheSuppliedBudgetAcrossMembersNestedFieldsAndRootMetadata() throws IOException {
        var property = PlatformContextProperty.builder().name(new ContextName("Поле", "Field"))
            .availabilities(List.of()).rawTypes(List.of(HOMONYM)).build();
        var parameter = formParameter("Параметр", "Parameter")
            .recommendedReplacements(List.of("Замена")).seeAlso(List.of("Ссылка"))
            .rawTypes(linkedTypes(SECOND_PATH, null, FIRST_PATH)).build();
        var value = type(new ContextName("Тип", "Type")).properties(List.of(property))
            .formParameters(List.of(parameter)).examples(List.of("Пример")).build();

        // 2 for the property and its raw types, 6 for the form parameter and its lists,
        // then 1 for the type's examples. The form parameter's three raw slots need the same budget.
        var bytes = encode(value, budgetWithRemaining(9));
        assertThat(decode(bytes, budgetWithRemaining(9)).examples()).containsExactly("Пример");
        for (int limit : new int[]{7, 8}) {
            assertThat(assertThrows(IOException.class, () -> encode(value, budgetWithRemaining(limit))))
                .hasMessageContaining("element budget");
            assertThat(assertThrows(IOException.class, () -> decode(bytes, budgetWithRemaining(limit))))
                .hasMessageContaining("element budget");
        }
    }

    private static PlatformContextType formType() {
        var rawTypes = linkedTypes(SECOND_PATH, null, FIRST_PATH);
        var signature = PlatformContextMethodSignature.builder().name(new ContextName("Вариант", "Variant"))
            .syntaxText("Вариант(Аргумент)").parameters(List.of(signatureParameter(rawTypes))).build();
        return type(new ContextName("Форма", "Form")).pagePath("objects/forms/Form.html")
            .description("Описание формы").notes("Примечание")
            .availabilities(List.of(Availability.WEB_CLIENT, Availability.THIN_CLIENT))
            .sinceVersion("8.2").deprecatedSinceVersion("8.3.8")
            .examples(List.of("Пример 2", "Пример 1")).seeAlso(List.of("Форма.Событие", "ДругойТип"))
            .recommendedReplacements(List.of("НоваяФорма", "ДругаяФорма"))
            .methods(List.of(
                PlatformContextMethod.builder().name(new ContextName("Метод", "ZMethod")).availabilities(List.of())
                    .signatures(List.of(signature)).rawReturnValues(rawTypes).build(),
                PlatformContextMethod.builder().name(new ContextName("ДругойМетод", "AMethod"))
                    .availabilities(List.of()).signatures(List.of()).description("").build()))
            .constructors(List.of(
                PlatformContextConstructor.builder().name(new ContextName("Конструктор", "ZCtor"))
                    .syntaxText("Новый Форма(Аргумент)").parameters(List.of(signatureParameter(rawTypes))).build(),
                PlatformContextConstructor.builder().name(new ContextName("ДругойКонструктор", "ACtor"))
                    .parameters(List.of()).build()))
            .events(List.of(
                PlatformContextEvent.builder().name(new ContextName("Событие", "ZEvent")).availabilities(List.of())
                    .notes("Событие формы").signatures(List.of(
                        PlatformContextMethodSignature.builder().name(new ContextName("", ""))
                            .parameters(List.of(signatureParameter(rawTypes))).build())).build(),
                PlatformContextEvent.builder().name(new ContextName("ДругоеСобытие", "AEvent"))
                    .availabilities(List.of()).signatures(List.of()).build()))
            .properties(List.of(
                PlatformContextProperty.builder().name(new ContextName("Поле", "ZProp")).availabilities(List.of())
                    .accessMode(AccessMode.READ_WRITE).rawTypes(rawTypes)
                    .rawCollectionElementTypes(linkedTypes(FIRST_PATH, null, SECOND_PATH)).build(),
                PlatformContextProperty.builder().name(new ContextName("ДругоеПоле", "AProp"))
                    .availabilities(List.of()).rawTypes(List.of()).build()))
            .formParameters(List.of(
                formParameter("КлючФормы", "ZKey").description("Ключ уникальности").key(true)
                    .sinceVersion("8.3.1").deprecatedSinceVersion("8.3.9")
                    .recommendedReplacements(List.of("НовыйКлюч", "ДругойКлюч"))
                    .seeAlso(List.of("Форма.Открыть", "Форма.Ключ")).rawTypes(rawTypes).build(),
                formParameter("ДругойКлюч", "AKey").build()))
            .build();
    }

    private static PlatformContextType.PlatformContextTypeBuilder type(ContextName name) {
        return PlatformContextType.builder().name(name)
            .methods(List.of()).constructors(List.of()).events(List.of()).properties(List.of());
    }

    private static PlatformContextFormParameter.PlatformContextFormParameterBuilder formParameter(String name,
                                                                                                String alias) {
        return PlatformContextFormParameter.builder().name(new ContextName(name, alias));
    }

    private static PlatformContextSignatureParameter signatureParameter(List<String> rawTypes) {
        return PlatformContextSignatureParameter.builder()
            .name(new ContextName("Аргумент", "Argument")).rawTypes(rawTypes).build();
    }

    private static List<String> linkedTypes(String... paths) {
        List<String> names = new ArrayList<>();
        for (var path : paths) {
            names = LinkedTypeNames.append(names, HOMONYM, path);
        }
        return names;
    }

    private static void assertTypes(List<Context> actual, Context... expected) {
        assertThat(actual).hasSize(expected.length);
        for (int i = 0; i < expected.length; i++) {
            assertSame(expected[i], actual.get(i), "slot " + i);
        }
    }

    private static byte[] encode(PlatformContextType value) throws IOException {
        return encode(value, new SnapshotIO.ElementBudget());
    }

    private static byte[] encode(PlatformContextType value, SnapshotIO.ElementBudget budget) throws IOException {
        var bytes = new ByteArrayOutputStream();
        SnapshotTypes.writeType(new DataOutputStream(bytes), value, budget);
        return bytes.toByteArray();
    }

    private static PlatformContextType decode(byte[] bytes) throws IOException {
        return decode(bytes, new SnapshotIO.ElementBudget());
    }

    private static PlatformContextType decode(byte[] bytes, SnapshotIO.ElementBudget budget) throws IOException {
        var input = input(bytes);
        var value = SnapshotTypes.readType(input, budget);
        assertThat(input.read()).isEqualTo(-1);
        return value;
    }

    private static DataInputStream input(byte[] bytes) {
        return new DataInputStream(new ByteArrayInputStream(bytes));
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
