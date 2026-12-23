package com.github._1c_syntax.bsl.context.platform;

import java.io.DataInput;
import java.io.DataOutput;
import java.io.IOException;

/** Fixed-layout method records before binding. Resolved return types are not part of the payload. */
final class SnapshotMethods {
    private SnapshotMethods() {
    }

    static void writeMethod(DataOutput output, PlatformContextMethod method, SnapshotIO.ElementBudget budget)
        throws IOException {
        SnapshotFields.writeName(output, method.name());
        SnapshotFields.writeAvailabilities(output, method.availabilities(), budget);
        SnapshotIO.writeNullableString(output, method.description());
        SnapshotIO.writeNullableString(output, method.sinceVersion());
        SnapshotIO.writeNullableString(output, method.deprecatedSinceVersion());
        SnapshotIO.writeNullableString(output, method.returnValueDescription());
        SnapshotIO.writeNullableString(output, method.notes());
        SnapshotFields.writeStrings(output, method.examples(), budget);
        SnapshotFields.writeStrings(output, method.seeAlso(), budget);
        SnapshotFields.writeStrings(output, method.recommendedReplacements(), budget);
        SnapshotIO.writeFlag(output, method.isAsync());
        SnapshotSignatures.writeSignatures(output, method.signatures(), budget);
        SnapshotFields.writeNullableRawTypeNames(output, method.rawReturnValues(), budget);
    }

    static PlatformContextMethod readMethod(DataInput input, SnapshotIO.ElementBudget budget) throws IOException {
        return PlatformContextMethod.builder()
            .name(SnapshotFields.readName(input))
            .availabilities(SnapshotFields.readAvailabilities(input, budget))
            .description(SnapshotIO.readNullableString(input))
            .sinceVersion(SnapshotIO.readNullableString(input))
            .deprecatedSinceVersion(SnapshotIO.readNullableString(input))
            .returnValueDescription(SnapshotIO.readNullableString(input))
            .notes(SnapshotIO.readNullableString(input))
            .examples(SnapshotFields.readStrings(input, budget))
            .seeAlso(SnapshotFields.readStrings(input, budget))
            .recommendedReplacements(SnapshotFields.readStrings(input, budget))
            .async(SnapshotIO.readFlag(input))
            .signatures(SnapshotSignatures.readSignatures(input, budget))
            .rawReturnValues(SnapshotFields.readNullableRawTypeNames(input, budget))
            .build();
    }
}
