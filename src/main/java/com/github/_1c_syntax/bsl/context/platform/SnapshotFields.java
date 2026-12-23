package com.github._1c_syntax.bsl.context.platform;

import com.github._1c_syntax.bsl.context.api.AccessMode;
import com.github._1c_syntax.bsl.context.api.Availability;
import com.github._1c_syntax.bsl.context.api.ContextName;
import com.github._1c_syntax.bsl.context.platform.internal.LinkedTypeNames;

import java.io.DataInput;
import java.io.DataOutput;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/** Field encoding for the prelink snapshot. */
final class SnapshotFields {
    private SnapshotFields() {
    }

    static void writeProperty(DataOutput output, PlatformContextProperty property, SnapshotIO.ElementBudget budget)
        throws IOException {
        writeName(output, property.name());
        output.writeByte(switch (property.accessMode()) {
            case null -> 0;
            case READ -> 1;
            case READ_WRITE -> 2;
        });
        writeAvailabilities(output, property.availabilities(), budget);
        SnapshotIO.writeNullableString(output, property.description());
        SnapshotIO.writeNullableString(output, property.sinceVersion());
        SnapshotIO.writeNullableString(output, property.deprecatedSinceVersion());
        writeStrings(output, property.recommendedReplacements(), budget);
        SnapshotIO.writeNullableString(output, property.notes());
        writeStrings(output, property.seeAlso(), budget);
        writeStrings(output, property.examples(), budget);
        writeNullableRawTypeNames(output, property.rawTypes(), budget);
        writeNullableRawTypeNames(output, property.rawCollectionElementTypes(), budget);
    }

    static PlatformContextProperty readProperty(DataInput input, SnapshotIO.ElementBudget budget) throws IOException {
        return PlatformContextProperty.builder()
            .name(readName(input))
            .accessMode(switch (input.readUnsignedByte()) {
                case 0 -> null;
                case 1 -> AccessMode.READ;
                case 2 -> AccessMode.READ_WRITE;
                default -> throw new IOException("Invalid snapshot access mode tag");
            })
            .availabilities(readAvailabilities(input, budget))
            .description(SnapshotIO.readNullableString(input))
            .sinceVersion(SnapshotIO.readNullableString(input))
            .deprecatedSinceVersion(SnapshotIO.readNullableString(input))
            .recommendedReplacements(readStrings(input, budget))
            .notes(SnapshotIO.readNullableString(input))
            .seeAlso(readStrings(input, budget))
            .examples(readStrings(input, budget))
            .rawTypes(readNullableRawTypeNames(input, budget))
            .rawCollectionElementTypes(readNullableRawTypeNames(input, budget))
            .build();
    }

    static void writeName(DataOutput output, ContextName name) throws IOException {
        if (name == null) {
            throw new IOException("Missing snapshot name");
        }
        SnapshotIO.writeString(output, name.getName());
        SnapshotIO.writeString(output, name.getAlias());
    }

    static ContextName readName(DataInput input) throws IOException {
        return new ContextName(SnapshotIO.readString(input), SnapshotIO.readString(input));
    }

    static void writeAvailabilities(DataOutput output, List<Availability> values,
                                    SnapshotIO.ElementBudget budget) throws IOException {
        SnapshotIO.writeCount(output, values.size(), budget);
        for (var value : values) {
            output.writeByte(switch (value) {
                case THIN_CLIENT -> 1;
                case WEB_CLIENT -> 2;
                case MOBILE_CLIENT -> 3;
                case SERVER -> 4;
                case THICK_CLIENT -> 5;
                case EXTERNAL_CONNECTION -> 6;
                case MOBILE_APPLICATION_CLIENT -> 7;
                case MOBILE_APPLICATION_SERVER -> 8;
                case MOBILE_STANDALONE_SERVER -> 9;
            });
        }
    }

    static List<Availability> readAvailabilities(DataInput input, SnapshotIO.ElementBudget budget)
        throws IOException {
        var count = SnapshotIO.readCount(input, budget);
        var values = new ArrayList<Availability>(count);
        for (int i = 0; i < count; i++) {
            values.add(switch (input.readUnsignedByte()) {
                case 1 -> Availability.THIN_CLIENT;
                case 2 -> Availability.WEB_CLIENT;
                case 3 -> Availability.MOBILE_CLIENT;
                case 4 -> Availability.SERVER;
                case 5 -> Availability.THICK_CLIENT;
                case 6 -> Availability.EXTERNAL_CONNECTION;
                case 7 -> Availability.MOBILE_APPLICATION_CLIENT;
                case 8 -> Availability.MOBILE_APPLICATION_SERVER;
                case 9 -> Availability.MOBILE_STANDALONE_SERVER;
                default -> throw new IOException("Invalid snapshot availability tag");
            });
        }
        return values;
    }

    static void writeStrings(DataOutput output, List<String> values, SnapshotIO.ElementBudget budget)
        throws IOException {
        SnapshotIO.writeCount(output, values.size(), budget);
        for (var value : values) {
            SnapshotIO.writeString(output, value);
        }
    }

    static List<String> readStrings(DataInput input, SnapshotIO.ElementBudget budget) throws IOException {
        var count = SnapshotIO.readCount(input, budget);
        var values = new ArrayList<String>(count);
        for (int i = 0; i < count; i++) {
            values.add(SnapshotIO.readString(input));
        }
        return values;
    }

    static void writeNullableRawTypeNames(DataOutput output, List<String> names,
                                          SnapshotIO.ElementBudget budget) throws IOException {
        SnapshotIO.writeFlag(output, names != null);
        if (names != null) {
            writeRawTypeNames(output, names, budget);
        }
    }

    static List<String> readNullableRawTypeNames(DataInput input, SnapshotIO.ElementBudget budget)
        throws IOException {
        return SnapshotIO.readFlag(input) ? readRawTypeNames(input, budget) : null;
    }

    /** Writes a count followed by (name, nullable page path) for each slot, in list order. */
    static void writeRawTypeNames(DataOutput output, List<String> names, SnapshotIO.ElementBudget budget)
        throws IOException {
        SnapshotIO.writeCount(output, names.size(), budget);
        var linked = names instanceof LinkedTypeNames value ? value : null;
        int slot = 0;
        for (var name : names) {
            SnapshotIO.writeString(output, name);
            SnapshotIO.writeNullableString(output, linked == null ? null : linked.pagePathAt(slot));
            slot++;
        }
    }

    static List<String> readRawTypeNames(DataInput input, SnapshotIO.ElementBudget budget) throws IOException {
        var count = SnapshotIO.readCount(input, budget);
        List<String> names = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            var name = SnapshotIO.readString(input);
            var path = SnapshotIO.readNullableString(input);
            names = LinkedTypeNames.append(names, name, path);
        }
        return names;
    }
}
