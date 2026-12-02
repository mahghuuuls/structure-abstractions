package com.mahghuuuls.structureabstractions.ledger;

import java.util.List;

import com.mahghuuuls.structureabstractions.geometry.Box;

/** Lets tests in other packages reach the ledger's gate entries without a world. */
public final class LedgerTestAccess {

    private LedgerTestAccess() {
    }

    /** As {@link ExternalStructureGate#record}. */
    public static ExternalStructureGate.Result recordExternal(PlacementLedger ledger, String adapter, String key, Box envelope, List<Box> entrances) {
        return ledger.recordExternal(adapter, key, envelope, entrances);
    }
}
