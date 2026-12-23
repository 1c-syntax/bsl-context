package com.github._1c_syntax.bsl.context.platform;

import com.github._1c_syntax.bsl.context.api.ContextName;
import com.github._1c_syntax.bsl.context.api.ContextQueryElement;
import com.github._1c_syntax.bsl.context.api.ContextQueryParameter;
import com.github._1c_syntax.bsl.context.api.QueryElementCategory;
import com.github._1c_syntax.bsl.context.api.QueryFunctionGroup;

import java.io.DataInput;
import java.io.DataOutput;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/** Ordered shquery elements after the parser's bilingual extraction and page merge. */
final class SnapshotQueryElements {
    private SnapshotQueryElements() {
    }

    static void writeElements(DataOutput output, List<ContextQueryElement> elements, SnapshotIO.ElementBudget budget)
        throws IOException {
        SnapshotIO.writeCount(output, elements.size(), budget);
        for (var entry : elements) {
            if (!(entry instanceof PlatformQueryElement element)) {
                throw new IOException("Unsupported snapshot query element");
            }
            SnapshotFields.writeName(output, element.name());
            output.writeByte(switch (element.category()) {
                case SECTION -> 1;
                case CLAUSE -> 2;
                case KEYWORD -> 3;
                case FUNCTION -> 4;
                case OPERATOR -> 5;
                case LITERAL -> 6;
                case ARTICLE -> 7;
                case null -> throw new IOException("Missing snapshot query category");
            });
            output.writeByte(switch (element.functionGroup()) {
                case NONE -> 0;
                case STRING -> 1;
                case DATE -> 2;
                case MATH -> 3;
                case AGGREGATE -> 4;
                case OTHER -> 5;
                case null -> throw new IOException("Missing snapshot query function group");
            });
            var parent = element.parent();
            SnapshotIO.writeFlag(output, parent != null);
            if (parent != null) {
                SnapshotFields.writeName(output, parent);
            }
            var children = element.children();
            SnapshotIO.writeCount(output, children.size(), budget);
            for (var child : children) {
                SnapshotFields.writeName(output, child);
            }
            SnapshotIO.writeNullableString(output, element.syntaxRule());
            writeParameters(output, element.parameters(), budget);
            SnapshotIO.writeNullableString(output, element.description());
            SnapshotIO.writeNullableString(output, element.descriptionEn());
            SnapshotFields.writeStrings(output, element.examples(), budget);
            SnapshotFields.writeStrings(output, element.examplesEn(), budget);
            SnapshotFields.writeStrings(output, element.seeAlso(), budget);
            SnapshotFields.writeStrings(output, element.seeAlsoEn(), budget);
            SnapshotIO.writeNullableString(output, element.pagePath());
        }
    }

    static List<ContextQueryElement> readElements(DataInput input, SnapshotIO.ElementBudget budget) throws IOException {
        var count = SnapshotIO.readCount(input, budget);
        var elements = new ArrayList<ContextQueryElement>(count);
        for (int i = 0; i < count; i++) {
            elements.add(PlatformQueryElement.builder()
                .name(SnapshotFields.readName(input))
                .category(switch (input.readUnsignedByte()) {
                    case 1 -> QueryElementCategory.SECTION;
                    case 2 -> QueryElementCategory.CLAUSE;
                    case 3 -> QueryElementCategory.KEYWORD;
                    case 4 -> QueryElementCategory.FUNCTION;
                    case 5 -> QueryElementCategory.OPERATOR;
                    case 6 -> QueryElementCategory.LITERAL;
                    case 7 -> QueryElementCategory.ARTICLE;
                    default -> throw new IOException("Invalid snapshot query category tag");
                })
                .functionGroup(switch (input.readUnsignedByte()) {
                    case 0 -> QueryFunctionGroup.NONE;
                    case 1 -> QueryFunctionGroup.STRING;
                    case 2 -> QueryFunctionGroup.DATE;
                    case 3 -> QueryFunctionGroup.MATH;
                    case 4 -> QueryFunctionGroup.AGGREGATE;
                    case 5 -> QueryFunctionGroup.OTHER;
                    default -> throw new IOException("Invalid snapshot query function group tag");
                })
                .parent(SnapshotIO.readFlag(input) ? SnapshotFields.readName(input) : null)
                .children(readChildren(input, budget))
                .syntaxRule(SnapshotIO.readNullableString(input))
                .parameters(readParameters(input, budget))
                .description(SnapshotIO.readNullableString(input))
                .descriptionEn(SnapshotIO.readNullableString(input))
                .examples(SnapshotFields.readStrings(input, budget))
                .examplesEn(SnapshotFields.readStrings(input, budget))
                .seeAlso(SnapshotFields.readStrings(input, budget))
                .seeAlsoEn(SnapshotFields.readStrings(input, budget))
                .pagePath(SnapshotIO.readNullableString(input))
                .build());
        }
        return elements;
    }

    private static List<ContextName> readChildren(DataInput input, SnapshotIO.ElementBudget budget) throws IOException {
        var count = SnapshotIO.readCount(input, budget);
        var children = new ArrayList<ContextName>(count);
        for (int i = 0; i < count; i++) {
            children.add(SnapshotFields.readName(input));
        }
        return children;
    }

    private static void writeParameters(DataOutput output, List<ContextQueryParameter> parameters,
                                        SnapshotIO.ElementBudget budget) throws IOException {
        SnapshotIO.writeCount(output, parameters.size(), budget);
        for (var entry : parameters) {
            if (!(entry instanceof PlatformQueryParameter parameter)) {
                throw new IOException("Unsupported snapshot query parameter");
            }
            output.writeInt(parameter.position());
            SnapshotIO.writeNullableString(output, parameter.description());
            SnapshotIO.writeNullableString(output, parameter.rawDescriptionEn());
            SnapshotFields.writeStrings(output, parameter.types(), budget);
            SnapshotIO.writeFlag(output, parameter.isOptional());
        }
    }

    private static List<ContextQueryParameter> readParameters(DataInput input, SnapshotIO.ElementBudget budget)
        throws IOException {
        var count = SnapshotIO.readCount(input, budget);
        var parameters = new ArrayList<ContextQueryParameter>(count);
        for (int i = 0; i < count; i++) {
            parameters.add(PlatformQueryParameter.builder()
                .position(input.readInt())
                .description(SnapshotIO.readNullableString(input))
                .descriptionEn(SnapshotIO.readNullableString(input))
                .types(SnapshotFields.readStrings(input, budget))
                .optional(SnapshotIO.readFlag(input))
                .build());
        }
        return parameters;
    }
}
