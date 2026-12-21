package com.github._1c_syntax.bsl.context.platform;

import com.github._1c_syntax.bsl.context.api.Context;
import com.github._1c_syntax.bsl.context.api.ContextKind;
import com.github._1c_syntax.bsl.context.api.ContextName;
import com.github._1c_syntax.bsl.context.platform.internal.PlatformContextStorage;
import com.github._1c_syntax.bsl.context.platform.primitive.AnyRefType;
import com.github._1c_syntax.bsl.context.platform.primitive.ArbitraryType;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class PlatformContextTypeResolutionTest {

    @Test
    void resolvesAnyRefTypeByRussianAndEnglishNamesAndSkipsUnrecognizedProse() {
        var anyRef = new AnyRefType();
        var known = PlatformContextType.builder()
            .name(new ContextName("ИзвестныйТип", "KnownType"))
            .methods(List.of())
            .constructors(List.of())
            .events(List.of())
            .properties(List.of())
            .build();

        var parameterRu = PlatformContextSignatureParameter.builder()
            .name(new ContextName("Данные", "Data"))
            .rawTypes(List.of("ЛюбаяСсылка", "ИзвестныйТип", "пояснение"))
            .build();
        var parameterEn = PlatformContextSignatureParameter.builder()
            .name(new ContextName("Data", ""))
            .rawTypes(List.of("AnyRef", "KnownType"))
            .build();
        var signature = PlatformContextMethodSignature.builder()
            .name(new ContextName("", ""))
            .parameters(List.of(parameterRu, parameterEn))
            .build();
        var method = PlatformContextMethod.builder()
            .name(new ContextName("Проверить", "Check"))
            .rawReturnValues(List.of("ЛюбаяСсылка", "ИзвестныйТип", "неизвестная фраза"))
            .signatures(List.of(signature))
            .build();
        var property = PlatformContextProperty.builder()
            .name(new ContextName("Ссылка", "Ref"))
            .rawTypes(List.of("ЛюбаяСсылка", "ИзвестныйТип"))
            .build();
        var owner = PlatformContextType.builder()
            .name(new ContextName("Владелец", "Owner"))
            .methods(List.of(method))
            .constructors(List.of())
            .events(List.of())
            .properties(List.of(property))
            .build();

        var contexts = new ArrayList<Context>(List.of(anyRef, known, owner));
        var provider = new PlatformContextProvider(new PlatformContextStorage(contexts));

        assertThat(anyRef.kind()).isEqualTo(ContextKind.PRIMITIVE_TYPE);
        assertThat(provider.getContextByName("ЛюбаяСсылка")).contains(anyRef);
        assertThat(provider.getContextByName("AnyRef")).contains(anyRef);
        assertThat(parameterRu.types()).containsExactly(anyRef, known);
        assertThat(parameterEn.types()).containsExactly(anyRef, known);
        assertThat(method.returnValues()).containsExactly(anyRef, known);
        assertThat(property.types()).containsExactly(anyRef, known);

        var tableField = PlatformQueryTableField.builder()
            .name(new ContextName("ВедущаяЗадача", "HeadTask"))
            .rawTypes(List.of("ЛюбаяСсылка"))
            .build();
        var table = PlatformQueryTable.builder()
            .name(new ContextName("Таблица", "Table"))
            .fields(List.of(tableField))
            .parameters(List.of())
            .build();
        new PlatformQueryContextProvider(provider, List.of(table), List.of());

        assertThat(tableField.types()).containsExactly(anyRef);
    }

    @Test
    void resolvesArbitraryTypeByRussianAndEnglishNamesAndSkipsProseWithArbitraryPrefix() {
        var arbitrary = new ArbitraryType();
        var stringType = PlatformContextType.builder()
            .name(new ContextName("Строка", "String"))
            .methods(List.of())
            .constructors(List.of())
            .events(List.of())
            .properties(List.of())
            .build();

        var ruParam = PlatformContextSignatureParameter.builder()
            .name(new ContextName("Значение", "Value"))
            .rawTypes(List.of("Произвольный"))
            .build();
        var enParam = PlatformContextSignatureParameter.builder()
            .name(new ContextName("Value", ""))
            .rawTypes(List.of("Arbitrary"))
            .build();
        var proseParam = PlatformContextSignatureParameter.builder()
            .name(new ContextName("Порядок", "Order"))
            .rawTypes(List.of("Строка", "произвольный порядок обхода"))
            .build();
        var signature = PlatformContextMethodSignature.builder()
            .name(new ContextName("", ""))
            .parameters(List.of(ruParam, enParam, proseParam))
            .build();
        var method = PlatformContextMethod.builder()
            .name(new ContextName("Обработать", "Process"))
            .rawReturnValues(List.of("Arbitrary"))
            .signatures(List.of(signature))
            .build();
        var owner = PlatformContextType.builder()
            .name(new ContextName("Владелец", "Owner"))
            .methods(List.of(method))
            .constructors(List.of())
            .events(List.of())
            .properties(List.of())
            .build();

        var contexts = new ArrayList<Context>(List.of(arbitrary, stringType, owner));
        var provider = new PlatformContextProvider(new PlatformContextStorage(contexts));

        assertThat(provider.getContextByName("Произвольный")).contains(arbitrary);
        assertThat(provider.getContextByName("Arbitrary")).contains(arbitrary);
        assertThat(ruParam.types()).containsExactly(arbitrary);
        assertThat(enParam.types()).containsExactly(arbitrary);
        assertThat(proseParam.types()).containsExactly(stringType);
        assertThat(method.returnValues()).containsExactly(arbitrary);
    }
}
