package com.mahghuuuls.structureabstractions.ledger;

import java.util.List;

import javax.annotation.Nullable;

import com.mahghuuuls.structureabstractions.geometry.Box;

import net.minecraft.world.World;

/**
 * Where adapters decide external structures. {@link #decide}: the first call for a key decides:
 * when the envelope, with the external margin, meets a library placement, the answer is cancel;
 * otherwise the envelope is recorded as an external reservation and the answer is proceed, and
 * later calls with the same key get the saved answer. {@link #record}, {@link #check} and
 * {@link #replace} cover structures that cannot be cancelled, small features and built extents.
 * Other external structures and vanilla structures play no part. Decisions are saved per dimension.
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
        /**
         * For a cancel this call made: the library placement the structure would meet, such as
         * {@code placement #4 of modid:hall}; null otherwise.
         */
        @Nullable
        public final String met;

        Result(Decision decision, boolean first) {
            this(decision, first, null);
        }

        Result(Decision decision, boolean first, @Nullable String met) {
            this.decision = decision;
            this.first = first;
            this.met = met;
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

    /**
     * Records an external structure its mod builds without asking first, so it cannot be
     * cancelled: the first call for a key records the envelope and answers proceed, also where it
     * meets a library placement; later calls get the saved answer. Library candidates then keep
     * away from it as from any recorded external structure.
     */
    public Result record(String adapter, String key, Box envelope, List<Box> entrances) {
        return ledger.recordExternal(adapter, key, envelope, entrances);
    }

    /**
     * Checks a small external feature that is not recorded, as vanilla trees are not: cancel when
     * it would meet a library placement as {@link #decide} would cancel it, proceed otherwise.
     * Nothing is saved, so library candidates do not keep away from it, and only a cancel is a
     * decision to report ({@link Result#first} true).
     */
    public Result check(String adapter, String key, Box envelope, List<Box> entrances) {
        return ledger.checkExternal(adapter, key, envelope, entrances);
    }

    /**
     * Replaces the envelope of an external structure {@link #decide} let proceed, once its mod has
     * built it: for a structure decided on its largest possible size, whose real extent is known
     * only after it is built. Its space stays held from the decision to the end of the build, and
     * library candidates then keep away from what was built. The answer is always proceed;
     * {@link Result#first} is true when the envelope was replaced, false when this key has no saved
     * proceed and nothing changed.
     *
     * @param envelope  every block the structure wrote
     * @param entrances known entrance approaches to keep free, or an empty list
     */
    public Result replace(String adapter, String key, Box envelope, List<Box> entrances) {
        return new Result(Decision.PROCEED, ledger.replaceExternal(adapter, key, envelope, entrances));
    }
}
