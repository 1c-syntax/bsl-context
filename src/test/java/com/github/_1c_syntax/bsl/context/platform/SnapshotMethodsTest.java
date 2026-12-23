package com.github._1c_syntax.bsl.context.platform;

import com.github._1c_syntax.bsl.context.api.Availability;
import com.github._1c_syntax.bsl.context.api.Context;
import com.github._1c_syntax.bsl.context.api.ContextMethod;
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
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertSame;

class SnapshotMethodsTest {
    private static final String HOMONYM = "Омоним";
    private static final String FIRST = "objects/First.html";
    private static final String SECOND = "objects/Second.html";

    @Test
    void roundTripsAllMethodFieldsInOrder() throws IOException {
        var method = methodBuilder().async(true)
            .availabilities(List.of(Availability.SERVER, Availability.THIN_CLIENT, Availability.WEB_CLIENT))
            .description("Описание метода").sinceVersion("8.3.18").deprecatedSinceVersion("8.3.24")
            .returnValueDescription("Описание результата").notes("Примечание")
            .examples(List.of("Первый пример", "Второй пример"))
            .seeAlso(List.of("МетодВ", "МетодА"))
            .recommendedReplacements(List.of("ЗаменительБ", "ЗаменительА"))
            .signatures(List.of(signature("Вариант Б").build(), signature("Вариант А").build()))
            .rawReturnValues(List.of("Число", "Строка", "Число"))
            .build();

        var restored = decode(encode(method));
        assertThat(restored.name().getName()).isEqualTo("МетодАсинх");
        assertThat(restored.name().getAlias()).isEqualTo("MethodAsync");
        assertThat(restored.isAsync()).isTrue();
        assertThat(restored.availabilities()).containsExactly(Availability.SERVER, Availability.THIN_CLIENT,
            Availability.WEB_CLIENT);
        assertThat(restored.description()).isEqualTo("Описание метода");
        assertThat(restored.sinceVersion()).isEqualTo("8.3.18");
        assertThat(restored.deprecatedSinceVersion()).isEqualTo("8.3.24");
        assertThat(restored.returnValueDescription()).isEqualTo("Описание результата");
        assertThat(restored.notes()).isEqualTo("Примечание");
        assertThat(restored.examples()).containsExactly("Первый пример", "Второй пример");
        assertThat(restored.seeAlso()).containsExactly("МетодВ", "МетодА");
        assertThat(restored.recommendedReplacements()).containsExactly("ЗаменительБ", "ЗаменительА");
        assertThat(restored.signatures()).extracting(value -> value.name().getName())
            .containsExactly("Вариант Б", "Вариант А");
        assertThat(restored.rawReturnValues()).containsExactly("Число", "Строка", "Число")
            .isNotInstanceOf(LinkedTypeNames.class);
        assertThat(restored.hasReturnValue()).isFalse();
        assertThat(restored.returnValues()).isEmpty();
    }

    @Test
    void distinguishesNullFromEmptyWithoutInferringAsyncFromName() throws IOException {
        var absent = decode(encode(methodBuilder().description(null).sinceVersion(null)
            .deprecatedSinceVersion(null).returnValueDescription(null).notes(null).rawReturnValues(null).build()));
        assertThat(absent.description()).isNull();
        assertThat(absent.sinceVersion()).isNull();
        assertThat(absent.deprecatedSinceVersion()).isNull();
        assertThat(absent.returnValueDescription()).isNull();
        assertThat(absent.notes()).isNull();
        assertThat(absent.rawReturnValues()).isNull();

        var empty = decode(encode(methodBuilder().description("").rawReturnValues(List.of()).build()));
        assertThat(empty.description()).isEmpty();
        assertThat(empty.sinceVersion()).isEmpty();
        assertThat(empty.deprecatedSinceVersion()).isEmpty();
        assertThat(empty.returnValueDescription()).isEmpty();
        assertThat(empty.notes()).isEmpty();
        assertThat(empty.rawReturnValues()).isEmpty();
        assertThat(empty.signatures()).isEmpty();
        assertThat(empty.examples()).isEmpty();
        assertThat(empty.seeAlso()).isEmpty();
        assertThat(empty.recommendedReplacements()).isEmpty();
        assertThat(empty.availabilities()).isEmpty();
        assertThat(empty.isAsync()).isFalse(); // The builder's name still ends in Async.
    }

    @Test
    void bindsReturnAndNestedParameterHrefsToFreshCandidatesByIdentity() throws IOException {
        var parameter = PlatformContextSignatureParameter.builder().name(new ContextName("Параметр", "Parameter"))
            .isRequired(true).rawTypes(linkedTypes(FIRST, SECOND, null)).build();
        var bytes = encode(methodBuilder().rawReturnValues(linkedTypes(SECOND, null, FIRST))
            .signatures(List.of(signature("").parameters(List.of(parameter)).build())).build());

        for (boolean reverse : List.of(false, true)) {
            var restored = decode(bytes);
            assertThat(restored.hasReturnValue()).isFalse();
            assertThat(restored.rawReturnValues()).containsExactly(HOMONYM, HOMONYM, HOMONYM)
                .isInstanceOf(LinkedTypeNames.class);
            var raw = (LinkedTypeNames) restored.rawReturnValues();
            assertThat(raw.pagePathAt(0)).isEqualTo(SECOND);
            assertThat(raw.pagePathAt(1)).isNull();
            assertThat(raw.pagePathAt(2)).isEqualTo(FIRST);
            var restoredParameter = restored.signatures().getFirst().parameters().getFirst();
            assertThat(restoredParameter.isRequired()).isTrue();
            assertThat(restoredParameter.types()).isEmpty();

            var name = new ContextName(HOMONYM, "Homonym");
            var first = type(name, FIRST, List.of());
            var second = type(name, SECOND, List.of());
            var owner = type(new ContextName("Владелец", "Owner"), "objects/Owner.html", List.of(restored));
            var contexts = new ArrayList<Context>(
                reverse ? List.of(second, first, owner) : List.of(first, second, owner));
            new PlatformContextProvider(new PlatformContextStorage(contexts));

            var fallback = reverse ? second : first;
            assertThat(restored.hasReturnValue()).isTrue();
            assertTypes(restored.returnValues(), second, fallback, first);
            assertTypes(restoredParameter.types(), first, second, fallback);
        }
    }

    @Test
    void rejectsTruncatedReturnHrefAndUnknownAvailabilityTag() throws IOException {
        var encoded = encode(methodBuilder().rawReturnValues(linkedTypes(FIRST)).build());
        assertThatThrownBy(() -> decode(Arrays.copyOf(encoded, encoded.length - 1)))
            .isInstanceOf(EOFException.class);

        var bytes = new ByteArrayOutputStream();
        var output = new DataOutputStream(bytes);
        SnapshotFields.writeName(output, new ContextName("Метод", "Method"));
        output.writeInt(1);
        output.writeByte(255);
        assertThatThrownBy(() -> decode(bytes.toByteArray()))
            .isInstanceOf(IOException.class).hasMessageContaining("availability tag");
    }

    @Test
    void chargesMetadataSignaturesParametersAndReturnsToTheSameBudget() throws IOException {
        var parameter = PlatformContextSignatureParameter.builder().name(new ContextName("Тип", "Type"))
            .rawTypes(List.of(HOMONYM)).build();
        var method = methodBuilder().availabilities(List.of(Availability.SERVER))
            .examples(List.of("Пример")).seeAlso(List.of("Метод")).recommendedReplacements(List.of("Замена"))
            .signatures(List.of(signature("").parameters(List.of(parameter)).build()))
            .rawReturnValues(List.of(HOMONYM)).build();

        // Eight elements in total: four metadata entries, signature, parameter and its type, return type.
        var sink = new DataOutputStream(OutputStream.nullOutputStream());
        var writeLimit = budgetWithRemaining(7);
        assertThatThrownBy(() -> SnapshotMethods.writeMethod(sink, method, writeLimit))
            .isInstanceOf(IOException.class).hasMessageContaining("element budget");
        var bytes = encode(method);
        var readLimit = budgetWithRemaining(7);
        assertThatThrownBy(() -> SnapshotMethods.readMethod(input(bytes), readLimit))
            .isInstanceOf(IOException.class).hasMessageContaining("element budget");

        SnapshotMethods.writeMethod(sink, method, budgetWithRemaining(8));
        var restored = SnapshotMethods.readMethod(input(bytes), budgetWithRemaining(8));
        assertThat(restored.rawReturnValues()).containsExactly(HOMONYM);
    }

    private static PlatformContextMethod.PlatformContextMethodBuilder methodBuilder() {
        return PlatformContextMethod.builder().name(new ContextName("МетодАсинх", "MethodAsync"))
            .availabilities(List.of()).signatures(List.of());
    }

    private static PlatformContextMethodSignature.PlatformContextMethodSignatureBuilder signature(String name) {
        return PlatformContextMethodSignature.builder().name(new ContextName(name, "")).parameters(List.of());
    }

    private static PlatformContextType type(ContextName name, String path, List<ContextMethod> methods) {
        return PlatformContextType.builder().name(name).pagePath(path).methods(methods)
            .events(List.of()).constructors(List.of()).properties(List.of()).build();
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

    private static byte[] encode(PlatformContextMethod method) throws IOException {
        var bytes = new ByteArrayOutputStream();
        SnapshotMethods.writeMethod(new DataOutputStream(bytes), method, new SnapshotIO.ElementBudget());
        return bytes.toByteArray();
    }

    private static PlatformContextMethod decode(byte[] bytes) throws IOException {
        var input = input(bytes);
        var method = SnapshotMethods.readMethod(input, new SnapshotIO.ElementBudget());
        assertThat(input.read()).isEqualTo(-1);
        return method;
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
