package com.github._1c_syntax.bsl.context.platform;

import com.github._1c_syntax.bsl.context.api.Context;
import com.github._1c_syntax.bsl.context.api.ContextEnumValue;
import com.github._1c_syntax.bsl.context.api.LanguageKeywordCategory;
import com.github._1c_syntax.bsl.context.api.LanguageKeywordSnippet;
import com.github._1c_syntax.bsl.context.platform.primitive.AnyRefType;
import com.github._1c_syntax.bsl.context.platform.primitive.ArbitraryType;
import com.github._1c_syntax.bsl.context.platform.primitive.PrimitivePlaceholderType;

import java.io.DataInput;
import java.io.DataOutput;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Ordered context roots of one HBK side, including shlang extras, before storage or binding. */
final class SnapshotContexts {
    private static final int TYPE = 1;
    private static final int COLLECTION = 2;
    private static final int ENUM = 3;
    private static final int GLOBAL = 4;
    private static final int ARBITRARY = 5;
    private static final int ANY_REF = 6;
    private static final int PRIMITIVE = 7;
    private static final int KEYWORD = 8;

    private SnapshotContexts() {
    }

    static void writeContexts(DataOutput output, List<Context> contexts, SnapshotIO.ElementBudget budget)
        throws IOException {
        SnapshotIO.writeCount(output, contexts.size(), budget);
        for (var context : contexts) {
            switch (context) {
                case PlatformContextType type -> {
                    output.writeByte(TYPE);
                    SnapshotTypes.writeType(output, type, budget);
                }
                case PlatformContextCollection collection -> {
                    output.writeByte(COLLECTION);
                    SnapshotCollections.writeCollection(output, collection, budget);
                }
                case PlatformContextEnum enumeration -> {
                    output.writeByte(ENUM);
                    writeEnum(output, enumeration, budget);
                }
                case PlatformGlobalContext global -> {
                    output.writeByte(GLOBAL);
                    writeGlobal(output, global, budget);
                }
                case ArbitraryType ignored -> output.writeByte(ARBITRARY);
                case AnyRefType ignored -> output.writeByte(ANY_REF);
                case PrimitivePlaceholderType primitive -> {
                    output.writeByte(PRIMITIVE);
                    SnapshotFields.writeName(output, primitive.name());
                    SnapshotIO.writeString(output, primitive.description());
                }
                case PlatformLanguageKeyword keyword -> {
                    output.writeByte(KEYWORD);
                    writeKeyword(output, keyword, budget);
                }
                case null, default -> throw new IOException("Unsupported snapshot context");
            }
        }
    }

    static List<Context> readContexts(DataInput input, SnapshotIO.ElementBudget budget) throws IOException {
        var count = SnapshotIO.readCount(input, budget);
        // Storage removes the first global root from this list, so the result must be mutable.
        var contexts = new ArrayList<Context>(count);
        for (int i = 0; i < count; i++) {
            int tag = input.readUnsignedByte();
            contexts.add(switch (tag) {
                case TYPE -> SnapshotTypes.readType(input, budget);
                case COLLECTION -> SnapshotCollections.readCollection(input, budget);
                case ENUM -> readEnum(input, budget);
                case GLOBAL -> readGlobal(input, budget);
                case ARBITRARY -> new ArbitraryType();
                case ANY_REF -> new AnyRefType();
                case PRIMITIVE -> new PrimitivePlaceholderType(
                    SnapshotFields.readName(input), SnapshotIO.readString(input));
                case KEYWORD -> readKeyword(input, budget);
                default -> throw new IOException("Invalid snapshot context tag: " + tag);
            });
        }
        return contexts;
    }

    private static void writeGlobal(DataOutput output, PlatformGlobalContext global, SnapshotIO.ElementBudget budget)
        throws IOException {
        SnapshotTypes.writeMethods(output, global.methods(), budget);
        SnapshotTypes.writeProperties(output, global.properties(), budget);
        SnapshotTypes.writeEvents(output, global.applicationEvents(), budget);
        SnapshotTypes.writeEvents(output, global.ordinaryApplicationEvents(), budget);
        SnapshotTypes.writeEvents(output, global.sessionModuleEvents(), budget);
        SnapshotTypes.writeEvents(output, global.externalConnectionModuleEvents(), budget);
        SnapshotIO.writeNullableString(output, global.sinceVersion());
        SnapshotIO.writeNullableString(output, global.deprecatedSinceVersion());
    }

    private static PlatformGlobalContext readGlobal(DataInput input, SnapshotIO.ElementBudget budget)
        throws IOException {
        return PlatformGlobalContext.builder()
            .methods(SnapshotTypes.readMethods(input, budget))
            .properties(SnapshotTypes.readProperties(input, budget))
            .applicationEvents(SnapshotTypes.readEvents(input, budget))
            .ordinaryApplicationEvents(SnapshotTypes.readEvents(input, budget))
            .sessionModuleEvents(SnapshotTypes.readEvents(input, budget))
            .externalConnectionModuleEvents(SnapshotTypes.readEvents(input, budget))
            .sinceVersion(SnapshotIO.readNullableString(input))
            .deprecatedSinceVersion(SnapshotIO.readNullableString(input))
            .build();
    }

    private static void writeEnum(DataOutput output, PlatformContextEnum enumeration, SnapshotIO.ElementBudget budget)
        throws IOException {
        SnapshotFields.writeName(output, enumeration.name());
        var valueType = enumeration.valueType().orElse(null);
        SnapshotIO.writeFlag(output, valueType != null);
        if (valueType != null) {
            SnapshotFields.writeName(output, valueType);
        }
        SnapshotIO.writeString(output, enumeration.description());
        SnapshotIO.writeString(output, enumeration.notes());
        SnapshotFields.writeAvailabilities(output, enumeration.availabilities(), budget);
        SnapshotIO.writeString(output, enumeration.sinceVersion());
        SnapshotIO.writeString(output, enumeration.deprecatedSinceVersion());
        SnapshotFields.writeStrings(output, enumeration.examples(), budget);
        SnapshotFields.writeStrings(output, enumeration.seeAlso(), budget);
        SnapshotFields.writeStrings(output, enumeration.recommendedReplacements(), budget);
        SnapshotIO.writeString(output, enumeration.pagePath());
        var values = enumeration.values();
        SnapshotIO.writeCount(output, values.size(), budget);
        for (var value : values) {
            if (!(value instanceof PlatformContextEnumValue platformValue)) {
                throw new IOException("Invalid snapshot enum value");
            }
            SnapshotFields.writeName(output, platformValue.name());
            SnapshotIO.writeNullableString(output, platformValue.description());
            SnapshotIO.writeNullableString(output, platformValue.sinceVersion());
            SnapshotIO.writeNullableString(output, platformValue.deprecatedSinceVersion());
            SnapshotFields.writeStrings(output, platformValue.recommendedReplacements(), budget);
        }
    }

    private static PlatformContextEnum readEnum(DataInput input, SnapshotIO.ElementBudget budget) throws IOException {
        return PlatformContextEnum.builder()
            .name(SnapshotFields.readName(input))
            .valueType(SnapshotIO.readFlag(input) ? SnapshotFields.readName(input) : null)
            .description(SnapshotIO.readString(input))
            .notes(SnapshotIO.readString(input))
            .availabilities(SnapshotFields.readAvailabilities(input, budget))
            .sinceVersion(SnapshotIO.readString(input))
            .deprecatedSinceVersion(SnapshotIO.readString(input))
            .examples(SnapshotFields.readStrings(input, budget))
            .seeAlso(SnapshotFields.readStrings(input, budget))
            .recommendedReplacements(SnapshotFields.readStrings(input, budget))
            .pagePath(SnapshotIO.readString(input))
            .values(readEnumValues(input, budget))
            .build();
    }

    private static List<ContextEnumValue> readEnumValues(DataInput input, SnapshotIO.ElementBudget budget)
        throws IOException {
        var count = SnapshotIO.readCount(input, budget);
        var values = new ArrayList<ContextEnumValue>(count);
        for (int i = 0; i < count; i++) {
            values.add(PlatformContextEnumValue.builder()
                .name(SnapshotFields.readName(input))
                .description(SnapshotIO.readNullableString(input))
                .sinceVersion(SnapshotIO.readNullableString(input))
                .deprecatedSinceVersion(SnapshotIO.readNullableString(input))
                .recommendedReplacements(SnapshotFields.readStrings(input, budget))
                .build());
        }
        return values;
    }

    private static void writeKeyword(DataOutput output, PlatformLanguageKeyword keyword,
                                     SnapshotIO.ElementBudget budget) throws IOException {
        SnapshotFields.writeName(output, keyword.name());
        output.writeByte(switch (keyword.category()) {
            case LITERAL -> 1;
            case STATEMENT -> 2;
            case OPERATOR -> 3;
            case DECLARATION -> 4;
            case PRAGMA -> 5;
            case ANNOTATION -> 6;
            case PREPROCESSOR_INSTRUCTION -> 7;
            case null -> throw new IOException("Missing snapshot keyword category");
        });
        SnapshotIO.writeNullableString(output, keyword.description());
        SnapshotIO.writeString(output, keyword.descriptionEn());
        SnapshotIO.writeString(output, keyword.snippet().ru());
        SnapshotIO.writeString(output, keyword.snippet().en());
        writeDescriptions(output, keyword.descriptionByParent(), budget);
        writeDescriptions(output, keyword.descriptionByParentEn(), budget);
    }

    private static PlatformLanguageKeyword readKeyword(DataInput input, SnapshotIO.ElementBudget budget)
        throws IOException {
        return PlatformLanguageKeyword.builder()
            .name(SnapshotFields.readName(input))
            .category(switch (input.readUnsignedByte()) {
                case 1 -> LanguageKeywordCategory.LITERAL;
                case 2 -> LanguageKeywordCategory.STATEMENT;
                case 3 -> LanguageKeywordCategory.OPERATOR;
                case 4 -> LanguageKeywordCategory.DECLARATION;
                case 5 -> LanguageKeywordCategory.PRAGMA;
                case 6 -> LanguageKeywordCategory.ANNOTATION;
                case 7 -> LanguageKeywordCategory.PREPROCESSOR_INSTRUCTION;
                default -> throw new IOException("Invalid snapshot keyword category tag");
            })
            .description(SnapshotIO.readNullableString(input))
            .descriptionEn(SnapshotIO.readString(input))
            .snippet(readSnippet(input))
            .descriptionByParent(readDescriptions(input, budget))
            .descriptionByParentEn(readDescriptions(input, budget))
            .build();
    }

    private static LanguageKeywordSnippet readSnippet(DataInput input) throws IOException {
        var snippet = new LanguageKeywordSnippet(SnapshotIO.readString(input), SnapshotIO.readString(input));
        return snippet.isEmpty() ? LanguageKeywordSnippet.EMPTY : snippet;
    }

    private static void writeDescriptions(DataOutput output, Map<String, String> descriptions,
                                          SnapshotIO.ElementBudget budget) throws IOException {
        SnapshotIO.writeCount(output, descriptions.size(), budget);
        for (var entry : descriptions.entrySet()) {
            SnapshotIO.writeString(output, entry.getKey());
            SnapshotIO.writeString(output, entry.getValue());
        }
    }

    private static Map<String, String> readDescriptions(DataInput input, SnapshotIO.ElementBudget budget)
        throws IOException {
        var count = SnapshotIO.readCount(input, budget);
        var descriptions = new LinkedHashMap<String, String>(count);
        for (int i = 0; i < count; i++) {
            var parent = SnapshotIO.readString(input);
            var description = SnapshotIO.readString(input);
            if (descriptions.putIfAbsent(parent, description) != null) {
                throw new IOException("Duplicate snapshot keyword parent");
            }
        }
        return descriptions;
    }
}
