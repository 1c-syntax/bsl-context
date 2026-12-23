package com.github._1c_syntax.bsl.context;

import com.github._1c_syntax.bsl.context.api.Context;
import com.github._1c_syntax.bsl.context.api.ContextProvider;
import com.github._1c_syntax.bsl.context.api.ContextQueryElement;
import com.github._1c_syntax.bsl.context.api.ContextQueryTable;
import com.github._1c_syntax.bsl.context.api.QueryContextProvider;
import com.github._1c_syntax.bsl.context.platform.BilingualMerger;
import com.github._1c_syntax.bsl.context.platform.PlatformContextProvider;
import com.github._1c_syntax.bsl.context.platform.PlatformQueryContextProvider;
import com.github._1c_syntax.bsl.context.platform.SnapshotPayload;
import com.github._1c_syntax.bsl.context.platform.hbk.HbkContainerExtractor;
import com.github._1c_syntax.bsl.context.platform.hbk.HbkTreeParser;
import com.github._1c_syntax.bsl.context.platform.hbk.PageSource;
import com.github._1c_syntax.bsl.context.platform.hbk.ShlangParser;
import com.github._1c_syntax.bsl.context.platform.hbk.ShqueryParser;
import com.github._1c_syntax.bsl.context.platform.internal.PlatformContextStorage;
import com.github.eightm.lib.TableOfContent;
import lombok.Getter;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInput;
import java.io.DataOutput;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.Charset;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Граббер контекста платформы. Распаковывает {@code shcntx_ru.hbk}
 * и строит {@link ContextProvider} через {@link HbkTreeParser}.
 * <p>
 * Удобные точки входа:
 * <ul>
 *   <li>{@link #fromHbk(Path, Path)} — явный путь к .hbk;</li>
 *   <li>{@link #fromPlatformBin(Path, Path)} — каталог {@code bin} платформы
 *       (например, {@code C:\Program Files\1cv8\8.3.27.1786\bin});</li>
 *   <li>{@link #autoDetect(Path)} — автодетект самой свежей установки на
 *       машине через {@link PlatformFinder}.</li>
 * </ul>
 * Если {@code workDir} не задан, используется временный каталог.
 */
public class PlatformContextGrabber {
    private final Path homePath;

    /**
     * Путь к файлу со справкой.
     */
    private final Path pathToHbk;
    /**
     * Провайдер контекста.
     */
    @Getter
    private ContextProvider provider;
    /**
     * Контекст языка запросов — таблицы и элементы языка. Держится отдельно
     * от {@link #provider}: внутри текста запроса действует только он.
     */
    @Getter
    private QueryContextProvider queryProvider;

    /**
     * Создаёт граббер по пути к .hbk и каталогу для распаковки.
     * Сохранён для обратной совместимости — для новых вызовов используйте
     * {@link #fromHbk(Path, Path)}.
     */
    public PlatformContextGrabber(Path pathToHbk, Path homePath) {
        this.pathToHbk = pathToHbk;
        this.homePath = homePath;
    }

    /**
     * Граббер по явному пути к .hbk-файлу синтакс-помощника. FileStorage
     * распаковывается во временный каталог.
     */
    public static PlatformContextGrabber fromHbk(Path hbk) throws IOException {
        return fromHbk(hbk, null);
    }

    /**
     * Граббер по явному пути к .hbk-файлу синтакс-помощника.
     *
     * @param hbk      путь к {@code shcntx_ru.hbk}
     * @param workDir  каталог, в который распаковывается FileStorage; если
     *                 {@code null}, используется временный каталог
     */
    public static PlatformContextGrabber fromHbk(Path hbk, Path workDir) throws IOException {
        return new PlatformContextGrabber(hbk, resolveWorkDir(workDir));
    }

    /**
     * Граббер по каталогу {@code bin} платформы (внутри должен лежать
     * {@code shcntx_ru.hbk}). FileStorage распаковывается во временный каталог.
     */
    public static PlatformContextGrabber fromPlatformBin(Path platformBin) throws IOException {
        return fromPlatformBin(platformBin, null);
    }

    /**
     * Граббер по каталогу {@code bin} платформы. Внутри должен лежать
     * {@code shcntx_ru.hbk}.
     */
    public static PlatformContextGrabber fromPlatformBin(Path platformBin, Path workDir) throws IOException {
        var hbk = platformBin.resolve("shcntx_ru.hbk");
        if (!Files.isRegularFile(hbk)) {
            throw new IOException("shcntx_ru.hbk not found in " + platformBin);
        }
        return fromHbk(hbk, workDir);
    }

    /**
     * Автодетект самой свежей установки платформы на машине. FileStorage
     * распаковывается во временный каталог.
     */
    public static PlatformContextGrabber autoDetect() throws IOException {
        return autoDetect(null);
    }

    /**
     * Автодетект — берёт самую свежую установку платформы на машине
     * (см. {@link PlatformFinder}). Бросает {@link IOException},
     * если ни одной установки не найдено.
     */
    public static PlatformContextGrabber autoDetect(Path workDir) throws IOException {
        var install = PlatformFinder.findLatest()
            .orElseThrow(() -> new IOException(
                "No 1C platform installations found on this machine. "
                    + "Use fromHbk(...) or fromPlatformBin(...) with explicit path."));
        return fromPlatformBin(install.binDir(), workDir);
    }

    private static Path resolveWorkDir(Path workDir) throws IOException {
        if (workDir != null) {
            Files.createDirectories(workDir);
            return workDir;
        }
        return Files.createTempDirectory("bsl-context-");
    }

    public void parse() throws IOException {
        var inputs = HbkInputs.resolve(pathToHbk);
        // Если рядом с ru-HBK лежит shcntx_root.hbk (на платформе так и есть
        // по умолчанию), автоматически делаем двуязычный парс: ru-имена
        // вариантов сигнатур и параметров получат en-алиасы.
        link(extractAuto(inputs));
    }

    /**
     * Парсит два HBK (русский и английский) и объединяет результаты: ru-провайдер
     * сохраняется как основной, en-провайдер используется только для того,
     * чтобы проставить en-алиасы для имён сигнатур и параметров (TableOfContent
     * даёт алиасы только для самих сущностей; имена сигнатур и параметров
     * приходят из HTML-страниц на одном языке).
     *
     * @param enHbk путь к английской hbk (например, {@code shcntx_root.hbk}).
     */
    public void parseBilingual(Path enHbk) throws IOException {
        var inputs = HbkInputs.resolveBilingual(pathToHbk, enHbk);
        link(extract(inputs, true));
    }

    /**
     * Вычисляет ключ снимка по составу и полному содержимому HBK, выбранных
     * автоматически, как в {@link #parse()}, без разбора и изменения провайдеров.
     * Состав и содержимое файлов должны оставаться стабильными во время вычисления.
     *
     * @return ключ формата снимка: 64 шестнадцатеричные ASCII-цифры в нижнем регистре
     * @throws IOException если не удалось определить или прочитать участвующие HBK
     */
    public String snapshotFingerprint() throws IOException {
        return resolveSnapshotInputs().fingerprint();
    }

    /**
     * Читает один полный снимок до конца потока, проверяет его и затем связывает
     * данные, заменяя оба провайдера. Метод не обращается к HBK: за актуальность
     * переданного ключа отвечает вызывающий код. При ошибке прежняя пара сохраняется.
     *
     * @param source поток снимка; метод его не закрывает
     * @param expectedFingerprint ожидаемый ключ: 64 шестнадцатеричные ASCII-цифры в любом регистре
     * @throws IOException при неверных аргументах, несовместимом или повреждённом снимке,
     *                     несовпадении ключа, ошибке чтения, декодирования или связывания
     */
    public void readSnapshot(InputStream source, String expectedFingerprint) throws IOException {
        if (source == null) {
            throw new IOException("Missing snapshot input stream");
        }
        PrelinkData data;
        try {
            data = SnapshotFrame.read(source, expectedFingerprint, PlatformContextGrabber::readSnapshotPayload);
        } catch (RuntimeException e) {
            throw new IOException("Could not decode snapshot", e);
        }
        linkSnapshot(data);
    }

    /**
     * Разбирает HBK в автоматическом режиме {@link #parse()}, записывает ещё не
     * связанные данные и связывает их один раз, заменяя оба провайдера.
     * Состав и содержимое HBK должны оставаться стабильными в ходе операции:
     * проверки до и после разбора не гарантируют обнаружение изменения с возвратом
     * к прежнему состоянию (ABA).
     * <p>
     * При {@link IOException} записи, включая сериализацию и сброс потока, метод
     * всё равно связывает новые данные и возвращает исходную ошибку записи. Если
     * связывание тоже завершилось ошибкой, она выбрасывается, а ошибка записи
     * добавляется как подавленная. При любом исключении или возвращённой ошибке
     * вызывающий код должен отбросить выходные данные.
     *
     * @param destination поток для одного снимка; метод сбрасывает, но не закрывает его
     * @param expectedFingerprint ожидаемый ключ: 64 шестнадцатеричные ASCII-цифры в любом регистре
     * @return ошибка записи либо пустое значение при успешной записи и связывании
     * @throws IOException при неверных аргументах, несовпадении ключа, изменении
     *                     входов, ошибке чтения HBK, разбора или связывания
     */
    public Optional<IOException> parseAndWriteSnapshot(OutputStream destination, String expectedFingerprint)
            throws IOException {
        if (destination == null) {
            throw new IOException("Missing snapshot output stream");
        }
        var key = normalizeSnapshotKey(expectedFingerprint);
        var before = resolveSnapshotInputs();
        if (!before.fingerprint().equals(key)) {
            throw new IOException("HBK fingerprint does not match expected snapshot fingerprint");
        }
        PrelinkData data;
        try {
            data = extractAuto(before.inputs());
        } catch (RuntimeException e) {
            throw new IOException("Could not parse HBK for snapshot", e);
        }
        var after = resolveSnapshotInputs();
        if (!before.inputs().equals(after.inputs()) || !after.fingerprint().equals(key)) {
            throw new IOException("HBK inputs changed during snapshot extraction");
        }

        IOException writeFailure = null;
        try {
            SnapshotFrame.write(destination, key, output -> writeSnapshotPayload(output, data));
        } catch (IOException e) {
            writeFailure = e;
        }
        try {
            linkSnapshot(data);
        } catch (IOException e) {
            if (writeFailure != null) {
                e.addSuppressed(writeFailure);
            }
            throw e;
        }
        return Optional.ofNullable(writeFailure);
    }

    private record SnapshotInputs(HbkInputs inputs, String fingerprint) {
    }

    private SnapshotInputs resolveSnapshotInputs() throws IOException {
        if (pathToHbk == null) {
            throw new IOException("Missing required HBK path");
        }
        try {
            var inputs = HbkInputs.resolve(pathToHbk);
            return new SnapshotInputs(inputs, HbkFingerprint.compute(inputs));
        } catch (RuntimeException e) {
            throw new IOException("Could not resolve HBK snapshot inputs", e);
        }
    }

    private static String normalizeSnapshotKey(String fingerprint) throws IOException {
        // Same grammar as SnapshotFrame; validate before resolving or parsing any HBK.
        if (fingerprint == null || fingerprint.length() != 64) {
            throw new IOException("Expected a 64-digit hexadecimal snapshot fingerprint");
        }
        var hex = HexFormat.of();
        try {
            return hex.formatHex(hex.parseHex(fingerprint));
        } catch (IllegalArgumentException e) {
            throw new IOException("Invalid hexadecimal snapshot fingerprint", e);
        }
    }

    private static PrelinkData readSnapshotPayload(DataInput input) throws IOException {
        return SnapshotPayload.read(input, (ruContexts, ruTables, enContexts, enTables, elements) ->
            new PrelinkData(new ParsedSide(ruContexts, ruTables),
                enContexts == null ? null : new ParsedSide(enContexts, enTables), elements));
    }

    private static void writeSnapshotPayload(DataOutput output, PrelinkData data) throws IOException {
        var ru = data.ru();
        var en = data.en();
        SnapshotPayload.write(output, ru.contexts(), ru.queryTables(),
            en == null ? null : en.contexts(), en == null ? null : en.queryTables(), data.queryElements());
    }

    private void linkSnapshot(PrelinkData data) throws IOException {
        try {
            link(data);
        } catch (RuntimeException e) {
            throw new IOException("Could not link snapshot context", e);
        }
    }

    PrelinkData extractAuto(HbkInputs inputs) throws IOException {
        return extract(inputs, inputs.shcntxEn() != null);
    }

    private static PrelinkData extract(HbkInputs inputs, boolean bilingual) throws IOException {
        var languageContexts = parseShlangIfPresent(inputs);
        // Элементы shquery остаются отдельными от контекста встроенного языка.
        var queryElements = parseShqueryIfPresent(inputs);
        var ru = extractSide(inputs.shcntx(), languageContexts);
        // Языковые конструкции из shlang добавляются только в ru-контекст.
        var en = bilingual ? extractSide(inputs.shcntxEn(), List.of()) : null;
        return new PrelinkData(ru, en, queryElements);
    }

    void link(PrelinkData data) {
        var ru = linkSide(data.ru());
        var en = data.en() == null ? null : linkSide(data.en());
        if (en != null) {
            BilingualMerger.merge(ru, en);
        }

        var ruQuery = new PlatformQueryContextProvider(ru, data.ru().queryTables(), data.queryElements());
        if (en != null) {
            var enQuery = new PlatformQueryContextProvider(en, data.en().queryTables(), List.of());
            // en-имена полей и параметров таблиц — из парного HBK по пути страницы.
            BilingualMerger.mergeQueryTables(ruQuery, enQuery);
        }

        provider = ru;
        queryProvider = ruQuery;
    }

    private static PlatformContextProvider linkSide(ParsedSide side) {
        // Хранилище вынимает глобальный контекст из переданного списка.
        return new PlatformContextProvider(new PlatformContextStorage(new ArrayList<>(side.contexts())));
    }

    /**
     * Если рядом с переданным HBK лежит {@code shlang_ru.hbk}, читает из него
     * примитивные типы и языковые конструкции (литералы, операторы,
     * директивы, аннотации, инструкции препроцессора). Иначе — пустой список.
     * <p>
     * Парный {@code shlang_root.hbk}, если есть, подмешивается для
     * en-алиасов body-keyword'ов (Тогда → Then, КонецЕсли → EndIf и т.п.):
     * имена сматчиваются по позиции тегов в ru/en страницах.
     */
    private static List<Context> parseShlangIfPresent(HbkInputs inputs) {
        if (inputs.shlangRu() == null) {
            return List.of();
        }
        // shlang_*.hbk скармливаем парсеру целиком, а не через
        // HbkContainerExtractor: в 8.5.4 FileStorage у shlang_ru.hbk
        // разбит на несколько блоков, и extractor возвращает только
        // первый — страница «annotations» при этом обрезается.
        // readZip() ShlangParser'а brute-force сканит PK-сигнатуры и
        // одинаково хорошо работает как по FileStorage, так и по сырому
        // hbk-файлу (там нет «случайных» PK-сигнатур поверх ZIP-записей).
        try {
            var ruFs = Files.readAllBytes(inputs.shlangRu());
            var enFs = inputs.shlangEn() == null ? null : Files.readAllBytes(inputs.shlangEn());
            return ShlangParser.parse(ruFs, enFs);
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }

    /**
     * Если рядом с переданным HBK лежит {@code shquery_ru.hbk}, читает из него
     * элементы языка запросов (функции, ключевые слова, предложения,
     * операторы, литералы). Парный {@code shquery_root.hbk}, если есть, даёт
     * en-имена и en-описания.
     * <p>
     * Как и shlang, скармливается парсеру целиком: контейнер не открывается
     * обычным {@code ZipInputStream}, нужен brute-force-сканер PK-сигнатур.
     */
    private static List<ContextQueryElement> parseShqueryIfPresent(HbkInputs inputs) {
        if (inputs.shqueryRu() == null) {
            return List.of();
        }
        try {
            var ruFs = Files.readAllBytes(inputs.shqueryRu());
            var enFs = inputs.shqueryEn() == null ? null : Files.readAllBytes(inputs.shqueryEn());
            return ShqueryParser.parse(ruFs, enFs);
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }

    private static byte[] readFileStorage(Path hbk) {
        var entities = HbkContainerExtractor.extractHbkEntities(hbk);
        return entities.get("FileStorage");
    }

    /**
     * Результат извлечения одной стороны до связывания типов.
     * В списке сохранены исходный порядок и глобальный контекст.
     */
    record ParsedSide(List<Context> contexts, List<ContextQueryTable> queryTables) {
    }

    /**
     * Данные одного разбора для однократного связывания; {@code en} отсутствует в одноязычном режиме.
     */
    record PrelinkData(ParsedSide ru, ParsedSide en, List<ContextQueryElement> queryElements) {
    }

    private static ParsedSide extractSide(Path hbk, List<Context> extra) throws IOException {
        return extractSide(HbkContainerExtractor.extractHbkEntities(hbk), extra);
    }

    static ParsedSide extractSide(Map<String, byte[]> entities, List<Context> extra) throws IOException {
        var pages = readFileStorageIntoMemory(entities.get("FileStorage"));
        try {
            var tree = getTreeSyntaxHelper(entities.get("PackBlock"));
            var treeParser = new HbkTreeParser(new PageSource.InMemory(pages));
            var contexts = treeParser.parse(tree, extra);
            return new ParsedSide(contexts, treeParser.getQueryTables());
        } finally {
            // Байты страниц не нужны ни для второй стороны, ни для связывания.
            pages.clear();
        }
    }

    /**
     * Читает FileStorage (ZIP) целиком в память: {@code путь → байты}.
     * Без записи на диск. На реальном shcntx_ru.hbk (~24k файлов) ускоряет
     * фазу с десятков секунд до пары секунд.
     */
    private static Map<String, byte[]> readFileStorageIntoMemory(byte[] data) throws IOException {
        var pages = new HashMap<String, byte[]>(32 * 1024);
        var buffer = new byte[64 * 1024];
        try (var stream = new ZipInputStream(new ByteArrayInputStream(data),
                Charset.forName("windows-1251"))) {
            ZipEntry entry = stream.getNextEntry();
            while (entry != null) {
                if (!entry.isDirectory()) {
                    var out = new ByteArrayOutputStream(
                        entry.getSize() > 0 ? (int) entry.getSize() : 1024);
                    int len;
                    while ((len = stream.read(buffer)) > 0) {
                        out.write(buffer, 0, len);
                    }
                    pages.put(PageSource.normalize(entry.getName()), out.toByteArray());
                }
                entry = stream.getNextEntry();
            }
        }
        return pages;
    }

    /**
     * Прочитать оглавление справки из сжатого PackBlock.
     * <p>
     * Разборщик оглавления читает только файл, поэтому оглавление на время чтения пишется во
     * временный файл; после чтения файл удаляется.
     *
     * @param data PackBlock из HBK: zip с оглавлением
     * @return оглавление справки
     * @throws IOException если временный файл не удалось записать
     */
    static TableOfContent getTreeSyntaxHelper(byte[] data) throws IOException {
        var inflatePackBlock = getInflatePackBlock(data);
        var tmpFile = Files.createTempFile("packBlock", "");
        try {
            Files.write(tmpFile, inflatePackBlock);
            return TableOfContent.readTableOfContent(tmpFile);
        } finally {
            Files.deleteIfExists(tmpFile);
        }
    }

    private static byte[] getInflatePackBlock(byte[] data) {
        try (var stream = new ZipInputStream(new ByteArrayInputStream(data))) {
            stream.getNextEntry();
            return stream.readAllBytes();
        } catch (IOException ex) {
            throw new RuntimeException(ex);
        }
    }


}
