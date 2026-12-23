package com.github._1c_syntax.bsl.context;

import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Пути к HBK, участвующим в разборе. Отсутствующие необязательные файлы представлены {@code null}.
 * Явно переданные пути к основному и английскому HBK не проверяются.
 */
record HbkInputs(Path shcntx, Path shcntxEn, Path shlangRu, Path shlangEn, Path shqueryRu, Path shqueryEn) {

    static HbkInputs resolve(Path shcntx) {
        var parent = shcntx.getParent();
        return resolve(shcntx, regularSibling(parent, "shcntx_root.hbk"), parent);
    }

    static HbkInputs resolveBilingual(Path shcntx, Path shcntxEn) {
        return resolve(shcntx, shcntxEn, shcntx.getParent());
    }

    private static HbkInputs resolve(Path shcntx, Path shcntxEn, Path parent) {
        var shlangRu = regularSibling(parent, "shlang_ru.hbk");
        var shlangEn = shlangRu == null ? null : regularSibling(parent, "shlang_root.hbk");
        var shqueryRu = regularSibling(parent, "shquery_ru.hbk");
        var shqueryEn = shqueryRu == null ? null : regularSibling(parent, "shquery_root.hbk");
        return new HbkInputs(shcntx, shcntxEn, shlangRu, shlangEn, shqueryRu, shqueryEn);
    }

    private static Path regularSibling(Path parent, String name) {
        if (parent == null) {
            return null;
        }
        var path = parent.resolve(name);
        return Files.isRegularFile(path) ? path : null;
    }
}
