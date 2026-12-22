package com.github._1c_syntax.bsl.context.platform.hbk;

import com.github._1c_syntax.bsl.context.api.Context;
import com.github._1c_syntax.bsl.context.api.ContextEnum;
import com.github._1c_syntax.bsl.context.api.ContextKind;
import com.github._1c_syntax.bsl.context.api.ContextName;
import com.github._1c_syntax.bsl.context.platform.PlatformContextEnum;
import com.github._1c_syntax.bsl.context.platform.PlatformContextType;
import com.github._1c_syntax.bsl.context.platform.PlatformGlobalContext;
import com.github._1c_syntax.bsl.context.platform.internal.PlatformContextStorage;
import com.github._1c_syntax.bsl.context.platform.primitive.ArbitraryType;
import com.github.eightm.lib.DoubleLanguageString;
import com.github.eightm.lib.Page;
import com.github.eightm.lib.TableOfContent;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ForkJoinPool;
import java.util.concurrent.ForkJoinWorkerThread;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

class HbkTreeParserTest {

    private static final long SYNC_TIMEOUT_SECONDS = 5;
    private static final long POOL_TIMEOUT_SECONDS = 15;

    @TempDir
    Path tempDir;

    // --- параллелизм и порядок выдачи ---

    @Test
    void parallelTasksCompleteReverseButContextsFollowTocOrder() throws Exception {
        var tree = toc(
            chunk(1, 0, "Альфа", "Alpha", "A.html"),
            chunk(2, 0, "Бета", "Beta", "B.html"));

        var aOpened = new CountDownLatch(1);
        var bOpened = new CountDownLatch(1);
        var bBuilt = new CountDownLatch(1);
        var events = Collections.synchronizedList(new ArrayList<String>());
        Set<Thread> openers = ConcurrentHashMap.newKeySet();

        PageSource source = new PageSource() {
            @Override
            public InputStream open(String relativePath) throws IOException {
                var path = PageSource.normalize(relativePath);
                openers.add(Thread.currentThread());
                if ("A.html".equals(path)) {
                    events.add("A.open");
                    aOpened.countDown();
                    await(bOpened, "B open");
                    // Ждём готовый результат B (seam построителя). В
                    // негативном контроле B к этому моменту уже опубликован
                    // воркером, поэтому порядок выдачи детерминирован.
                    await(bBuilt, "B built");
                    events.add("A.parse");
                    return new ByteArrayInputStream(bytes(typeHtml("Альфа", "Alpha")));
                }
                if ("B.html".equals(path)) {
                    events.add("B.open");
                    bOpened.countDown();
                    await(aOpened, "A open");
                    events.add("B.parse");
                    return new ByteArrayInputStream(bytes(typeHtml("Бета", "Beta")));
                }
                throw new IOException("unexpected page: " + path);
            }
        };

        HbkTreeParser.TaskBuiltHook hook = path -> {
            if ("B.html".equals(path)) {
                events.add("B.built");
                bBuilt.countDown();
            } else if ("A.html".equals(path)) {
                awaitUnchecked(bBuilt, "B built in hook");
            }
        };

        var pool = new ForkJoinPool(2);
        List<Context> contexts;
        try {
            var parser = new HbkTreeParser(source, hook);
            var future = pool.submit(() -> parser.parse(tree));
            contexts = future.get(POOL_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } finally {
            pool.shutdownNow();
            assertThat(pool.awaitTermination(SYNC_TIMEOUT_SECONDS, TimeUnit.SECONDS)).isTrue();
        }

        // Оба разбора стартовали до завершения любого из них — реальный
        // параллелизм на двух потоках выделенного пула.
        assertThat(openers).hasSize(2);
        assertThat(openers).allSatisfy(thread -> {
            assertThat(thread).isInstanceOf(ForkJoinWorkerThread.class);
            assertThat(((ForkJoinWorkerThread) thread).getPool()).isSameAs(pool);
        });
        assertThat(events).contains("A.open", "B.open", "B.parse", "B.built", "A.parse");
        assertThat(events.indexOf("B.built")).isLessThan(events.indexOf("A.parse"));

        // Результат B готов (в негативном контроле — и опубликован) раньше
        // A, но контексты всё равно в порядке TOC.
        var pagesStart = assertBuiltInsAt(contexts, 0, builtInTypes());
        assertThat(contexts.subList(pagesStart, contexts.size()))
            .extracting(c -> c.name().getName())
            .containsExactly("Альфа", "Бета");
    }

    // --- порядок оглавления: вложенность, дубли, омонимы, global, enum ---

    @Test
    void nestedRubricsCatalogsDuplicatesHomonymsGlobalAndEnumKeepTocOrder() throws Exception {
        var tree = toc(
            chunk(1, 0, "Рубрика", "Rubric", ""),
            chunk(2, 1, "Каталог", "Catalog", "catalog1.html"),
            chunk(3, 2, "Вложенный", "Nested", "Nested.html"),
            chunk(4, 1, "ПослеКаталога", "AfterCatalog", "After.html"),
            chunk(5, 0, "Глобальный контекст", "Global context", "Global context.html"),
            chunk(6, 0, "Элемент", "Element", "Plain.html"),
            chunk(7, 0, "Перечисление", "Enum", "Enum.html"),
            chunk(8, 7, "Значение", "Value", "Enum/properties/Val.html"),
            chunk(9, 0, "Старое", "Old", "Dup.html"),
            chunk(10, 0, "Новое", "New", "Dup.html"),
            chunk(11, 0, "Омоним", "Homonym", "H1.html"),
            chunk(12, 0, "Омоним", "Homonym", "H2.html"));

        var source = new PageSource.InMemory(Map.of(
            normalizeKey("Nested.html"), bytes(typeHtml("Вложенный", "Nested")),
            normalizeKey("After.html"), bytes(typeHtml("ПослеКаталога", "AfterCatalog")),
            normalizeKey("Global context.html"), bytes("<html><body><HR></body></html>"),
            normalizeKey("Plain.html"), bytes(typeHtml("Элемент", "Element")),
            normalizeKey("Enum.html"), bytes(typeHtml("Перечисление", "Enum")),
            normalizeKey("Enum/properties/Val.html"),
                bytes("<html><body><h1 class=\"V8SH_pagetitle\">Значение (Value)</h1><HR></body></html>"),
            normalizeKey("Dup.html"), bytes(typeHtml("Заголовок страницы", "Page title")),
            normalizeKey("H1.html"), bytes(typeHtml("Омоним", "Homonym")),
            normalizeKey("H2.html"), bytes(typeHtml("Омоним", "Homonym"))));

        var contexts = new HbkTreeParser(source).parse(tree);

        var pagesStart = assertBuiltInsAt(contexts, 0, builtInTypes());
        var named = contexts.subList(pagesStart, contexts.size());
        assertThat(named)
            .extracting(c -> c.name().getName())
            .containsExactly(
                "Вложенный",
                "ПослеКаталога",
                "Глобальный контекст",
                "Элемент",
                "Перечисление",
                "Старое",
                "Новое",
                "Омоним",
                "Омоним");

        var global = named.stream().filter(PlatformGlobalContext.class::isInstance).findFirst().orElseThrow();
        assertThat(global.kind()).isEqualTo(ContextKind.GLOBAL_CONTEXT);

        var enumContext = named.stream().filter(ContextEnum.class::isInstance).findFirst().orElseThrow();
        assertThat(enumContext).isInstanceOf(PlatformContextEnum.class);
        assertThat(((ContextEnum) enumContext).values())
            .extracting(v -> v.name().getName())
            .containsExactly("Значение");

        // Дубли пути не дедуплицируются: оба узла дали отдельные контексты,
        // и при nodesPerPage > 1 имена взяты из оглавления.
        var duplicates = named.stream()
            .filter(PlatformContextType.class::isInstance)
            .map(PlatformContextType.class::cast)
            .filter(c -> "Dup.html".equals(c.pagePath()))
            .toList();
        assertThat(duplicates)
            .extracting(c -> c.name().getName())
            .containsExactly("Старое", "Новое");

        // Первый омоним по оглавлению побеждает в storage, все омонимы в порядке TOC.
        var storage = new PlatformContextStorage(new ArrayList<>(contexts));
        assertThat(storage.getGlobalContext()).isSameAs(global);
        assertThat(storage.getContexts()).doesNotContain(global);
        var homonyms = storage.getContextsByName("Омоним");
        assertThat(homonyms).hasSize(2);
        assertThat(homonyms)
            .extracting(c -> ((PlatformContextType) c).pagePath())
            .containsExactly("H1.html", "H2.html");
        assertThat(storage.getContextByName("Омоним")).get().isSameAs(homonyms.get(0));
    }

    // --- таблицы запросов: true/false/null и наследование ближайшего значения ---

    @Test
    void queryTablesKeepSeparateOrderAndNearestThreeStateCorrespondence() throws Exception {
        var tree = toc(
            chunk(1, 0, "Таблицы регистра бухгалтерии (с поддержкой корреспонденции)",
                "Accounting Register Tables (with correspondence support)", ""),
            chunk(2, 1, "QTTrue1", "QTTrue1", "tables/true1.html"),
            chunk(3, 1, "Вложенная рубрика", "Nested rubric", ""),
            chunk(4, 3, "QTTrueInherited", "QTTrueInherited", "tables/trueInherited.html"),
            chunk(5, 1, "Без поддержки корреспонденции", "Without correspondence support", ""),
            chunk(6, 5, "QTFalse1", "QTFalse1", "tables/false1.html"),
            chunk(7, 5, "Каталог", "Catalog", "catalog5.html"),
            chunk(8, 7, "QTFalseNested", "QTFalseNested", "tables/falseNested.html"),
            chunk(9, 0, "Таблицы регистра бухгалтерии (без поддержки корреспонденции)",
                "Accounting Register Tables (without correspondence support)", ""),
            chunk(10, 9, "QTFalse2", "QTFalse2", "tables/false2.html"),
            chunk(11, 9, "Таблицы регистра бухгалтерии (с поддержкой корреспонденции)",
                "Accounting Register Tables (with correspondence support)", ""),
            chunk(12, 11, "QTTrueOverride", "QTTrueOverride", "tables/trueOverride.html"),
            chunk(13, 0, "QTNull", "QTNull", "tables/null.html"));

        var source = new PageSource.InMemory(Map.of(
            normalizeKey("tables/true1.html"), bytes(queryHtml("QTTrue1")),
            normalizeKey("tables/trueInherited.html"), bytes(queryHtml("QTTrueInherited")),
            normalizeKey("tables/false1.html"), bytes(queryHtml("QTFalse1")),
            normalizeKey("tables/falseNested.html"), bytes(queryHtml("QTFalseNested")),
            normalizeKey("tables/false2.html"), bytes(queryHtml("QTFalse2")),
            normalizeKey("tables/trueOverride.html"), bytes(queryHtml("QTTrueOverride")),
            normalizeKey("tables/null.html"), bytes(queryHtml("QTNull"))));

        var parser = new HbkTreeParser(source);
        var contexts = parser.parse(tree);

        assertThat(contexts)
            .extracting(Context::getClass)
            .containsExactlyElementsOf(builtInTypes());
        var tables = parser.getQueryTables();
        assertThat(tables)
            .extracting(t -> t.name().getName())
            .containsExactly(
                "QTTrue1", "QTTrueInherited", "QTFalse1", "QTFalseNested",
                "QTFalse2", "QTTrueOverride", "QTNull");
        assertThat(tables)
            .extracting(t -> t.correspondence().orElse(null))
            .containsExactly(
                Boolean.TRUE, Boolean.TRUE, Boolean.FALSE, Boolean.FALSE,
                Boolean.FALSE, Boolean.TRUE, null);
    }

    // --- extras, встроенные типы и повторный parse ---

    @Test
    void extrasKeepIdentityAndRepeatedParseStillAppendsInOrder() throws Exception {
        var tree = toc(
            chunk(1, 0, "Альфа", "Alpha", "A.html"),
            chunk(2, 0, "Бета", "Beta", "B.html"));
        // Полный заголовок страницы отличается от сокращённого имени в TOC:
        // в обоих проходах имя должно браться со страницы, а не из TOC.
        var source = new PageSource.InMemory(Map.of(
            normalizeKey("A.html"), bytes(typeHtml("Альфа полное", "Alpha full")),
            normalizeKey("B.html"), bytes(typeHtml("Бета", "Beta"))));
        var extra = PlatformContextType.builder()
            .name(new ContextName("Экстра", "Extra"))
            .methods(Collections.emptyList())
            .properties(Collections.emptyList())
            .events(Collections.emptyList())
            .constructors(Collections.emptyList())
            .build();
        var parser = new HbkTreeParser(source);
        var builtIns = builtInTypes();

        var first = parser.parse(tree, List.of(extra));
        var firstExtraIndex = assertBuiltInsAt(first, 0, builtIns);
        assertThat(first.get(firstExtraIndex)).isSameAs(extra);
        assertThat(first.subList(firstExtraIndex + 1, first.size()))
            .extracting(c -> c.name().getName())
            .containsExactly("Альфа полное", "Бета");
        var firstBlock = List.copyOf(first);

        var second = parser.parse(tree, List.of(extra));
        assertThat(second).isSameAs(first);
        for (int i = 0; i < firstBlock.size(); i++) {
            assertThat(second.get(i)).isSameAs(firstBlock.get(i));
        }
        var secondExtraIndex = assertBuiltInsAt(second, firstBlock.size(), builtIns);
        assertThat(second.get(secondExtraIndex)).isSameAs(extra);
        assertThat(second.subList(secondExtraIndex + 1, second.size()))
            .extracting(c -> c.name().getName())
            .containsExactly("Альфа полное", "Бета");
    }

    // --- прямые вызовы visitor-методов и совместимость override ---

    @Test
    void directVisitorCallsAndSubclassOverridesStillWork() throws Exception {
        var source = new PageSource.InMemory(Map.of(
            normalizeKey("Direct.html"), bytes(typeHtml("Direct", "Direct")),
            normalizeKey("Global context.html"), bytes("<html><body><HR></body></html>"),
            normalizeKey("Tree.html"), bytes(typeHtml("Tree", "Tree"))));

        var directParser = new HbkTreeParser(source);
        var direct = new Page(new DoubleLanguageString("Direct", "Direct"), "Direct.html", List.of());
        var global = new Page(new DoubleLanguageString("Global context", "Global context"),
            "Global context.html", List.of());
        directParser.visitTypePage(direct);
        directParser.visitGlobalContextPage(global);
        var contexts = directParser.parse(toc(chunk(1, 0, "Tree", "Tree", "Tree.html")));
        var builtIns = builtInTypes();
        assertThat(contexts.get(0).name().getName()).isEqualTo("Direct");
        assertThat(contexts.get(1)).isInstanceOf(PlatformGlobalContext.class);
        var pagesStart = assertBuiltInsAt(contexts, 2, builtIns);
        assertThat(contexts.subList(pagesStart, contexts.size()))
            .extracting(c -> c.name().getName())
            .containsExactly("Tree");

        var overrideTree = toc(
            chunk(1, 0, "Первый", "First", "First.html"),
            chunk(2, 0, "Глобальный контекст", "Global context", "Global context.html"),
            chunk(3, 0, "Второй", "Second", "Second.html"));
        var overrideSource = new PageSource.InMemory(Map.of(
            normalizeKey("First.html"), bytes(typeHtml("Первый", "First")),
            normalizeKey("Global context.html"), bytes("<html><body><HR></body></html>"),
            normalizeKey("Second.html"), bytes(typeHtml("Второй", "Second"))));
        var recordingParser = new RecordingParser(overrideSource);
        var overrideContexts = recordingParser.parse(overrideTree);

        assertThat(recordingParser.visitedTypes).containsExactly("First.html", "Second.html");
        assertThat(recordingParser.visitedGlobals).containsExactly("Global context.html");
        var overridePagesStart = assertBuiltInsAt(overrideContexts, 0, builtIns);
        assertThat(overrideContexts.subList(overridePagesStart, overrideContexts.size()))
            .extracting(c -> c.name().getName())
            .containsExactly("Первый", "Глобальный контекст", "Второй");
    }

    private static List<Class<? extends Context>> builtInTypes() throws IOException {
        // Формат TOC требует хотя бы один узел; рубрика без пути не даёт страниц.
        var noPages = toc(chunk(1, 0, "Рубрика", "Rubric", ""));
        var parser = new HbkTreeParser(path -> {
            throw new AssertionError("unexpected page: " + path);
        });
        var builtIns = parser.parse(noPages);
        var arbitrary = ArbitraryType.class.getSimpleName();
        assertThat(builtIns.stream().map(c -> c.getClass().getSimpleName()).toList())
            .isIn(List.of(arbitrary), List.of(arbitrary, "AnyRefType"));
        return builtIns.stream().<Class<? extends Context>>map(Context::getClass).toList();
    }

    private static int assertBuiltInsAt(List<Context> contexts, int start, List<Class<? extends Context>> types) {
        var end = start + types.size();
        assertThat(contexts.subList(start, end))
            .extracting(Context::getClass)
            .containsExactlyElementsOf(types);
        return end;
    }

    private static final class RecordingParser extends HbkTreeParser {
        final List<String> visitedTypes = new ArrayList<>();
        final List<String> visitedGlobals = new ArrayList<>();

        RecordingParser(PageSource source) {
            super(source);
        }

        @Override
        public void visitTypePage(Page page) {
            visitedTypes.add(page.htmlPath());
            super.visitTypePage(page);
        }

        @Override
        public void visitGlobalContextPage(Page page) {
            visitedGlobals.add(page.htmlPath());
            super.visitGlobalContextPage(page);
        }
    }

    private static byte[] bytes(String html) {
        return html.getBytes(StandardCharsets.UTF_8);
    }

    private static String normalizeKey(String path) {
        return PageSource.normalize(path);
    }

    private static String typeHtml(String ru, String en) {
        return "<html><body><h1 class=\"V8SH_pagetitle\">" + ru + " (" + en + ")</h1>"
            + "<p class=\"V8SH_chapter\">Описание:</p><p>Описание " + ru + ".</p><HR></body></html>";
    }

    private static String queryHtml(String name) {
        return "<html><body><h1 class=\"V8SH_pagetitle\">" + name + " (" + name + ")</h1>"
            + "<p class=\"V8SH_chapter\">Синтаксис</p>" + name
            + "<p class=\"V8SH_chapter\">Описание:</p><p>Таблица " + name + ".</p><HR></body></html>";
    }

    private static String chunk(int id, int parentId, String ru, String en, String htmlPath) {
        return "{" + id + "," + parentId + ",0,{0,0,{1,0,{\"ru\",\"" + ru
            + "\"},{\"en\",\"" + en + "\"}},\"" + htmlPath + "\"}}";
    }

    private static TableOfContent toc(String... chunks) throws IOException {
        var file = Files.createTempFile("hbk-toc-", ".txt");
        try {
            Files.writeString(file, "{1," + String.join(",", chunks) + "}", StandardCharsets.UTF_8);
            return TableOfContent.readTableOfContent(file);
        } finally {
            Files.deleteIfExists(file);
        }
    }

    private static void await(CountDownLatch latch, String what) throws IOException {
        try {
            if (!latch.await(SYNC_TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
                throw new IOException("timeout waiting for " + what);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("interrupted waiting for " + what, e);
        }
    }

    private static void awaitUnchecked(CountDownLatch latch, String what) {
        try {
            await(latch, what);
        } catch (IOException e) {
            throw new IllegalStateException(e.getMessage(), e);
        }
    }
}
