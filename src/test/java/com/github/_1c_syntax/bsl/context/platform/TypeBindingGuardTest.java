package com.github._1c_syntax.bsl.context.platform;

import com.github._1c_syntax.bsl.context.api.Context;
import com.github._1c_syntax.bsl.context.api.ContextName;
import com.github._1c_syntax.bsl.context.platform.internal.LinkedTypeNames;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

class TypeBindingGuardTest {
    private static final String FIRST = "objects/first/Type.html";
    private static final String SECOND = "objects/second/Type.html";
    private static final String THIRD = "objects/third/Type.html";

    @Test
    void bindWithNullOrEmptyNamesKeepsPreFilledTargetUnchanged() {
        var type = type("Тип", "Type", FIRST);
        var other = type("Другой", "Other", SECOND);
        var target = new ArrayList<Context>();
        target.add(other);
        var index = Map.<String, Context>of("Тип", type);

        TypeBindingIndex.bind(null, target, index);
        assertThat(target).hasSize(1);
        assertSame(other, target.get(0));

        TypeBindingIndex.bind(List.of(), target, index);
        assertThat(target).hasSize(1);
        assertSame(other, target.get(0));
    }

    @Test
    void processRawTypesWithoutRawThroughBuilderIsNoOp() {
        var type = type("Тип", "Type", FIRST);
        var collection = PlatformContextCollection.builder()
            .name(new ContextName("Коллекция", "Collection"))
            .build();

        assertDoesNotThrow(() -> collection.processRawTypes(Map.of("Тип", type)));
        assertThat(collection.collectionElementTypes()).isEmpty();
    }

    @Test
    void linkedNamesKeepPathsBySlotWhenAlternatingUnlinkedAndDuplicateNames() {
        List<String> source = new ArrayList<>();
        assertSame(source, LinkedTypeNames.append(source, "Первый", null));
        var names = LinkedTypeNames.append(source, "Омоним", FIRST);
        assertNotSame(source, names);
        assertThat(source).containsExactly("Первый", "Омоним");
        assertSame(names, LinkedTypeNames.append(names, "БезСсылки", null));
        assertSame(names, LinkedTypeNames.append(names, "Омоним", SECOND));
        assertThat(names.add("ЕщёБезСсылки")).isTrue();

        assertThat(names).containsExactly("Первый", "Омоним", "БезСсылки", "Омоним", "ЕщёБезСсылки");
        assertThat(names).containsExactlyElementsOf(source);
        assertThat(names).isInstanceOf(LinkedTypeNames.class);
        var linked = (LinkedTypeNames) names;
        assertThat(linked.pagePathAt(0)).isNull();
        assertThat(linked.pagePathAt(1)).isEqualTo(FIRST);
        assertThat(linked.pagePathAt(2)).isNull();
        assertThat(linked.pagePathAt(3)).isEqualTo(SECOND);
        assertThat(linked.pagePathAt(4)).isNull();
    }

    @Test
    void bindsSameNameByPathInBothCandidateOrdersWithoutPathLeak() {
        var first = type("Омоним", "Homonym", FIRST);
        var second = type("Омоним", "Homonym", SECOND);
        for (boolean reverse : List.of(false, true)) {
            List<Context> contexts = reverse ? List.of(second, first) : List.of(first, second);
            var index = new TypeBindingIndex(contexts);
            var fallback = reverse ? second : first;

            List<String> raw = new ArrayList<>();
            raw = LinkedTypeNames.append(raw, "Омоним", null);
            raw = LinkedTypeNames.append(raw, "Омоним", SECOND);
            raw = LinkedTypeNames.append(raw, "Омоним", FIRST);
            raw = LinkedTypeNames.append(raw, "Омоним", null);
            raw = LinkedTypeNames.append(raw, "Омоним", THIRD);

            var target = new ArrayList<Context>();
            index.bind(raw, target);

            assertThat(target).hasSize(5);
            assertSame(fallback, target.get(0));
            assertSame(second, target.get(1));
            assertSame(first, target.get(2));
            assertSame(fallback, target.get(3));
            assertSame(fallback, target.get(4));
        }
    }

    @Test
    void replacesEachOwnersRawListWithoutMutatingSharedPaths() throws ReflectiveOperationException {
        var first = type("Омоним", "Homonym", FIRST);
        var second = type("Омоним", "Homonym", SECOND);
        var index = new TypeBindingIndex(List.of(first, second));
        var shared = (LinkedTypeNames) LinkedTypeNames.append(new ArrayList<>(), "Homonym", SECOND);
        var owner = PlatformContextCollection.builder().rawCollectionElementTypes(shared).build();
        var other = PlatformContextCollection.builder().rawCollectionElementTypes(shared).build();
        var field = PlatformContextCollection.class.getDeclaredField("rawCollectionElementTypes");
        field.setAccessible(true);

        assertSame(first, index.firstByName().get("Homonym"));
        assertThrows(UnsupportedOperationException.class, () -> index.firstByName().put("Homonym", second));
        owner.bindRawTypes(index);
        assertSame(second, owner.collectionElementTypes().getFirst());
        assertSame(shared, field.get(other));
        assertThat(shared.pagePathAt(0)).isEqualTo(SECOND);
        other.bindRawTypes(index);
        assertSame(second, other.collectionElementTypes().getFirst());
        for (var collection : List.of(owner, other)) {
            var raw = field.get(collection);
            assertNotSame(shared, raw);
            assertThat(raw).isInstanceOf(ArrayList.class).isEqualTo(List.of("Homonym"));
        }
    }

    @Test
    void protectedMapAdapterKeepsSuppliedNameLookup() {
        var first = type("Омоним", "Homonym", FIRST);
        var index = new TreeMap<String, Context>(String.CASE_INSENSITIVE_ORDER);
        index.put("Homonym", first);
        var raw = LinkedTypeNames.append(new ArrayList<>(), "HOMONYM", SECOND);
        var owner = PlatformContextSignatureParameter.builder().rawTypes(raw).build();

        owner.processRawTypes(index);

        assertSame(first, owner.types().getFirst());
    }

    private static PlatformContextType type(String name, String alias, String pagePath) {
        return PlatformContextType.builder()
            .name(new ContextName(name, alias))
            .pagePath(pagePath)
            .build();
    }
}
