package com.github._1c_syntax.bsl.context.platform;

import com.github._1c_syntax.bsl.context.api.Context;
import com.github._1c_syntax.bsl.context.api.ContextQueryElement;
import com.github._1c_syntax.bsl.context.api.ContextQueryTable;

import java.io.DataInput;
import java.io.DataOutput;
import java.io.IOException;
import java.util.List;

/**
 * Internal bridge for the prelink payload; public only for use across packages.
 * Neither this interface nor its wire layout carries compatibility guarantees.
 *
 * @hidden
 */
@FunctionalInterface
public interface SnapshotPayload<T> {
    /** Assembles unlinked sections; both EN lists are null when that side is absent. */
    T assemble(List<Context> ruContexts, List<ContextQueryTable> ruTables,
               List<Context> enContexts, List<ContextQueryTable> enTables, List<ContextQueryElement> elements);

    static <T> T read(DataInput input, SnapshotPayload<T> factory) throws IOException {
        var budget = new SnapshotIO.ElementBudget();
        var ruContexts = SnapshotContexts.readContexts(input, budget);
        var ruTables = SnapshotQueryTables.readTables(input, budget);
        List<Context> enContexts = null;
        List<ContextQueryTable> enTables = null;
        if (SnapshotIO.readFlag(input)) {
            enContexts = SnapshotContexts.readContexts(input, budget);
            enTables = SnapshotQueryTables.readTables(input, budget);
        }
        var elements = SnapshotQueryElements.readElements(input, budget);
        return factory.assemble(ruContexts, ruTables, enContexts, enTables, elements);
    }

    static void write(DataOutput output, List<Context> ruContexts, List<ContextQueryTable> ruTables,
                      List<Context> enContexts, List<ContextQueryTable> enTables,
                      List<ContextQueryElement> elements) throws IOException {
        if ((enContexts == null) != (enTables == null)) {
            throw new IOException("Snapshot EN contexts and query tables must both be present or both be absent");
        }
        var budget = new SnapshotIO.ElementBudget();
        SnapshotContexts.writeContexts(output, ruContexts, budget);
        SnapshotQueryTables.writeTables(output, ruTables, budget);
        SnapshotIO.writeFlag(output, enContexts != null);
        if (enContexts != null) {
            SnapshotContexts.writeContexts(output, enContexts, budget);
            SnapshotQueryTables.writeTables(output, enTables, budget);
        }
        SnapshotQueryElements.writeElements(output, elements, budget);
    }
}
