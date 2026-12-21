package com.github._1c_syntax.bsl.context.platform;

import java.util.Map;
import com.github._1c_syntax.bsl.context.api.Context;
import com.github._1c_syntax.bsl.context.api.ContextMethodSignature;
import com.github._1c_syntax.bsl.context.api.ContextName;
import com.github._1c_syntax.bsl.context.api.ContextSignatureParameter;
import lombok.Builder;

import java.util.List;

@Builder
public class PlatformContextMethodSignature implements ContextMethodSignature {

  /**
   * Имя варианта сигнатуры. Не {@code final}, чтобы двуязычный мерджер
   * мог проставить en-алиас (источник en-имени —- парный HBK; в одном
   * .hbk имя сигнатуры приходит только на одном языке).
   */
  private ContextName name;
  private final List<ContextSignatureParameter> parameters;
  private final String description;
  @Builder.Default
  private final String syntaxText = "";


  @Override
  public ContextName name() {
    return name;
  }

  /**
   * Пакетный сеттер для подмены имени из двуязычного мерджера.
   */
  void setName(ContextName name) {
    this.name = name;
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
  public String syntaxText() {
    return syntaxText;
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
