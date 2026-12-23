package com.github._1c_syntax.bsl.context.platform;

import com.github._1c_syntax.bsl.context.api.ContextConstructor;
import com.github._1c_syntax.bsl.context.api.ContextEvent;
import com.github._1c_syntax.bsl.context.api.ContextMethod;
import com.github._1c_syntax.bsl.context.api.ContextProperty;

import java.io.DataInput;
import java.io.DataOutput;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/** Fixed-layout payload of one HBK type before storage and binding, without a root kind tag. */
final class SnapshotTypes {
    private SnapshotTypes() {
    }

    static void writeType(DataOutput output, PlatformContextType type, SnapshotIO.ElementBudget budget)
        throws IOException {
        SnapshotFields.writeName(output, type.name());
        writeMethods(output, type.methods(), budget);
        writeConstructors(output, type.constructors(), budget);
        writeEvents(output, type.events(), budget);
        writeProperties(output, type.properties(), budget);
        writeMemberCount(output, type.formParameters(), budget);
        for (var member : type.formParameters()) {
            if (!(member instanceof PlatformContextFormParameter parameter)) {
                throw new IOException("Invalid snapshot type form parameter");
            }
            writeFormParameter(output, parameter, budget);
        }
        SnapshotIO.writeString(output, type.description());
        SnapshotIO.writeString(output, type.notes());
        SnapshotFields.writeAvailabilities(output, type.availabilities(), budget);
        SnapshotIO.writeString(output, type.sinceVersion());
        SnapshotIO.writeString(output, type.deprecatedSinceVersion());
        SnapshotFields.writeStrings(output, type.examples(), budget);
        SnapshotFields.writeStrings(output, type.seeAlso(), budget);
        SnapshotFields.writeStrings(output, type.recommendedReplacements(), budget);
        SnapshotIO.writeString(output, type.pagePath());
    }

    static PlatformContextType readType(DataInput input, SnapshotIO.ElementBudget budget) throws IOException {
        return PlatformContextType.builder()
            .name(SnapshotFields.readName(input))
            .methods(readMethods(input, budget))
            .constructors(readConstructors(input, budget))
            .events(readEvents(input, budget))
            .properties(readProperties(input, budget))
            .formParameters(readMembers(input, budget, SnapshotTypes::readFormParameter))
            .description(SnapshotIO.readString(input))
            .notes(SnapshotIO.readString(input))
            .availabilities(SnapshotFields.readAvailabilities(input, budget))
            .sinceVersion(SnapshotIO.readString(input))
            .deprecatedSinceVersion(SnapshotIO.readString(input))
            .examples(SnapshotFields.readStrings(input, budget))
            .seeAlso(SnapshotFields.readStrings(input, budget))
            .recommendedReplacements(SnapshotFields.readStrings(input, budget))
            .pagePath(SnapshotIO.readString(input))
            .build();
    }

    static void writeMethods(DataOutput output, List<ContextMethod> methods, SnapshotIO.ElementBudget budget)
        throws IOException {
        writeMemberCount(output, methods, budget);
        for (var member : methods) {
            if (!(member instanceof PlatformContextMethod method)) {
                throw new IOException("Invalid snapshot type method");
            }
            SnapshotMethods.writeMethod(output, method, budget);
        }
    }

    static List<ContextMethod> readMethods(DataInput input, SnapshotIO.ElementBudget budget) throws IOException {
        return readMembers(input, budget, SnapshotMethods::readMethod);
    }

    static void writeConstructors(DataOutput output, List<ContextConstructor> constructors,
                                  SnapshotIO.ElementBudget budget) throws IOException {
        writeMemberCount(output, constructors, budget);
        for (var member : constructors) {
            if (!(member instanceof PlatformContextConstructor constructor)) {
                throw new IOException("Invalid snapshot type constructor");
            }
            SnapshotConstructors.writeConstructor(output, constructor, budget);
        }
    }

    static List<ContextConstructor> readConstructors(DataInput input, SnapshotIO.ElementBudget budget)
        throws IOException {
        return readMembers(input, budget, SnapshotConstructors::readConstructor);
    }

    static void writeEvents(DataOutput output, List<ContextEvent> events, SnapshotIO.ElementBudget budget)
        throws IOException {
        writeMemberCount(output, events, budget);
        for (var member : events) {
            if (!(member instanceof PlatformContextEvent event)) {
                throw new IOException("Invalid snapshot type event");
            }
            SnapshotEvents.writeEvent(output, event, budget);
        }
    }

    static List<ContextEvent> readEvents(DataInput input, SnapshotIO.ElementBudget budget) throws IOException {
        return readMembers(input, budget, SnapshotEvents::readEvent);
    }

    static void writeProperties(DataOutput output, List<ContextProperty> properties, SnapshotIO.ElementBudget budget)
        throws IOException {
        writeMemberCount(output, properties, budget);
        for (var member : properties) {
            if (!(member instanceof PlatformContextProperty property)) {
                throw new IOException("Invalid snapshot type property");
            }
            SnapshotFields.writeProperty(output, property, budget);
        }
    }

    static List<ContextProperty> readProperties(DataInput input, SnapshotIO.ElementBudget budget) throws IOException {
        return readMembers(input, budget, SnapshotFields::readProperty);
    }

    private static void writeFormParameter(DataOutput output, PlatformContextFormParameter parameter,
                                           SnapshotIO.ElementBudget budget) throws IOException {
        SnapshotFields.writeName(output, parameter.name());
        SnapshotIO.writeString(output, parameter.description());
        SnapshotIO.writeFlag(output, parameter.isKey());
        SnapshotIO.writeString(output, parameter.sinceVersion());
        SnapshotIO.writeString(output, parameter.deprecatedSinceVersion());
        SnapshotFields.writeStrings(output, parameter.recommendedReplacements(), budget);
        SnapshotFields.writeStrings(output, parameter.seeAlso(), budget);
        SnapshotFields.writeNullableRawTypeNames(output, parameter.rawTypes(), budget);
    }

    private static PlatformContextFormParameter readFormParameter(DataInput input, SnapshotIO.ElementBudget budget)
        throws IOException {
        return PlatformContextFormParameter.builder()
            .name(SnapshotFields.readName(input))
            .description(SnapshotIO.readString(input))
            .key(SnapshotIO.readFlag(input))
            .sinceVersion(SnapshotIO.readString(input))
            .deprecatedSinceVersion(SnapshotIO.readString(input))
            .recommendedReplacements(SnapshotFields.readStrings(input, budget))
            .seeAlso(SnapshotFields.readStrings(input, budget))
            .rawTypes(SnapshotFields.readNullableRawTypeNames(input, budget))
            .build();
    }

    private static void writeMemberCount(DataOutput output, List<?> members, SnapshotIO.ElementBudget budget)
        throws IOException {
        if (members == null) {
            throw new IOException("Missing snapshot type member list");
        }
        SnapshotIO.writeCount(output, members.size(), budget);
    }

    private static <T> List<T> readMembers(DataInput input, SnapshotIO.ElementBudget budget, MemberReader<T> reader)
        throws IOException {
        var count = SnapshotIO.readCount(input, budget);
        var members = new ArrayList<T>(count);
        for (int i = 0; i < count; i++) {
            members.add(reader.read(input, budget));
        }
        return members;
    }

    @FunctionalInterface
    private interface MemberReader<T> {
        T read(DataInput input, SnapshotIO.ElementBudget budget) throws IOException;
    }
}
