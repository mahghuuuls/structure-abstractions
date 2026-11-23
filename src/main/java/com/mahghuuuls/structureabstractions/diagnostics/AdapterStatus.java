package com.mahghuuuls.structureabstractions.diagnostics;

import java.util.List;

/**
 * Read-only adapter status for the operator commands. The adapter registry implements it and
 * the wiring hands it to the command, so the command package never depends on the
 * integration package.
 */
public interface AdapterStatus {

    /** One adapter: its state and the promise it makes to operators (REQ-064). */
    final class Row {
        public final String adapter;
        public final String mod;
        /** "active", or "off: " with the reason. */
        public final String state;
        public final String libraryFirst;
        public final String externalFirst;
        public final String limits;

        public Row(String adapter, String mod, String state, String libraryFirst, String externalFirst, String limits) {
            this.adapter = adapter;
            this.mod = mod;
            this.state = state;
            this.libraryFirst = libraryFirst;
            this.externalFirst = externalFirst;
            this.limits = limits;
        }
    }

    /** Every shipped adapter, in a fixed order. */
    List<Row> rows();
}
