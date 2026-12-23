package com.github._1c_syntax.bsl.context.platform;

import java.util.Map;
import com.github._1c_syntax.bsl.context.api.*;
import lombok.Builder;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Платформенное контекстное свойство.
 */
@Builder
public class PlatformContextProperty implements ContextProperty {
    private final ContextName name;
    private final AccessMode accessMode;
    private final List<Availability> availabilities;
    private final String description;
    @Builder.Default
    private final String sinceVersion = "";
    @Builder.Default
    private final String deprecatedSinceVersion = "";
    @Builder.Default
    private final List<String> recommendedReplacements = List.of();
    @Builder.Default
    private final String notes = "";
    @Builder.Default
    private final List<String> seeAlso = List.of();
    @Builder.Default
    private final List<String> examples = List.of();
    private final List<Context> types = new ArrayList<>();
    private List<String> rawTypes;
    @Builder.Default
    private List<String> rawCollectionElementTypes = List.of();
    private final List<Context> collectionElementTypes = new ArrayList<>();

    @Override
    public List<Availability> availabilities() {
        return List.copyOf(availabilities);
    }

    @Override
    public List<Context> types() {
        return List.copyOf(types);
    }

    @Override
    public List<Context> collectionElementTypes() {
        return List.copyOf(collectionElementTypes);
    }

    @Override
    public String description() {
        return description;
    }

    @Override
    public ContextName name() {
        return name;
    }

    @Override
    public AccessMode accessMode() {
        return accessMode;
    }

    @Override
    public String sinceVersion() {
        return sinceVersion;
    }

    @Override
    public String deprecatedSinceVersion() {
        return deprecatedSinceVersion;
    }

    @Override
    public List<String> recommendedReplacements() {
        return List.copyOf(recommendedReplacements);
    }

    @Override
    public String notes() {
        return notes;
    }

    @Override
    public List<String> seeAlso() {
        return List.copyOf(seeAlso);
    }

    @Override
    public List<String> examples() {
        return List.copyOf(examples);
    }

    @Override
    public String toString() {
        return name.toString();
    }

    List<String> rawTypes() {
        return rawTypes;
    }

    List<String> rawCollectionElementTypes() {
        return rawCollectionElementTypes;
    }

    protected void processRawTypes(Map<String, Context> typeIndex) {
        rawTypes = TypeBindingIndex.bind(rawTypes, types, typeIndex);
        rawCollectionElementTypes = TypeBindingIndex.bind(rawCollectionElementTypes, collectionElementTypes, typeIndex);
    }

    void bindRawTypes(TypeBindingIndex typeIndex) {
        rawTypes = typeIndex.bind(rawTypes, types);
        rawCollectionElementTypes = typeIndex.bind(rawCollectionElementTypes, collectionElementTypes);
    }

}
