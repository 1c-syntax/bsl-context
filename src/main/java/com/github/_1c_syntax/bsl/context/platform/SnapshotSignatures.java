package com.github._1c_syntax.bsl.context.platform;

import com.github._1c_syntax.bsl.context.api.ContextMethodSignature;
import com.github._1c_syntax.bsl.context.api.ContextSignatureParameter;

import java.io.DataInput;
import java.io.DataOutput;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Ordered, homogeneous lists from the HBK parser. Each list has a count followed by fixed-layout
 * records; parameter types are stored only as prelink names and page paths.
 */
final class SnapshotSignatures {
    private SnapshotSignatures() {
    }

    static void writeSignatures(DataOutput output, List<? extends ContextMethodSignature> signatures,
                                SnapshotIO.ElementBudget budget) throws IOException {
        SnapshotIO.writeCount(output, signatures.size(), budget);
        for (var signature : signatures) {
            if (!(signature instanceof PlatformContextMethodSignature platformSignature)) {
                throw new IOException("Invalid snapshot signature");
            }
            SnapshotFields.writeName(output, platformSignature.name());
            SnapshotIO.writeNullableString(output, platformSignature.description());
            SnapshotIO.writeNullableString(output, platformSignature.syntaxText());
            writeParameters(output, platformSignature.parameters(), budget);
        }
    }

    static List<ContextMethodSignature> readSignatures(DataInput input, SnapshotIO.ElementBudget budget)
        throws IOException {
        var count = SnapshotIO.readCount(input, budget);
        var signatures = new ArrayList<ContextMethodSignature>(count);
        for (int i = 0; i < count; i++) {
            signatures.add(PlatformContextMethodSignature.builder()
                .name(SnapshotFields.readName(input))
                .description(SnapshotIO.readNullableString(input))
                .syntaxText(SnapshotIO.readNullableString(input))
                .parameters(readParameters(input, budget))
                .build());
        }
        return signatures;
    }

    static void writeParameters(DataOutput output, List<? extends ContextSignatureParameter> parameters,
                                SnapshotIO.ElementBudget budget) throws IOException {
        SnapshotIO.writeCount(output, parameters.size(), budget);
        for (var parameter : parameters) {
            if (!(parameter instanceof PlatformContextSignatureParameter platformParameter)) {
                throw new IOException("Invalid snapshot signature parameter");
            }
            SnapshotFields.writeName(output, platformParameter.name());
            SnapshotIO.writeFlag(output, platformParameter.isRequired());
            SnapshotIO.writeNullableString(output, platformParameter.description());
            SnapshotIO.writeNullableString(output, platformParameter.defaultValue());
            SnapshotIO.writeFlag(output, platformParameter.isVariadic());
            SnapshotFields.writeNullableRawTypeNames(output, platformParameter.rawTypes(), budget);
        }
    }

    static List<ContextSignatureParameter> readParameters(DataInput input, SnapshotIO.ElementBudget budget)
        throws IOException {
        var count = SnapshotIO.readCount(input, budget);
        var parameters = new ArrayList<ContextSignatureParameter>(count);
        for (int i = 0; i < count; i++) {
            parameters.add(PlatformContextSignatureParameter.builder()
                .name(SnapshotFields.readName(input))
                .isRequired(SnapshotIO.readFlag(input))
                .description(SnapshotIO.readNullableString(input))
                .defaultValue(SnapshotIO.readNullableString(input))
                .variadic(SnapshotIO.readFlag(input))
                .rawTypes(SnapshotFields.readNullableRawTypeNames(input, budget))
                .build());
        }
        return parameters;
    }
}
