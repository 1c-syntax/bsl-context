package com.github._1c_syntax.bsl.context.platform;

import com.github._1c_syntax.bsl.context.api.Context;
import com.github._1c_syntax.bsl.context.api.ContextMethodSignature;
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

class SnapshotSignaturesTest {
    private static final String NAME = "Омоним";
    private static final String FIRST = "objects/First.html";
    private static final String SECOND = "objects/Second.html";

    @Test
    void roundTripsFieldsAndDistinguishesNullFromEmpty() throws IOException {
        var required = parameter(new ContextName("Значение", "Value"))
            .isRequired(true).description("Описание параметра").defaultValue("Истина")
            .rawTypes(List.of("Булево", "Строка", "Булево")).build();
        var variadic = parameter(new ContextName("Аргументы", ""))
            .variadic(true).description("").defaultValue("").rawTypes(List.of()).build();
        var absent = parameter(new ContextName("", "Missing"))
            .description(null).defaultValue(null).rawTypes(null).build();
        var original = signature().description("Описание варианта").syntaxText("Метод(Значение, Аргументы)")
            .parameters(List.of(required, variadic, absent)).build();
        var empty = signature().name(new ContextName("", "")).description("").syntaxText("").build();
        var nullable = signature().name(new ContextName("", "Third")).description(null).syntaxText(null).build();

        var signatures = decode(encode(List.of(original, empty, nullable)));
        assertThat(signatures).hasSize(3).allMatch(PlatformContextMethodSignature.class::isInstance);
        var restored = signatures.get(0);
        assertName(restored.name(), "Вариант", "Variant");
        assertThat(restored.description()).isEqualTo("Описание варианта");
        assertThat(restored.syntaxText()).isEqualTo("Метод(Значение, Аргументы)");
        var parameters = restored.parameters();
        assertThat(parameters).hasSize(3).allMatch(PlatformContextSignatureParameter.class::isInstance);
        var p0 = (PlatformContextSignatureParameter) parameters.get(0);
        assertName(p0.name(), "Значение", "Value");
        assertThat(p0.isRequired()).isTrue();
        assertThat(p0.isVariadic()).isFalse();
        assertThat(p0.description()).isEqualTo("Описание параметра");
        assertThat(p0.defaultValue()).isEqualTo("Истина");
        assertThat(p0.rawTypes()).containsExactly("Булево", "Строка", "Булево")
            .isNotInstanceOf(LinkedTypeNames.class);
        assertThat(p0.types()).isEmpty();
        var p1 = (PlatformContextSignatureParameter) parameters.get(1);
        assertName(p1.name(), "Аргументы", "");
        assertThat(p1.isRequired()).isFalse();
        assertThat(p1.isVariadic()).isTrue();
        assertThat(p1.description()).isEmpty();
        assertThat(p1.defaultValue()).isEmpty();
        assertThat(p1.rawTypes()).isEmpty();
        var p2 = (PlatformContextSignatureParameter) parameters.get(2);
        assertName(p2.name(), "", "Missing");
        assertThat(p2.description()).isNull();
        assertThat(p2.defaultValue()).isNull();
        assertThat(p2.rawTypes()).isNull();

        var emptyRestored = signatures.get(1);
        assertName(emptyRestored.name(), "", "");
        assertThat(emptyRestored.description()).isEmpty();
        assertThat(emptyRestored.syntaxText()).isEmpty();
        assertThat(emptyRestored.parameters()).isEmpty();
        var nullableRestored = signatures.get(2);
        assertName(nullableRestored.name(), "", "Third");
        assertThat(nullableRestored.description()).isNull();
        assertThat(nullableRestored.syntaxText()).isNull();
        assertThat(decode(encode(List.of()))).isEmpty();
    }

    @Test
    void restoredSignatureBindsPositionalHrefsToFreshTypesByIdentity() throws IOException {
        List<String> rawTypes = new ArrayList<>();
        rawTypes = LinkedTypeNames.append(rawTypes, NAME, null);
        rawTypes = LinkedTypeNames.append(rawTypes, NAME, SECOND);
        rawTypes = LinkedTypeNames.append(rawTypes, NAME, FIRST);
        var bytes = encode(List.of(signature()
            .parameters(List.of(parameter(new ContextName("Тип", "Type")).rawTypes(rawTypes).build())).build()));
        for (boolean reverse : List.of(false, true)) {
            var signatures = decode(bytes);
            var restored = (PlatformContextSignatureParameter) signatures.getFirst().parameters().getFirst();
            assertThat(restored.rawTypes()).containsExactly(NAME, NAME, NAME).isInstanceOf(LinkedTypeNames.class);
            var linked = (LinkedTypeNames) restored.rawTypes();
            assertThat(linked.pagePathAt(0)).isNull();
            assertThat(linked.pagePathAt(1)).isEqualTo(SECOND);
            assertThat(linked.pagePathAt(2)).isEqualTo(FIRST);
            assertThat(restored.types()).isEmpty();

            var method = PlatformContextMethod.builder().name(new ContextName("Метод", "Method"))
                .signatures(signatures).availabilities(List.of()).build();
            var homonym = new ContextName(NAME, "Homonym");
            var first = type(homonym, FIRST, List.of());
            var second = type(homonym, SECOND, List.of());
            var owner = type(new ContextName("Владелец", "Owner"), "objects/Owner.html", List.of(method));
            var contexts = new ArrayList<Context>(
                reverse ? List.of(second, first, owner) : List.of(first, second, owner));
            new PlatformContextProvider(new PlatformContextStorage(contexts));

            var resolved = restored.types();
            assertThat(resolved).hasSize(3);
            assertSame(reverse ? second : first, resolved.get(0));
            assertSame(second, resolved.get(1));
            assertSame(first, resolved.get(2));
        }
    }

    @Test
    void rejectsTruncatedHrefAndInvalidParameterCountAndFlag() throws IOException {
        var name = new ContextName("Тип", "Type");
        var parameter = parameter(name).rawTypes(LinkedTypeNames.append(new ArrayList<>(), NAME, FIRST)).build();
        var encoded = encode(List.of(signature().parameters(List.of(parameter)).build()));
        assertThatThrownBy(() -> decode(Arrays.copyOf(encoded, encoded.length - 1)))
            .isInstanceOf(EOFException.class);

        var bytes = new ByteArrayOutputStream();
        var output = new DataOutputStream(bytes);
        output.writeInt(SnapshotIO.MAX_COLLECTION_SIZE + 1);
        assertThatThrownBy(() -> SnapshotSignatures.readParameters(input(bytes.toByteArray()),
            new SnapshotIO.ElementBudget())).isInstanceOf(IOException.class).hasMessageContaining("collection size");

        bytes.reset();
        output.writeInt(1);
        SnapshotFields.writeName(output, name);
        output.writeByte(2); // Invalid isRequired flag.
        assertThatThrownBy(() -> SnapshotSignatures.readParameters(input(bytes.toByteArray()),
            new SnapshotIO.ElementBudget())).isInstanceOf(IOException.class).hasMessageContaining("flag");
    }

    @Test
    void chargesAllThreeCollectionCountsToTheSuppliedBudget() throws IOException {
        var parameter = parameter(new ContextName("Тип", "Type")).rawTypes(List.of(NAME)).build();
        var values = List.of(signature().parameters(List.of(parameter)).build());
        var sink = new DataOutputStream(OutputStream.nullOutputStream());
        var writeBudget = budgetWithTwoElementsLeft();
        assertThatThrownBy(() -> SnapshotSignatures.writeSignatures(sink, values, writeBudget))
            .isInstanceOf(IOException.class).hasMessageContaining("element budget");
        var input = input(encode(values));
        var readBudget = budgetWithTwoElementsLeft();
        assertThatThrownBy(() -> SnapshotSignatures.readSignatures(input, readBudget))
            .isInstanceOf(IOException.class).hasMessageContaining("element budget");
    }

    private static void assertName(ContextName actual, String name, String alias) {
        assertThat(actual.getName()).isEqualTo(name);
        assertThat(actual.getAlias()).isEqualTo(alias);
    }

    private static PlatformContextMethodSignature.PlatformContextMethodSignatureBuilder signature() {
        return PlatformContextMethodSignature.builder().name(new ContextName("Вариант", "Variant"))
            .parameters(List.of());
    }

    private static PlatformContextSignatureParameter.PlatformContextSignatureParameterBuilder parameter(
        ContextName name) {
        return PlatformContextSignatureParameter.builder().name(name);
    }

    private static PlatformContextType type(ContextName name, String path, List<PlatformContextMethod> methods) {
        return PlatformContextType.builder().name(name).pagePath(path)
            .methods(new ArrayList<>(methods)).events(List.of()).constructors(List.of()).properties(List.of()).build();
    }

    private static byte[] encode(List<? extends ContextMethodSignature> signatures) throws IOException {
        var bytes = new ByteArrayOutputStream();
        SnapshotSignatures.writeSignatures(new DataOutputStream(bytes), signatures, new SnapshotIO.ElementBudget());
        return bytes.toByteArray();
    }

    private static List<ContextMethodSignature> decode(byte[] bytes) throws IOException {
        var input = input(bytes);
        var signatures = SnapshotSignatures.readSignatures(input, new SnapshotIO.ElementBudget());
        assertThat(input.read()).isEqualTo(-1);
        return signatures;
    }

    private static DataInputStream input(byte[] bytes) {
        return new DataInputStream(new ByteArrayInputStream(bytes));
    }

    private static SnapshotIO.ElementBudget budgetWithTwoElementsLeft() throws IOException {
        var budget = new SnapshotIO.ElementBudget();
        var sink = new DataOutputStream(OutputStream.nullOutputStream());
        for (int remaining = SnapshotIO.MAX_TOTAL_ELEMENTS - 2; remaining > 0;) {
            int count = Math.min(remaining, SnapshotIO.MAX_COLLECTION_SIZE);
            SnapshotIO.writeCount(sink, count, budget);
            remaining -= count;
        }
        return budget;
    }
}
