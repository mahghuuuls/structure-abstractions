package com.mahghuuuls.structureabstractions.ledger;

import java.util.List;

import javax.annotation.Nullable;

import com.mahghuuuls.structureabstractions.geometry.Box;

import net.minecraft.world.World;

/**
 * The one call through which adapters decide an external structure (ARC-006). The first call
 * for a key decides: when the structure's envelope, with the external margin, meets a library
 * placement, the answer is cancel; otherwise the envelope is recorded as an external
 * reservation and the answer is proceed. Later calls with the same key get the saved answer.
 * Other external structures and vanilla structures play no part (REQ-063). The decisions are
 * saved in the dimension's ledger.
 */
public final class ExternalStructureGate {

    /** What the external mod must do with its structure. */
    public enum Decision {
        /** Do not generate it: it would clash with a library placement. */
        CANCEL,
        /** Generate it unchanged; its envelope is now an external reservation. */
        PROCEED
    }

    /** A decision and whether this call made it, or returned one saved earlier. */
    public static final class Result {
        public final Decision decision;
        public final boolean first;

        Result(Decision decision, boolean first) {
            this.decision = decision;
            this.first = first;
        }
    }

    private final PlacementLedger ledger;

    private ExternalStructureGate(PlacementLedger ledger) {
        this.ledger = ledger;
    }

    /** The gate of a server world, or null when the world's placement records cannot be read. */
    @Nullable
    public static ExternalStructureGate of(World world) {
        PlacementLedger ledger = Ledgers.of(world);
        return ledger == null ? null : new ExternalStructureGate(ledger);
    }

    /**
     * Decides the external structure with this key.
     *
     * @param adapter   the adapter's name, such as {@code rexs}
     * @param key       stable for this structure across calls and restarts
     * @param envelope  every block the structure may write
     * @param entrances known entrance approaches to keep free, or an empty list
     */
    public Result decide(String adapter, String key, Box envelope, List<Box> entrances) {
        return ledger.decideExternal(adapter, key, envelope, entrances);
    }
}
