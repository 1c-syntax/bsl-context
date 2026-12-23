package com.github._1c_syntax.bsl.context.platform;

import java.io.DataInput;
import java.io.DataOutput;
import java.io.IOException;

/** Fixed-layout constructor records before parameter type binding. */
final class SnapshotConstructors {
    private SnapshotConstructors() {
    }

    static void writeConstructor(DataOutput output, PlatformContextConstructor constructor,
                                 SnapshotIO.ElementBudget budget) throws IOException {
        SnapshotFields.writeName(output, constructor.name());
        SnapshotIO.writeNullableString(output, constructor.description());
        SnapshotIO.writeNullableString(output, constructor.sinceVersion());
        SnapshotIO.writeNullableString(output, constructor.deprecatedSinceVersion());
        SnapshotIO.writeNullableString(output, constructor.syntaxText());
        SnapshotFields.writeStrings(output, constructor.examples(), budget);
        SnapshotFields.writeStrings(output, constructor.seeAlso(), budget);
        SnapshotFields.writeStrings(output, constructor.recommendedReplacements(), budget);
        SnapshotSignatures.writeParameters(output, constructor.parameters(), budget);
    }

    static PlatformContextConstructor readConstructor(DataInput input, SnapshotIO.ElementBudget budget)
        throws IOException {
        return PlatformContextConstructor.builder()
            .name(SnapshotFields.readName(input))
            .description(SnapshotIO.readNullableString(input))
            .sinceVersion(SnapshotIO.readNullableString(input))
            .deprecatedSinceVersion(SnapshotIO.readNullableString(input))
            .syntaxText(SnapshotIO.readNullableString(input))
            .examples(SnapshotFields.readStrings(input, budget))
            .seeAlso(SnapshotFields.readStrings(input, budget))
            .recommendedReplacements(SnapshotFields.readStrings(input, budget))
            .parameters(SnapshotSignatures.readParameters(input, budget))
            .build();
    }
}
