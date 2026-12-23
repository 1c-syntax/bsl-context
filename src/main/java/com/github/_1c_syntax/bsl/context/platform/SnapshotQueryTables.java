package com.github._1c_syntax.bsl.context.platform;

import com.github._1c_syntax.bsl.context.api.ContextQueryTable;
import com.github._1c_syntax.bsl.context.api.ContextQueryTableField;
import com.github._1c_syntax.bsl.context.api.ContextQueryTableParameter;

import java.io.DataInput;
import java.io.DataOutput;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/** Ordered tables of one HBK side, before type resolution and bilingual merge. */
final class SnapshotQueryTables {
    private SnapshotQueryTables() {
    }

    static void writeTables(DataOutput output, List<ContextQueryTable> tables, SnapshotIO.ElementBudget budget)
        throws IOException {
        SnapshotIO.writeCount(output, tables.size(), budget);
        for (var entry : tables) {
            if (!(entry instanceof PlatformQueryTable table)) {
                throw new IOException("Unsupported snapshot query table");
            }
            SnapshotFields.writeName(output, table.name());
            var correspondence = table.correspondence().orElse(null);
            output.writeByte(correspondence == null ? 0 : (correspondence ? 2 : 1));
            SnapshotIO.writeNullableString(output, table.syntaxText());
            SnapshotIO.writeNullableString(output, table.description());
            SnapshotIO.writeNullableString(output, table.rawDescriptionEn());
            SnapshotFields.writeStrings(output, table.examples(), budget);
            var examplesEn = table.rawExamplesEn();
            SnapshotIO.writeFlag(output, examplesEn != null);
            if (examplesEn != null) {
                SnapshotFields.writeStrings(output, examplesEn, budget);
            }
            SnapshotIO.writeNullableString(output, table.pagePath());
            writeFields(output, table.fields(), budget);
            writeParameters(output, table.parameters(), budget);
        }
    }

    static List<ContextQueryTable> readTables(DataInput input, SnapshotIO.ElementBudget budget) throws IOException {
        var count = SnapshotIO.readCount(input, budget);
        var tables = new ArrayList<ContextQueryTable>(count);
        for (int i = 0; i < count; i++) {
            tables.add(PlatformQueryTable.builder()
                .name(SnapshotFields.readName(input))
                .correspondence(switch (input.readUnsignedByte()) {
                    case 0 -> null;
                    case 1 -> false;
                    case 2 -> true;
                    default -> throw new IOException("Invalid snapshot query correspondence tag");
                })
                .syntaxText(SnapshotIO.readNullableString(input))
                .description(SnapshotIO.readNullableString(input))
                .descriptionEn(SnapshotIO.readNullableString(input))
                .examples(SnapshotFields.readStrings(input, budget))
                .examplesEn(SnapshotIO.readFlag(input) ? SnapshotFields.readStrings(input, budget) : null)
                .pagePath(SnapshotIO.readNullableString(input))
                .fields(readFields(input, budget))
                .parameters(readParameters(input, budget))
                .build());
        }
        return tables;
    }

    private static void writeFields(DataOutput output, List<ContextQueryTableField> fields,
                                    SnapshotIO.ElementBudget budget) throws IOException {
        SnapshotIO.writeCount(output, fields.size(), budget);
        for (var entry : fields) {
            if (!(entry instanceof PlatformQueryTableField field)) {
                throw new IOException("Unsupported snapshot query table field");
            }
            SnapshotFields.writeName(output, field.name());
            SnapshotIO.writeNullableString(output, field.description());
            SnapshotIO.writeNullableString(output, field.rawDescriptionEn());
            SnapshotIO.writeNullableString(output, field.notes());
            // HbkTreeParser takes a plain copy of the parsed type names; it does not retain hrefs here.
            SnapshotFields.writeStrings(output, field.rawTypes(), budget);
            SnapshotIO.writeNullableString(output, field.pagePath());
        }
    }

    private static List<ContextQueryTableField> readFields(DataInput input, SnapshotIO.ElementBudget budget)
        throws IOException {
        var count = SnapshotIO.readCount(input, budget);
        var fields = new ArrayList<ContextQueryTableField>(count);
        for (int i = 0; i < count; i++) {
            fields.add(PlatformQueryTableField.builder()
                .name(SnapshotFields.readName(input))
                .description(SnapshotIO.readNullableString(input))
                .descriptionEn(SnapshotIO.readNullableString(input))
                .notes(SnapshotIO.readNullableString(input))
                .rawTypes(SnapshotFields.readStrings(input, budget))
                .pagePath(SnapshotIO.readNullableString(input))
                .build());
        }
        return fields;
    }

    private static void writeParameters(DataOutput output, List<ContextQueryTableParameter> parameters,
                                        SnapshotIO.ElementBudget budget) throws IOException {
        SnapshotIO.writeCount(output, parameters.size(), budget);
        for (var entry : parameters) {
            if (!(entry instanceof PlatformQueryTableParameter parameter)) {
                throw new IOException("Unsupported snapshot query table parameter");
            }
            SnapshotFields.writeName(output, parameter.name());
            SnapshotIO.writeNullableString(output, parameter.description());
            SnapshotIO.writeNullableString(output, parameter.rawDescriptionEn());
            SnapshotIO.writeFlag(output, parameter.isRequired());
            SnapshotFields.writeStrings(output, parameter.rawTypes(), budget);
            SnapshotIO.writeNullableString(output, parameter.pagePath());
        }
    }

    private static List<ContextQueryTableParameter> readParameters(DataInput input, SnapshotIO.ElementBudget budget)
        throws IOException {
        var count = SnapshotIO.readCount(input, budget);
        var parameters = new ArrayList<ContextQueryTableParameter>(count);
        for (int i = 0; i < count; i++) {
            parameters.add(PlatformQueryTableParameter.builder()
                .name(SnapshotFields.readName(input))
                .description(SnapshotIO.readNullableString(input))
                .descriptionEn(SnapshotIO.readNullableString(input))
                .required(SnapshotIO.readFlag(input))
                .rawTypes(SnapshotFields.readStrings(input, budget))
                .pagePath(SnapshotIO.readNullableString(input))
                .build());
        }
        return parameters;
    }
}
