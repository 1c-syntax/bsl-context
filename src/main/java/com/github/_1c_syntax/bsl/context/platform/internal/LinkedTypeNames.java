package com.github._1c_syntax.bsl.context.platform.internal;

import java.util.AbstractList;
import java.util.Arrays;
import java.util.List;
import java.util.RandomAccess;

/**
 * Внутренний список имён до привязки типов. Обычный список оборачивается только
 * при наличии ссылки. Одна ссылка хранится без массива, остальные — по
 * позиции, а не по имени (два одинаковых имени могут вести на разные страницы).
 * Парсер только дописывает имена, поэтому позиции не сдвигаются.
 */
public final class LinkedTypeNames extends AbstractList<String> implements RandomAccess {
    private final List<String> names;
    private final int firstSlot;
    private final String firstPath;
    private String[] otherPaths;

    private LinkedTypeNames(List<String> names, int firstSlot, String firstPath) {
        this.names = names;
        this.firstSlot = firstSlot;
        this.firstPath = firstPath;
    }

    /**
     * Дописывает имя в переданный список (список изменяется на месте) и
     * возвращает список, который нужно сохранить и использовать дальше: для
     * первого имени со ссылкой исходный список оборачивается в
     * {@link LinkedTypeNames}. При {@code pagePath == null} возвращается тот же
     * список без обёртки.
     */
    public static List<String> append(List<String> names, String name, String pagePath) {
        int slot = names.size();
        names.add(name);
        if (pagePath == null) {
            return names;
        }
        if (!(names instanceof LinkedTypeNames linked)) {
            return new LinkedTypeNames(names, slot, pagePath);
        }
        int offset = slot - linked.firstSlot - 1;
        var paths = linked.otherPaths;
        if (paths == null) {
            linked.otherPaths = new String[offset + 1];
        } else if (offset >= paths.length) {
            linked.otherPaths = Arrays.copyOf(paths, Math.max(offset + 1, paths.length * 2));
        }
        linked.otherPaths[offset] = pagePath;
        return linked;
    }

    public String pagePathAt(int slot) {
        if (slot == firstSlot) {
            return firstPath;
        }
        int offset = slot - firstSlot - 1;
        return otherPaths != null && offset >= 0 && offset < otherPaths.length ? otherPaths[offset] : null;
    }

    @Override
    public String get(int index) {
        return names.get(index);
    }

    @Override
    public int size() {
        return names.size();
    }

    @Override
    public boolean add(String name) {
        var added = names.add(name);
        if (added) {
            modCount++;
        }
        return added;
    }
}
