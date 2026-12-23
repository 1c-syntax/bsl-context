package com.github._1c_syntax.bsl.context.platform;

import java.io.DataInput;
import java.io.DataOutput;
import java.io.IOException;

/** Fixed-layout collection payload before element type binding. */
final class SnapshotCollections {
    private SnapshotCollections() {
    }

    static void writeCollection(DataOutput output, PlatformContextCollection collection,
                                SnapshotIO.ElementBudget budget) throws IOException {
        SnapshotFields.writeName(output, collection.name());
        SnapshotTypes.writeMethods(output, collection.methods(), budget);
        SnapshotTypes.writeConstructors(output, collection.constructors(), budget);
        SnapshotTypes.writeEvents(output, collection.events(), budget);
        SnapshotTypes.writeProperties(output, collection.properties(), budget);
        SnapshotIO.writeNullableString(output, collection.description());
        SnapshotIO.writeNullableString(output, collection.notes());
        SnapshotFields.writeAvailabilities(output, collection.availabilities(), budget);
        SnapshotIO.writeNullableString(output, collection.sinceVersion());
        SnapshotIO.writeNullableString(output, collection.deprecatedSinceVersion());
        SnapshotFields.writeStrings(output, collection.examples(), budget);
        SnapshotFields.writeStrings(output, collection.seeAlso(), budget);
        SnapshotFields.writeStrings(output, collection.recommendedReplacements(), budget);
        SnapshotIO.writeNullableString(output, collection.pagePath());
        SnapshotFields.writeNullableRawTypeNames(output, collection.rawCollectionElementTypes(), budget);
        SnapshotIO.writeFlag(output, collection.supportsForEach());
        SnapshotIO.writeNullableString(output, collection.forEachDescription());
        SnapshotIO.writeFlag(output, collection.supportsIndexAccess());
        SnapshotIO.writeNullableString(output, collection.indexAccessDescription());
    }

    static PlatformContextCollection readCollection(DataInput input, SnapshotIO.ElementBudget budget)
        throws IOException {
        return PlatformContextCollection.builder()
            .name(SnapshotFields.readName(input))
            .methods(SnapshotTypes.readMethods(input, budget))
            .constructors(SnapshotTypes.readConstructors(input, budget))
            .events(SnapshotTypes.readEvents(input, budget))
            .properties(SnapshotTypes.readProperties(input, budget))
            .description(SnapshotIO.readNullableString(input))
            .notes(SnapshotIO.readNullableString(input))
            .availabilities(SnapshotFields.readAvailabilities(input, budget))
            .sinceVersion(SnapshotIO.readNullableString(input))
            .deprecatedSinceVersion(SnapshotIO.readNullableString(input))
            .examples(SnapshotFields.readStrings(input, budget))
            .seeAlso(SnapshotFields.readStrings(input, budget))
            .recommendedReplacements(SnapshotFields.readStrings(input, budget))
            .pagePath(SnapshotIO.readNullableString(input))
            .rawCollectionElementTypes(SnapshotFields.readNullableRawTypeNames(input, budget))
            .supportsForEach(SnapshotIO.readFlag(input))
            .forEachDescription(SnapshotIO.readNullableString(input))
            .supportsIndexAccess(SnapshotIO.readFlag(input))
            .indexAccessDescription(SnapshotIO.readNullableString(input))
            .build();
    }
}
