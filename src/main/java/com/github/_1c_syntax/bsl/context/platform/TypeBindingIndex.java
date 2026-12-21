package com.github._1c_syntax.bsl.context.platform;

import com.github._1c_syntax.bsl.context.api.Context;
import com.github._1c_syntax.bsl.context.api.ContextEnum;
import com.github._1c_syntax.bsl.context.api.ContextType;
import com.github._1c_syntax.bsl.context.platform.internal.LinkedTypeNames;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Индекс второго прохода: первое совпадение по имени и списки только для коллизий. */
final class TypeBindingIndex {
    private final Map<String, Context> firstByName;
    private final Map<String, List<Context>> collisions;

    TypeBindingIndex(List<Context> contexts) {
        var first = new HashMap<String, Context>(contexts.size() * 2);
        var buckets = new HashMap<String, List<Context>>();
        for (var context : contexts) {
            if (context instanceof ContextType || context instanceof ContextEnum) {
                addCandidate(first, buckets, context.name().getName(), context);
                addCandidate(first, buckets, context.name().getAlias(), context);
            }
        }
        firstByName = Collections.unmodifiableMap(first);
        buckets.replaceAll((key, candidates) -> List.copyOf(candidates));
        collisions = Collections.unmodifiableMap(buckets);
    }

    Map<String, Context> firstByName() {
        return firstByName;
    }

    private static void addCandidate(Map<String, Context> firstByName, Map<String, List<Context>> collisions,
                                     String key, Context candidate) {
        var first = firstByName.putIfAbsent(key, candidate);
        if (first == null || first == candidate) {
            return;
        }
        var candidates = collisions.computeIfAbsent(key, ignored -> {
            var bucket = new ArrayList<Context>(2);
            bucket.add(first);
            return bucket;
        });
        for (var existing : candidates) {
            if (existing == candidate) {
                return;
            }
        }
        candidates.add(candidate);
    }

    /** Возвращает список имён без путей для замены ссылки владельца после привязки. */
    List<String> bind(List<String> names, List<Context> target) {
        return bind(names, target, firstByName, collisions);
    }

    static List<String> bind(List<String> names, List<Context> target, Map<String, Context> firstByName) {
        return bind(names, target, firstByName, Map.of());
    }

    private static List<String> bind(List<String> names, List<Context> target, Map<String, Context> firstByName,
                                     Map<String, List<Context>> collisions) {
        if (names == null || names.isEmpty()) {
            return names;
        }
        var linked = names instanceof LinkedTypeNames value ? value : null;
        int slot = 0;
        for (var name : names) {
            var resolved = firstByName.get(name);
            if (linked != null && !collisions.isEmpty()) {
                var path = linked.pagePathAt(slot);
                if (path != null) {
                    resolved = resolve(collisions.get(name), path, resolved);
                }
            }
            if (resolved != null) {
                target.add(resolved);
            }
            slot++;
        }
        return linked == null ? names : new ArrayList<>(names);
    }

    private static Context resolve(List<Context> candidates, String path, Context first) {
        if (candidates == null) {
            return first;
        }
        Context match = null;
        for (var candidate : candidates) {
            var candidatePath = switch (candidate) {
                case PlatformContextType type -> type.pagePath();
                case PlatformContextCollection collection -> collection.pagePath();
                case PlatformContextEnum enumeration -> enumeration.pagePath();
                default -> null;
            };
            if (path.equals(candidatePath)) {
                if (match != null) {
                    return first;
                }
                match = candidate;
            }
        }
        return match == null ? first : match;
    }
}
