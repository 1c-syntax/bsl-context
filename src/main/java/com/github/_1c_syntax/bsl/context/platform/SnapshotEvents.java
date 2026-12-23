package com.github._1c_syntax.bsl.context.platform;

import java.io.DataInput;
import java.io.DataOutput;
import java.io.IOException;

/** Fixed-layout event records before parameter type binding. */
final class SnapshotEvents {
    private SnapshotEvents() {
    }

    static void writeEvent(DataOutput output, PlatformContextEvent event, SnapshotIO.ElementBudget budget)
        throws IOException {
        SnapshotFields.writeName(output, event.name());
        SnapshotFields.writeAvailabilities(output, event.availabilities(), budget);
        SnapshotIO.writeNullableString(output, event.description());
        SnapshotIO.writeNullableString(output, event.sinceVersion());
        SnapshotIO.writeNullableString(output, event.deprecatedSinceVersion());
        SnapshotIO.writeNullableString(output, event.notes());
        SnapshotFields.writeStrings(output, event.examples(), budget);
        SnapshotFields.writeStrings(output, event.seeAlso(), budget);
        SnapshotFields.writeStrings(output, event.recommendedReplacements(), budget);
        SnapshotSignatures.writeSignatures(output, event.signatures(), budget);
    }

    static PlatformContextEvent readEvent(DataInput input, SnapshotIO.ElementBudget budget) throws IOException {
        return PlatformContextEvent.builder()
            .name(SnapshotFields.readName(input))
            .availabilities(SnapshotFields.readAvailabilities(input, budget))
            .description(SnapshotIO.readNullableString(input))
            .sinceVersion(SnapshotIO.readNullableString(input))
            .deprecatedSinceVersion(SnapshotIO.readNullableString(input))
            .notes(SnapshotIO.readNullableString(input))
            .examples(SnapshotFields.readStrings(input, budget))
            .seeAlso(SnapshotFields.readStrings(input, budget))
            .recommendedReplacements(SnapshotFields.readStrings(input, budget))
            .signatures(SnapshotSignatures.readSignatures(input, budget))
            .build();
    }
}
