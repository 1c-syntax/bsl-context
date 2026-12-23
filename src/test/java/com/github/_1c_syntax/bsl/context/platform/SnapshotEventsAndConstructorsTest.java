package com.github._1c_syntax.bsl.context.platform;

import com.github._1c_syntax.bsl.context.api.Availability;
import com.github._1c_syntax.bsl.context.api.Context;
import com.github._1c_syntax.bsl.context.api.ContextName;
import com.github._1c_syntax.bsl.context.api.ContextSignatureParameter;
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
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertSame;

class SnapshotEventsAndConstructorsTest {
    private static final String HOMONYM = "Омоним";
    private static final String FIRST = "objects/First.html";
    private static final String SECOND = "objects/Second.html";

    @Test
    void roundTripsAllEventFieldsAndSignatureOrder() throws IOException {
        var original = eventBuilder()
            .availabilities(List.of(Availability.SERVER, Availability.THIN_CLIENT, Availability.WEB_CLIENT))
            .description("Описание события").sinceVersion("8.3.18").deprecatedSinceVersion("8.3.24")
            .notes("Примечание").examples(List.of("Пример Б", "Пример А"))
            .seeAlso(List.of("Событие А", "Событие Б")).recommendedReplacements(List.of("Замена Б", "Замена А"))
            .signatures(List.of(
                signature("Вариант Б", List.of(parameter("Значение", "Value", List.of("Строка")))),
                signature("Вариант А", List.of())))
            .build();

        var event = decodeEvent(encodeEvent(original));
        assertName(event.name(), "Событие", "Event");
        assertThat(event.availabilities()).containsExactly(Availability.SERVER, Availability.THIN_CLIENT,
            Availability.WEB_CLIENT);
        assertThat(event.description()).isEqualTo("Описание события");
        assertThat(event.sinceVersion()).isEqualTo("8.3.18");
        assertThat(event.deprecatedSinceVersion()).isEqualTo("8.3.24");
        assertThat(event.notes()).isEqualTo("Примечание");
        assertThat(event.examples()).containsExactly("Пример Б", "Пример А");
        assertThat(event.seeAlso()).containsExactly("Событие А", "Событие Б");
        assertThat(event.recommendedReplacements()).containsExactly("Замена Б", "Замена А");
        assertThat(event.signatures()).extracting(value -> value.name().getName())
            .containsExactly("Вариант Б", "Вариант А");
        var restoredSignature = event.signatures().getFirst();
        assertThat(restoredSignature.description()).isEqualTo("Описание варианта");
        assertThat(restoredSignature.syntaxText()).isEqualTo("Событие(Значение)");
        var restoredParameter = (PlatformContextSignatureParameter) restoredSignature.parameters().getFirst();
        assertName(restoredParameter.name(), "Значение", "Value");
        assertThat(restoredParameter.rawTypes()).containsExactly("Строка");
        assertThat(event.signatures().getLast().parameters()).isEmpty();
    }

    @Test
    void roundTripsAllConstructorFieldsAndParameterOrder() throws IOException {
        var original = constructorBuilder().description("Описание конструктора").sinceVersion("8.3.11")
            .deprecatedSinceVersion("8.3.25").syntaxText("Новый Тип(Правый, Левый)")
            .examples(List.of("Пример Б", "Пример А")).seeAlso(List.of("Тип А", "Тип Б"))
            .recommendedReplacements(List.of("Замена Б", "Замена А"))
            .parameters(List.of(parameter("Правый", "Right", List.of("Число")),
                PlatformContextSignatureParameter.builder().name(new ContextName("Левый", "Left"))
                    .description("").defaultValue("").rawTypes(List.of()).build()))
            .build();

        var constructor = decodeConstructor(encodeConstructor(original));
        assertName(constructor.name(), "Конструктор", "Constructor");
        assertThat(constructor.description()).isEqualTo("Описание конструктора");
        assertThat(constructor.sinceVersion()).isEqualTo("8.3.11");
        assertThat(constructor.deprecatedSinceVersion()).isEqualTo("8.3.25");
        assertThat(constructor.syntaxText()).isEqualTo("Новый Тип(Правый, Левый)");
        assertThat(constructor.examples()).containsExactly("Пример Б", "Пример А");
        assertThat(constructor.seeAlso()).containsExactly("Тип А", "Тип Б");
        assertThat(constructor.recommendedReplacements()).containsExactly("Замена Б", "Замена А");
        assertThat(constructor.parameters()).extracting(value -> value.name().getName())
            .containsExactly("Правый", "Левый");
        var first = (PlatformContextSignatureParameter) constructor.parameters().getFirst();
        assertName(first.name(), "Правый", "Right");
        assertThat(first.isRequired()).isTrue();
        assertThat(first.description()).isEqualTo("Описание параметра");
        assertThat(first.defaultValue()).isEqualTo("1");
        assertThat(first.rawTypes()).containsExactly("Число");
        assertThat(((PlatformContextSignatureParameter) constructor.parameters().getLast()).rawTypes()).isEmpty();
    }

    @Test
    void preservesNullAndEmptyMetadataAndEmptyLists() throws IOException {
        for (String text : Arrays.asList(null, "")) {
            var event = decodeEvent(encodeEvent(eventBuilder()
                .description(text).notes(text).sinceVersion(text).deprecatedSinceVersion(text).build()));
            assertThat(event.description()).isEqualTo(text);
            assertThat(event.notes()).isEqualTo(text);
            assertThat(event.sinceVersion()).isEqualTo(text);
            assertThat(event.deprecatedSinceVersion()).isEqualTo(text);
            assertThat(event.availabilities()).isEmpty();
            assertThat(event.examples()).isEmpty();
            assertThat(event.seeAlso()).isEmpty();
            assertThat(event.recommendedReplacements()).isEmpty();
            assertThat(event.signatures()).isEmpty();

            var constructor = decodeConstructor(encodeConstructor(constructorBuilder()
                .description(text).syntaxText(text).sinceVersion(text).deprecatedSinceVersion(text).build()));
            assertThat(constructor.description()).isEqualTo(text);
            assertThat(constructor.syntaxText()).isEqualTo(text);
            assertThat(constructor.sinceVersion()).isEqualTo(text);
            assertThat(constructor.deprecatedSinceVersion()).isEqualTo(text);
            assertThat(constructor.examples()).isEmpty();
            assertThat(constructor.seeAlso()).isEmpty();
            assertThat(constructor.recommendedReplacements()).isEmpty();
            assertThat(constructor.parameters()).isEmpty();
        }
    }

    @Test
    void bindsBothOwnersParametersByHrefRegardlessOfCandidateOrder() throws IOException {
        var eventBytes = encodeEvent(eventBuilder()
            .signatures(List.of(signature("", List.of(parameter("Тип", "", linkedTypes(SECOND, null, FIRST))))))
            .build());
        var constructorBytes = encodeConstructor(constructorBuilder()
            .parameters(List.of(parameter("Тип", "", linkedTypes(FIRST, SECOND, null)))).build());
        for (boolean reverse : List.of(false, true)) {
            var event = decodeEvent(eventBytes);
            var constructor = decodeConstructor(constructorBytes);
            var eventParam = event.signatures().getFirst().parameters().getFirst();
            var ctorParam = constructor.parameters().getFirst();
            assertThat(eventParam.types()).isEmpty();
            assertThat(ctorParam.types()).isEmpty();

            var name = new ContextName(HOMONYM, "Homonym");
            var first = type(name, FIRST).build();
            var second = type(name, SECOND).build();
            var owner = type(new ContextName("Владелец", "Owner"), "objects/Owner.html")
                .events(List.of(event)).constructors(List.of(constructor)).build();
            var contexts = new ArrayList<Context>(
                reverse ? List.of(second, first, owner) : List.of(first, second, owner));
            new PlatformContextProvider(new PlatformContextStorage(contexts));

            var fallback = reverse ? second : first;
            assertTypes(eventParam.types(), second, fallback, first);
            assertTypes(ctorParam.types(), first, second, fallback);
        }
    }

    @Test
    void rejectsTruncatedParameterHrefsAndInvalidEventAvailabilityTag() throws IOException {
        var param = parameter("Тип", "", linkedTypes(FIRST));
        var event = encodeEvent(eventBuilder().signatures(List.of(signature("", List.of(param)))).build());
        var constructor = encodeConstructor(constructorBuilder().parameters(List.of(param)).build());
        assertThatThrownBy(() -> decodeEvent(Arrays.copyOf(event, event.length - 1)))
            .isInstanceOf(EOFException.class);
        assertThatThrownBy(() -> decodeConstructor(Arrays.copyOf(constructor, constructor.length - 1)))
            .isInstanceOf(EOFException.class);

        var bytes = new ByteArrayOutputStream();
        var output = new DataOutputStream(bytes);
        SnapshotFields.writeName(output, new ContextName("Событие", "Event"));
        output.writeInt(1);
        output.writeByte(255);
        assertThatThrownBy(() -> decodeEvent(bytes.toByteArray()))
            .isInstanceOf(IOException.class).hasMessageContaining("availability tag");
    }

    @Test
    void sharesBudgetAcrossBothRecordsAndTheirNestedCollections() throws IOException {
        var param = parameter("Тип", "", List.of(HOMONYM));
        var event = eventBuilder().availabilities(List.of(Availability.SERVER)).examples(List.of("Пример"))
            .seeAlso(List.of("Событие")).recommendedReplacements(List.of("Замена"))
            .signatures(List.of(signature("", List.of(param)))).build();
        var constructor = constructorBuilder().examples(List.of("Пример")).seeAlso(List.of("Тип"))
            .recommendedReplacements(List.of("Замена")).parameters(List.of(param)).build();

        // Event: four metadata entries, signature, parameter and its type. Constructor: three entries and two nested.
        var bytes = new ByteArrayOutputStream();
        var output = new DataOutputStream(bytes);
        var sufficient = budgetWithRemaining(12);
        SnapshotEvents.writeEvent(output, event, sufficient);
        SnapshotConstructors.writeConstructor(output, constructor, sufficient);

        var sink = new DataOutputStream(OutputStream.nullOutputStream());
        var writeLimit = budgetWithRemaining(11);
        SnapshotEvents.writeEvent(sink, event, writeLimit);
        assertThatThrownBy(() -> SnapshotConstructors.writeConstructor(sink, constructor, writeLimit))
            .isInstanceOf(IOException.class).hasMessageContaining("element budget");

        var input = input(bytes.toByteArray());
        var readLimit = budgetWithRemaining(11);
        SnapshotEvents.readEvent(input, readLimit);
        assertThatThrownBy(() -> SnapshotConstructors.readConstructor(input, readLimit))
            .isInstanceOf(IOException.class).hasMessageContaining("element budget");
    }

    private static PlatformContextEvent.PlatformContextEventBuilder eventBuilder() {
        return PlatformContextEvent.builder().name(new ContextName("Событие", "Event"))
            .availabilities(List.of()).signatures(List.of());
    }

    private static PlatformContextConstructor.PlatformContextConstructorBuilder constructorBuilder() {
        return PlatformContextConstructor.builder().name(new ContextName("Конструктор", "Constructor"))
            .parameters(List.of());
    }

    private static PlatformContextMethodSignature signature(String name, List<ContextSignatureParameter> parameters) {
        return PlatformContextMethodSignature.builder().name(new ContextName(name, ""))
            .description("Описание варианта").syntaxText("Событие(Значение)").parameters(parameters).build();
    }

    private static PlatformContextSignatureParameter parameter(String name, String alias, List<String> rawTypes) {
        return PlatformContextSignatureParameter.builder().name(new ContextName(name, alias))
            .isRequired(true).description("Описание параметра").defaultValue("1").rawTypes(rawTypes).build();
    }

    private static PlatformContextType.PlatformContextTypeBuilder type(ContextName name, String path) {
        return PlatformContextType.builder().name(name).pagePath(path)
            .methods(List.of()).events(List.of()).constructors(List.of()).properties(List.of());
    }

    private static List<String> linkedTypes(String... paths) {
        List<String> names = new ArrayList<>();
        for (var path : paths) {
            names = LinkedTypeNames.append(names, HOMONYM, path);
        }
        return names;
    }

    private static void assertName(ContextName actual, String name, String alias) {
        assertThat(actual.getName()).isEqualTo(name);
        assertThat(actual.getAlias()).isEqualTo(alias);
    }

    private static void assertTypes(List<Context> actual, Context... expected) {
        assertThat(actual).hasSize(expected.length);
        for (int i = 0; i < expected.length; i++) {
            assertSame(expected[i], actual.get(i), "slot " + i);
        }
    }

    private static byte[] encodeEvent(PlatformContextEvent event) throws IOException {
        var bytes = new ByteArrayOutputStream();
        SnapshotEvents.writeEvent(new DataOutputStream(bytes), event, new SnapshotIO.ElementBudget());
        return bytes.toByteArray();
    }

    private static PlatformContextEvent decodeEvent(byte[] bytes) throws IOException {
        var input = input(bytes);
        var event = SnapshotEvents.readEvent(input, new SnapshotIO.ElementBudget());
        assertThat(input.read()).isEqualTo(-1);
        return event;
    }

    private static byte[] encodeConstructor(PlatformContextConstructor constructor) throws IOException {
        var bytes = new ByteArrayOutputStream();
        SnapshotConstructors.writeConstructor(new DataOutputStream(bytes), constructor, new SnapshotIO.ElementBudget());
        return bytes.toByteArray();
    }

    private static PlatformContextConstructor decodeConstructor(byte[] bytes) throws IOException {
        var input = input(bytes);
        var constructor = SnapshotConstructors.readConstructor(input, new SnapshotIO.ElementBudget());
        assertThat(input.read()).isEqualTo(-1);
        return constructor;
    }

    private static DataInputStream input(byte[] bytes) {
        return new DataInputStream(new ByteArrayInputStream(bytes));
    }

    private static SnapshotIO.ElementBudget budgetWithRemaining(int available) throws IOException {
        var budget = new SnapshotIO.ElementBudget();
        var sink = new DataOutputStream(OutputStream.nullOutputStream());
        for (int remaining = SnapshotIO.MAX_TOTAL_ELEMENTS - available; remaining > 0;) {
            int count = Math.min(remaining, SnapshotIO.MAX_COLLECTION_SIZE);
            SnapshotIO.writeCount(sink, count, budget);
            remaining -= count;
        }
        return budget;
    }
}
