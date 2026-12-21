package com.github._1c_syntax.bsl.context.platform.primitive;

import com.github._1c_syntax.bsl.context.api.ContextName;

/**
 * Псевдо-тип «любая ссылка» ({@code ЛюбаяСсылка} / {@code AnyRef}).
 * <p>
 * Отдельной страницы в {@code shlang_*.hbk} / {@code shcntx_*.hbk} не имеет:
 * в строках «Тип: …» синтакс-помощник записывает его открытым текстом
 * («Любая ссылка», «Ссылка на объект информационной базы», «Any reference» и т.п.).
 * Имена синхронизированы с {@code MDOValueType.ANY_REF} из {@code bsl-common-library}.
 */
public class AnyRefType extends PrimitiveType {
  public static final ContextName NAME = new ContextName("ЛюбаяСсылка", "AnyRef");

  @Override
  public ContextName name() {
    return NAME;
  }

  @Override
  public String toString() {
    return NAME.toString();
  }
}
