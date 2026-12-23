package com.github._1c_syntax.bsl.context.platform;

import com.github._1c_syntax.bsl.context.api.AccessMode;
import com.github._1c_syntax.bsl.context.api.Availability;
import com.github._1c_syntax.bsl.context.api.Context;
import com.github._1c_syntax.bsl.context.api.ContextName;
import com.github._1c_syntax.bsl.context.api.ContextProperty;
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
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertSame;

class SnapshotFieldsTest {
    private static final String NAME = "Омоним";
    private static final String FIRST = "objects/First.html";
    private static final String SECOND = "objects/Second.html";

    @Test
    void roundTripsPositionalLinksAndBindsToFreshCandidatesByIdentity() throws IOException {
        List<String> original = new ArrayList<>();
        original = LinkedTypeNames.append(original, NAME, SECOND);
        original = LinkedTypeNames.append(original, NAME, null);
        original = LinkedTypeNames.append(original, NAME, FIRST);
        var bytes = encode(original);

        for (boolean reverse : List.of(false, true)) {
            var decoded = decode(bytes);
            assertThat(decoded).containsExactly(NAME, NAME, NAME).isInstanceOf(LinkedTypeNames.class);
            var linked = (LinkedTypeNames) decoded;
            assertThat(linked.pagePathAt(0)).isEqualTo(SECOND);
            assertThat(linked.pagePathAt(1)).isNull();
            assertThat(linked.pagePathAt(2)).isEqualTo(FIRST);

            var name = new ContextName(NAME, "Homonym");
            var first = type(name, FIRST, List.of());
            var second = type(name, SECOND, List.of());
            var property = PlatformContextProperty.builder()
                .name(new ContextName("Свойство", "Property"))
                .rawTypes(decoded)
                .build();
            var owner = type(new ContextName("Владелец", "Owner"), "objects/Owner.html", List.of(property));
            var contexts = new ArrayList<Context>(
                reverse ? List.of(second, first, owner) : List.of(first, second, owner));
            new PlatformContextProvider(new PlatformContextStorage(contexts));

            var resolved = property.types();
            assertThat(resolved).hasSize(3);
            assertSame(second, resolved.get(0));
            assertSame(reverse ? second : first, resolved.get(1));
            assertSame(first, resolved.get(2));
        }
    }

    @Test
    void roundTripsEmptyAndPlainListsWithoutAddingLinkMetadata() throws IOException {
        assertThat(decode(encode(List.of()))).isNotInstanceOf(LinkedTypeNames.class).isEmpty();
        var plain = List.of("Строка", "Число", "Строка");
        assertThat(decode(encode(plain))).containsExactlyElementsOf(plain).isNotInstanceOf(LinkedTypeNames.class);
    }

    @Test
    void preservesAnEmptyPathAsNonNull() throws IOException {
        var names = LinkedTypeNames.append(new ArrayList<>(), NAME, "");
        var decoded = decode(encode(names));
        assertThat(decoded).isInstanceOf(LinkedTypeNames.class);
        assertThat(((LinkedTypeNames) decoded).pagePathAt(0)).isEmpty();
    }

    @Test
    void rejectsTruncatedPathsAndInvalidCollectionCounts() throws IOException {
        var bytes = encode(LinkedTypeNames.append(new ArrayList<>(), NAME, FIRST));
        assertThatThrownBy(() -> decode(Arrays.copyOf(bytes, bytes.length - 1))).isInstanceOf(EOFException.class);
        var invalidCount = ByteBuffer.allocate(Integer.BYTES).putInt(Integer.MAX_VALUE).array();
        assertThatThrownBy(() -> decode(invalidCount))
            .isInstanceOf(IOException.class).hasMessageContaining("collection size");
    }

    @Test
    void chargesSuccessiveListsToTheSuppliedBudgetOnReadAndWrite() throws IOException {
        var bytes = new ByteArrayOutputStream();
        var output = new DataOutputStream(bytes);
        var names = List.of(NAME);
        var writeBudget = budgetWithOneElementLeft();
        SnapshotFields.writeRawTypeNames(output, names, writeBudget);
        assertThatThrownBy(() -> SnapshotFields.writeRawTypeNames(output, names, writeBudget))
            .isInstanceOf(IOException.class).hasMessageContaining("element budget");

        output.write(encode(names)); // Append another valid list for the reader to reject on budget alone.
        var input = new DataInputStream(new ByteArrayInputStream(bytes.toByteArray()));
        var readBudget = budgetWithOneElementLeft();
        assertThat(SnapshotFields.readRawTypeNames(input, readBudget)).containsExactly(NAME);
        assertThatThrownBy(() -> SnapshotFields.readRawTypeNames(input, readBudget))
            .isInstanceOf(IOException.class).hasMessageContaining("element budget");
    }

    @Test
    void roundTripsAllPropertyFieldsAndBindsBothRawLists() throws IOException {
        List<String> rawTypes = new ArrayList<>();
        rawTypes = LinkedTypeNames.append(rawTypes, NAME, null);
        rawTypes = LinkedTypeNames.append(rawTypes, NAME, null);
        rawTypes = LinkedTypeNames.append(rawTypes, NAME, SECOND);
        rawTypes = LinkedTypeNames.append(rawTypes, NAME, FIRST);
        List<String> rawElements = new ArrayList<>();
        rawElements = LinkedTypeNames.append(rawElements, NAME, null);
        rawElements = LinkedTypeNames.append(rawElements, NAME, FIRST);
        rawElements = LinkedTypeNames.append(rawElements, NAME, SECOND);
        rawElements = LinkedTypeNames.append(rawElements, NAME, null);
        var availabilities = List.of(Availability.MOBILE_STANDALONE_SERVER, Availability.THIN_CLIENT,
            Availability.MOBILE_APPLICATION_CLIENT, Availability.WEB_CLIENT, Availability.SERVER,
            Availability.THICK_CLIENT, Availability.MOBILE_CLIENT, Availability.EXTERNAL_CONNECTION,
            Availability.MOBILE_APPLICATION_SERVER, Availability.THIN_CLIENT);
        var original = propertyBuilder()
            .accessMode(AccessMode.READ)
            .availabilities(availabilities)
            .description("Описание")
            .sinceVersion("8.3.15")
            .deprecatedSinceVersion("8.3.27")
            .recommendedReplacements(List.of("Замена2", "Замена1"))
            .notes("Примечание")
            .seeAlso(List.of("Объект.Член", "Объект.Член"))
            .examples(List.of("", "Код;", "ЕщёКод;"))
            .rawTypes(rawTypes)
            .rawCollectionElementTypes(rawElements)
            .build();
        var bytes = encodeProperty(original);

        for (boolean reverse : List.of(false, true)) {
            var input = new DataInputStream(new ByteArrayInputStream(bytes));
            var property = SnapshotFields.readProperty(input, new SnapshotIO.ElementBudget());
            assertThat(input.read()).isEqualTo(-1);
            assertThat(property.name().getName()).isEqualTo("<Имя>");
            assertThat(property.name().getAlias()).isEqualTo("<Name>");
            assertThat(property.isGeneric()).isTrue();
            assertThat(property.accessMode()).isEqualTo(AccessMode.READ);
            assertThat(property.availabilities()).containsExactlyElementsOf(availabilities);
            assertThat(property.description()).isEqualTo("Описание");
            assertThat(property.sinceVersion()).isEqualTo("8.3.15");
            assertThat(property.deprecatedSinceVersion()).isEqualTo("8.3.27");
            assertThat(property.recommendedReplacements()).containsExactly("Замена2", "Замена1");
            assertThat(property.notes()).isEqualTo("Примечание");
            assertThat(property.seeAlso()).containsExactly("Объект.Член", "Объект.Член");
            assertThat(property.examples()).containsExactly("", "Код;", "ЕщёКод;");
            assertThat(property.types()).isEmpty();
            assertThat(property.collectionElementTypes()).isEmpty();
            assertRawPaths(property.rawTypes(), null, null, SECOND, FIRST);
            assertRawPaths(property.rawCollectionElementTypes(), null, FIRST, SECOND, null);

            var name = new ContextName(NAME, "Homonym");
            var first = type(name, FIRST, List.of());
            var second = type(name, SECOND, List.of());
            var owner = type(new ContextName("Владелец", "Owner"), "objects/Owner.html", List.of(property));
            var contexts = new ArrayList<Context>(
                reverse ? List.of(second, first, owner) : List.of(first, second, owner));
            new PlatformContextProvider(new PlatformContextStorage(contexts));

            var fallback = reverse ? second : first;
            assertTypes(property.types(), fallback, fallback, second, first);
            assertTypes(property.collectionElementTypes(), fallback, first, second, fallback);
        }
    }

    @Test
    void distinguishesNullFromEmptyPropertyFields() throws IOException {
        var property = decodeProperty(encodeProperty(propertyBuilder()
            .name(new ContextName("РусскоеИмя", ""))
            .description(null)
            .sinceVersion("")
            .deprecatedSinceVersion(null)
            .notes("")
            .rawTypes(null)
            .rawCollectionElementTypes(List.of())
            .build()));
        assertThat(property.name().getAlias()).isEmpty();
        assertThat(property.accessMode()).isNull();
        assertThat(property.availabilities()).isEmpty();
        assertThat(property.description()).isNull();
        assertThat(property.sinceVersion()).isEmpty();
        assertThat(property.deprecatedSinceVersion()).isNull();
        assertThat(property.notes()).isEmpty();
        assertThat(property.recommendedReplacements()).isEmpty();
        assertThat(property.seeAlso()).isEmpty();
        assertThat(property.examples()).isEmpty();
        assertThat(property.rawTypes()).isNull();
        assertThat(property.rawCollectionElementTypes()).isEmpty();

        var inverse = decodeProperty(encodeProperty(propertyBuilder()
            .accessMode(AccessMode.READ_WRITE)
            .rawTypes(List.of()).rawCollectionElementTypes(null).build()));
        assertThat(inverse.accessMode()).isEqualTo(AccessMode.READ_WRITE);
        assertThat(inverse.rawTypes()).isEmpty();
        assertThat(inverse.rawCollectionElementTypes()).isNull();
    }

    @Test
    void rejectsUnknownPropertyTagsInvalidPresenceFlagAndTruncation() throws IOException {
        var bytes = encodeProperty(propertyBuilder()
            .availabilities(List.of(Availability.SERVER))
            .build());
        var input = new DataInputStream(new ByteArrayInputStream(bytes));
        SnapshotIO.readString(input);
        SnapshotIO.readString(input);
        var accessIndex = bytes.length - input.available();
        var badAccess = bytes.clone();
        badAccess[accessIndex] = (byte) 255;
        assertThatThrownBy(() -> decodeProperty(badAccess))
            .isInstanceOf(IOException.class).hasMessageContaining("access mode tag");
        var badAvailability = bytes.clone();
        badAvailability[accessIndex + 1 + Integer.BYTES] = 0;
        assertThatThrownBy(() -> decodeProperty(badAvailability))
            .isInstanceOf(IOException.class).hasMessageContaining("availability tag");

        var absentLists = encodeProperty(propertyBuilder().rawCollectionElementTypes(null).build());
        absentLists[absentLists.length - 1] = 2;
        assertThatThrownBy(() -> decodeProperty(absentLists))
            .isInstanceOf(IOException.class).hasMessageContaining("flag");

        var withHref = encodeProperty(propertyBuilder()
            .rawCollectionElementTypes(LinkedTypeNames.append(new ArrayList<>(), NAME, FIRST))
            .build());
        assertThatThrownBy(() -> decodeProperty(Arrays.copyOf(withHref, withHref.length - 1)))
            .isInstanceOf(EOFException.class);
    }

    @Test
    void sharesElementBudgetBetweenPropertyMetadataAndRawNames() throws IOException {
        var property = propertyBuilder().availabilities(List.of(Availability.SERVER))
            .rawCollectionElementTypes(List.of(NAME)).build();
        var output = new DataOutputStream(OutputStream.nullOutputStream());
        var writeBudget = budgetWithOneElementLeft();
        assertThatThrownBy(() -> SnapshotFields.writeProperty(output, property, writeBudget))
            .isInstanceOf(IOException.class).hasMessageContaining("element budget");
        var input = new DataInputStream(new ByteArrayInputStream(encodeProperty(property)));
        var readBudget = budgetWithOneElementLeft();
        assertThatThrownBy(() -> SnapshotFields.readProperty(input, readBudget))
            .isInstanceOf(IOException.class).hasMessageContaining("element budget");
    }

    private static void assertRawPaths(List<String> names, String... paths) {
        assertThat(names).hasSize(paths.length).isInstanceOf(LinkedTypeNames.class);
        var linked = (LinkedTypeNames) names;
        for (int i = 0; i < paths.length; i++) {
            assertThat(names.get(i)).isEqualTo(NAME);
            assertThat(linked.pagePathAt(i)).isEqualTo(paths[i]);
        }
    }

    private static void assertTypes(List<Context> actual, Context... expected) {
        assertThat(actual).hasSize(expected.length);
        for (int i = 0; i < expected.length; i++) {
            assertSame(expected[i], actual.get(i), "slot " + i);
        }
    }

    private static PlatformContextProperty.PlatformContextPropertyBuilder propertyBuilder() {
        return PlatformContextProperty.builder().name(new ContextName("<Имя>", "<Name>")).availabilities(List.of());
    }

    private static byte[] encodeProperty(PlatformContextProperty property) throws IOException {
        var bytes = new ByteArrayOutputStream();
        SnapshotFields.writeProperty(new DataOutputStream(bytes), property, new SnapshotIO.ElementBudget());
        return bytes.toByteArray();
    }

    private static PlatformContextProperty decodeProperty(byte[] bytes) throws IOException {
        var input = new DataInputStream(new ByteArrayInputStream(bytes));
        var property = SnapshotFields.readProperty(input, new SnapshotIO.ElementBudget());
        assertThat(input.read()).isEqualTo(-1);
        return property;
    }

    private static SnapshotIO.ElementBudget budgetWithOneElementLeft() throws IOException {
        var budget = new SnapshotIO.ElementBudget();
        var sink = new DataOutputStream(OutputStream.nullOutputStream());
        int remaining = SnapshotIO.MAX_TOTAL_ELEMENTS - 1;
        while (remaining > 0) {
            int count = Math.min(remaining, SnapshotIO.MAX_COLLECTION_SIZE);
            SnapshotIO.writeCount(sink, count, budget);
            remaining -= count;
        }
        return budget;
    }

    private static byte[] encode(List<String> names) throws IOException {
        var bytes = new ByteArrayOutputStream();
        SnapshotFields.writeRawTypeNames(new DataOutputStream(bytes), names, new SnapshotIO.ElementBudget());
        return bytes.toByteArray();
    }

    private static List<String> decode(byte[] bytes) throws IOException {
        var input = new DataInputStream(new ByteArrayInputStream(bytes));
        var names = SnapshotFields.readRawTypeNames(input, new SnapshotIO.ElementBudget());
        assertThat(input.read()).isEqualTo(-1);
        return names;
    }

    private static PlatformContextType type(ContextName name, String path, List<ContextProperty> properties) {
        return PlatformContextType.builder().name(name).pagePath(path)
            .methods(List.of()).events(List.of()).constructors(List.of()).properties(properties).build();
    }
}
