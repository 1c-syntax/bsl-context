package com.github._1c_syntax.bsl.context.platform.hbk;

import com.github._1c_syntax.bsl.context.api.Context;
import com.github._1c_syntax.bsl.context.api.ContextCollection;
import com.github._1c_syntax.bsl.context.api.ContextEnum;
import com.github._1c_syntax.bsl.context.platform.PlatformContextCollection;
import com.github._1c_syntax.bsl.context.platform.PlatformContextEnum;
import com.github._1c_syntax.bsl.context.platform.PlatformContextProvider;
import com.github._1c_syntax.bsl.context.platform.PlatformContextType;
import com.github._1c_syntax.bsl.context.platform.internal.LinkedTypeNames;
import com.github._1c_syntax.bsl.context.platform.internal.PlatformContextStorage;
import com.github._1c_syntax.bsl.context.platform.primitive.AnyRefType;
import com.github.eightm.lib.DoubleLanguageString;
import com.github.eightm.lib.Page;
import com.github.eightm.lib.TableOfContent;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;

class TypeHrefBindingTest {
    private static final String FIRST = "objects/First.html";
    private static final String SECOND = "objects/Second.html";
    private static final String OWNER = "objects/Owner.html";
    private static final String SCHEME = "v8help://SyntaxHelperContext/";

    @Test
    void sharesNormalizedTypePathsAcrossPagesWithinOneParser() {
        var prop = "objects/owner/properties/Property.html";
        var method = "objects/owner/methods/Method.html";
        var source = new PageSource.InMemory(Map.of(
            OWNER, ("""
                <p class="V8SH_chapter">Элементы коллекции:</p>
                %s<br>
                """.formatted(link("/objects\\Second.html", "Омоним"))).getBytes(StandardCharsets.UTF_8),
            prop, ("""
                <p class="V8SH_chapter">Описание:</p>
                Тип: %s.<br>
                Элементами коллекции являются объекты типа %s.
                """.formatted(link(SECOND, "Омоним"), link(SECOND, "Омоним"))).getBytes(StandardCharsets.UTF_8),
            method, ("""
                <p class="V8SH_chapter">Возвращаемое значение:</p>
                Тип: %s.<br>
                """.formatted(link(SECOND, "Омоним"))).getBytes(StandardCharsets.UTF_8)));
        var parser = new HtmlParser(source);
        var propertyPage = page("Свойство", "Property", prop);
        var property = parser.parsePropertyPage(propertyPage);
        var collection = parser.parseTypePage(page("Владелец", "Owner", OWNER)).getCollectionInfo();
        var result = parser.parseMethodPage(page("Метод", "Method", method));

        var canonical = ((LinkedTypeNames) property.getTypes()).pagePathAt(0);
        assertThat(canonical).isEqualTo(SECOND);
        assertSame(canonical, ((LinkedTypeNames) property.getRawCollectionElementTypes()).pagePathAt(0));
        assertSame(canonical, ((LinkedTypeNames) collection.rawElementTypes()).pagePathAt(0));
        assertSame(canonical, ((LinkedTypeNames) result.getReturnValues()).pagePathAt(0));
        var independent = new HtmlParser(source).parsePropertyPage(propertyPage);
        assertNotSame(canonical, ((LinkedTypeNames) independent.getTypes()).pagePathAt(0));
    }

    @Test
    void bindsAllTypeSlotsByHtmlHrefRegardlessOfCandidateOrder() throws ReflectiveOperationException {
        var prop = "objects/owner/properties/Property.html";
        var form = "objects/owner/formparams/Parameter.html";
        var method = "objects/owner/methods/Method.html";
        var event = "objects/owner/events/Event.html";
        var ctor = "objects/owner/ctors/Constructor.html";
        var value = "objects/second/properties/Value.html";
        // В TOC ключи не пересекаются: коллизия возникает только из заголовков HTML.
        var pages = List.of(
            page("СтароеИмя1", "OldName1", FIRST),
            page("СтароеИмя2", "OldName2", SECOND, page("Значение", "Value", value)),
            page("Владелец", "Owner", OWNER,
                page("Свойства", "Properties", "", page("Свойство", "Property", prop)),
                page("Параметры формы", "Form parameters", "", page("ПарамФормы", "Parameter", form)),
                page("Методы", "Methods", "", page("Метод", "Method", method)),
                page("События", "Events", "", page("Событие", "Event", event)),
                page("Конструкторы", "Constructors", "", page("Конструктор", "Constructor", ctor))));

        var firstLink = link(FIRST, "Омоним");
        var secondLink = link("/objects\\Second.html", "Омоним");
        var html = Map.of(
            FIRST, title("Омоним (Homonym)") + """
                <p class="V8SH_chapter">Элементы коллекции:</p>
                %s, %s, %s<br>При обходе выбираются %s.
                """.formatted(secondLink, firstLink, secondLink, firstLink),
            SECOND, title("Омоним (Homonym)") + """
                <p class="V8SH_chapter">Описание:</p>
                Значения этого набора имеют тип Владелец.
                """,
            value, title("Значение (Value)"),
            OWNER, title("Владелец (Owner)"),
            prop, """
                <p class="V8SH_chapter">Описание:</p>
                Тип: %s, %s, %s, %s, <a href="https://invalid/%s%s">Омоним</a>, <a>Омоним</a>.<br>
                Элементами коллекции являются объекты типа %s.
                """.formatted(secondLink, link(SECOND, "Несуществующий"), link(FIRST, "Homonym"),
                link(OWNER, "Омоним"), SCHEME, SECOND, secondLink),
            form, """
                <p class="V8SH_chapter">Description:</p>
                Type: <span><b>%s</b><span>.</span></span><br>
                """.formatted(link(SECOND, "Homonym")),
            method, """
                <p class="V8SH_chapter">Синтаксис:</p>Метод(&lt;Параметр&gt;)
                <p class="V8SH_chapter">Параметры:</p>\
                <div class="V8SH_rubric"><p>&lt;Параметр&gt; (обязательный)</p></div>
                Тип: %s.<br>
                <p class="V8SH_chapter">Возвращаемое значение:</p>
                Тип: %s%s, <a>Омоним</a>, Омоним.<br>
                """.formatted(secondLink, secondLink, firstLink),
            event, """
                <p class="V8SH_chapter">Параметры:</p>
                <div class="V8SH_rubric"><p>&lt;Параметр&gt;</p></div>
                Тип: <span>%s<br>Описание параметра события.</span>
                """.formatted(secondLink),
            ctor, """
                <p class="V8SH_chapter">Синтаксис:</p>Новый Владелец(&lt;Параметр&gt;)
                <p class="V8SH_chapter">Параметры:</p>\
                <div class="V8SH_rubric"><p>&lt;Параметр&gt; (обязательный)</p></div>
                Тип: %s.<br>
                """.formatted(firstLink));

        for (boolean reverse : List.of(false, true)) {
            var contexts = parse(pages, html);
            var first = byPath(contexts, FIRST);
            var second = byPath(contexts, SECOND);
            var owner = (PlatformContextType) byPath(contexts, OWNER);
            var fallback = reverse ? second : first;
            var provider = bind(contexts, reverse);

            assertThat(second).isInstanceOf(ContextEnum.class);
            assertThat(((ContextEnum) second).valueType().orElseThrow().getAlias()).isEqualTo("Owner");
            assertSame(fallback, provider.getContextByName("HOMONYM").orElseThrow());
            assertTypes(provider.getContextsByName("homonym"), fallback, reverse ? first : second);

            var property = owner.properties().getFirst();
            assertTypes(property.types(), second, first, fallback, fallback, fallback);
            assertTypes(property.collectionElementTypes(), second);
            assertTypes(((ContextCollection) first).collectionElementTypes(), second, first, second);
            assertTypes(owner.formParameters().getFirst().types(), second);
            var parsedMethod = owner.methods().getFirst();
            var eventParameter = owner.events().getFirst().signatures().getFirst().parameters().getFirst();
            assertTypes(parsedMethod.returnValues(), second, first, fallback, fallback);
            assertTypes(parsedMethod.signatures().getFirst().parameters().getFirst().types(), second);
            assertTypes(eventParameter.types(), second);
            assertThat(eventParameter.description()).contains("Описание параметра события.");
            assertTypes(owner.constructors().getFirst().parameters().getFirst().types(), first);
            assertNamesOnly(first, "rawCollectionElementTypes", "Омоним", "Омоним", "Омоним");
            assertNamesOnly(property, "rawTypes", "Омоним", "Несуществующий", "Homonym", "Омоним", "Омоним", "Омоним");
            assertNamesOnly(property, "rawCollectionElementTypes", "Омоним");
            assertNamesOnly(owner.formParameters().getFirst(), "rawTypes", "Homonym");
            assertNamesOnly(parsedMethod, "rawReturnValues", "Омоним", "Омоним", "Омоним", "Омоним");
            assertNamesOnly(parsedMethod.signatures().getFirst().parameters().getFirst(), "rawTypes", "Омоним");
            assertNamesOnly(eventParameter, "rawTypes", "Омоним");
            assertNamesOnly(owner.constructors().getFirst().parameters().getFirst(), "rawTypes", "Омоним");
        }
    }

    @Test
    void fallsBackWhenTwoDistinctCandidatesShareTheTargetPath() throws ReflectiveOperationException {
        var prop = "objects/owner/properties/Property.html";
        var pages = List.of(
            page("Ключ", "Key", FIRST),
            page("ПервыйДубль", "Key", SECOND),
            page("ВторойДубль", "Key", SECOND),
            page("Владелец", "Owner", OWNER,
                page("Свойства", "Properties", "", page("Свойство", "Property", prop))));
        var html = Map.of(
            FIRST, title("Ключ (Key)"),
            SECOND, title("Общий заголовок (Common heading)"),
            OWNER, title("Владелец (Owner)"),
            prop, "<p class=\"V8SH_chapter\">Описание:</p>Тип: " + link(SECOND, "Key") + ".<br>");
        var contexts = parse(pages, html);
        assertThat(contexts.stream().filter(c -> SECOND.equals(path(c)))).hasSize(2);
        var first = byPath(contexts, FIRST);
        var owner = (PlatformContextType) byPath(contexts, OWNER);
        bind(contexts, false);

        assertTypes(owner.properties().getFirst().types(), first);
    }

    @Test
    void repeatedCandidateIdentityDoesNotMakeHrefAmbiguous() throws ReflectiveOperationException {
        var prop = "objects/owner/properties/Property.html";
        var pages = List.of(page("Предыдущий", "Key", FIRST), page("Key", "Key", SECOND),
            page("Владелец", "Owner", OWNER,
                page("Свойства", "Properties", "", page("Свойство", "Property", prop))));
        var html = Map.of(
            FIRST, title("Предыдущий (Key)"),
            SECOND, title("Key (Key)"),
            OWNER, title("Владелец (Owner)"),
            prop, "<p class=\"V8SH_chapter\">Описание:</p>Тип: " + link(SECOND, "Key") + ".<br>");
        var contexts = parse(pages, html);
        var target = byPath(contexts, SECOND);
        contexts.add(target);
        bind(contexts, false);

        var owner = (PlatformContextType) byPath(contexts, OWNER);
        assertTypes(owner.properties().getFirst().types(), target);
    }

    @Test
    void doesNotUseAnHrefFromPartOfACompositeResultOrFromThePreviousResult()
        throws ReflectiveOperationException {
        var method = "objects/owner/methods/Method.html";
        var pages = List.of(page("СтароеИмя1", "OldName1", FIRST), page("СтароеИмя2", "OldName2", SECOND),
            page("Владелец", "Owner", OWNER,
                page("Методы", "Methods", "", page("Метод", "Method", method))));
        var genericName = "Омоним.<Имя>";
        var genericTitle = title("Омоним.&lt;Имя&gt; (Homonym)");
        var html = Map.of(FIRST, genericTitle, SECOND, genericTitle, OWNER, title("Владелец (Owner)"),
            method, """
                <p class="V8SH_chapter">Возвращаемое значение:</p>
                Тип: %s, %s<span>&lt;</span>%s<span>&gt;</span>, Омоним.&lt;Имя&gt;.<br>
                Тип: <a>Омоним.&lt;Имя&gt;</a>.<br>
                """.formatted(link(SECOND, "Омоним.&lt;Имя&gt;"), link(SECOND, "Омоним."),
                link(SECOND, "Имя")));

        for (boolean reverse : List.of(false, true)) {
            var contexts = parse(pages, html);
            var first = byPath(contexts, FIRST);
            var second = byPath(contexts, SECOND);
            var fallback = reverse ? second : first;
            bind(contexts, reverse);
            assertThat(first.name().getName()).isEqualTo(genericName);
            var owner = (PlatformContextType) byPath(contexts, OWNER);
            assertTypes(owner.methods().getFirst().returnValues(), second, fallback, fallback, fallback);
        }
    }

    @Test
    void bindsLinkedTypeWithTrailingDotsInLinkText() throws ReflectiveOperationException {
        var method = "objects/owner/methods/Method.html";
        var pages = List.of(page("Тип", "Type", FIRST), page("Тип", "Type", SECOND),
            page("Владелец", "Owner", OWNER,
                page("Методы", "Methods", "", page("Метод", "Method", method))));
        var html = Map.of(
            FIRST, title("Тип (Type)"),
            SECOND, title("Тип (Type)"),
            OWNER, title("Владелец (Owner)"),
            method, """
                <p class="V8SH_chapter">Возвращаемое значение:</p>
                Тип: %s.<br>
                """.formatted(link(SECOND, "Тип.")));
        var contexts = parse(pages, html);
        var second = byPath(contexts, SECOND);
        bind(contexts, false);

        var owner = (PlatformContextType) byPath(contexts, OWNER);
        assertTypes(owner.methods().getFirst().returnValues(), second);
    }

    @Test
    void keepsSingleNestedLinkWithPunctuationAndAnyRefButRejectsSecondLinkInSameName() {
        var method = "objects/owner/methods/Method.html";
        var html = """
            <p class="V8SH_chapter">Returned value:</p>
            Type: <span><b>%s</b><span></span><span>.</span>, %s, %s<span>.</span>%s<br>
            Tail <i>description</i>.</span>
            """.formatted(link(SECOND, "Homonym"), link(FIRST, "Any reference"),
            link(SECOND, "Homonym"), link(FIRST, "."));
        var parser = new HtmlParser(new PageSource.InMemory(Map.of(method, html.getBytes(StandardCharsets.UTF_8))));

        var parsed = parser.parseMethodPage(page("Метод", "Method", method));

        assertThat(parsed.getReturnValues()).containsExactly("Homonym", AnyRefType.NAME.getAlias(), "Homonym");
        var names = (LinkedTypeNames) parsed.getReturnValues();
        assertThat(names.pagePathAt(0)).isEqualTo(SECOND);
        assertThat(names.pagePathAt(1)).isEqualTo(FIRST);
        assertThat(names.pagePathAt(2)).isNull();
        assertThat(parsed.getReturnValueDescription()).contains("Tail description.");
    }

    private static void assertNamesOnly(Object owner, String fieldName, String... names)
        throws ReflectiveOperationException {
        var field = owner.getClass().getDeclaredField(fieldName);
        field.setAccessible(true);
        assertThat(field.get(owner)).isNotInstanceOf(LinkedTypeNames.class).isEqualTo(List.of(names));
    }

    private static List<Context> parse(List<Page> pages, Map<String, String> html)
        throws ReflectiveOperationException {
        // У зависимости нет публичного конструктора TOC из списка страниц.
        // Подставляем только синтетическое оглавление, весь разбор HTML — штатный.
        var constructor = TableOfContent.class.getDeclaredConstructor();
        constructor.setAccessible(true);
        var toc = constructor.newInstance();
        var field = TableOfContent.class.getDeclaredField("pages");
        field.setAccessible(true);
        field.set(toc, pages);
        var data = html.entrySet().stream().collect(Collectors.toMap(Map.Entry::getKey,
            entry -> ("<html><body>" + entry.getValue() + "</body></html>").getBytes(StandardCharsets.UTF_8)));
        return new HbkTreeParser(new PageSource.InMemory(data)).parse(toc);
    }

    private static PlatformContextProvider bind(List<Context> contexts, boolean reverse) {
        // Не полагаемся на порядок параллельного обхода HbkTreeParser.
        var order = Comparator.comparing(TypeHrefBindingTest::path);
        contexts.sort(reverse ? order.reversed() : order);
        return new PlatformContextProvider(new PlatformContextStorage(contexts));
    }

    private static Page page(String name, String alias, String path, Page... children) {
        return new Page(new DoubleLanguageString(alias, name), path, List.of(children));
    }

    private static String title(String text) {
        return "<h1 class=\"V8SH_pagetitle\">" + text + "</h1>";
    }

    private static String link(String path, String text) {
        return "<a href=\"" + SCHEME + path + "\">" + text + "</a>";
    }

    private static Context byPath(List<Context> contexts, String pagePath) {
        return contexts.stream().filter(c -> pagePath.equals(path(c))).findFirst().orElseThrow();
    }

    private static String path(Context context) {
        return switch (context) {
            case PlatformContextType type -> type.pagePath();
            case PlatformContextCollection collection -> collection.pagePath();
            case PlatformContextEnum enumeration -> enumeration.pagePath();
            default -> "";
        };
    }

    private static void assertTypes(List<Context> actual, Context... expected) {
        assertThat(actual).hasSize(expected.length);
        for (int i = 0; i < expected.length; i++) {
            assertSame(expected[i], actual.get(i), "slot " + i);
        }
    }
}
