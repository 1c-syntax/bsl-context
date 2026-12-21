package com.github._1c_syntax.bsl.context.platform;

import java.util.Map;
import com.github._1c_syntax.bsl.context.api.Context;
import com.github._1c_syntax.bsl.context.api.ContextConstructor;
import com.github._1c_syntax.bsl.context.api.ContextName;
import com.github._1c_syntax.bsl.context.api.ContextSignatureParameter;
import lombok.Builder;

import java.util.List;

@Builder
public class PlatformContextConstructor implements ContextConstructor {
    private final ContextName name;
    private final List<ContextSignatureParameter> parameters;
    private final String description;
    @Builder.Default
    private final String sinceVersion = "";
    @Builder.Default
    private final String deprecatedSinceVersion = "";
    @Builder.Default
    private final String syntaxText = "";
    @Builder.Default
    private final List<String> recommendedReplacements = List.of();
    @Builder.Default
    private final List<String> examples = List.of();
    @Builder.Default
    private final List<String> seeAlso = List.of();

    @Override
    public ContextName name() {
        return name;
    }

    @Override
    public List<String> examples() {
        return List.copyOf(examples);
    }

    @Override
    public List<String> seeAlso() {
        return List.copyOf(seeAlso);
    }

    @Override
    public List<ContextSignatureParameter> parameters() {
        return List.copyOf(parameters);
    }

    @Override
    public String description() {
        return description;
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
    public String syntaxText() {
        return syntaxText;
    }

    @Override
    public List<String> recommendedReplacements() {
        return List.copyOf(recommendedReplacements);
    }

    protected void processRawTypes(Map<String, Context> typeIndex) {
        for (var p : parameters) {
            ((PlatformContextSignatureParameter) p).processRawTypes(typeIndex);
        }
    }

    void bindRawTypes(TypeBindingIndex typeIndex) {
        for (var p : parameters) {
            ((PlatformContextSignatureParameter) p).bindRawTypes(typeIndex);
        }
    }
}
