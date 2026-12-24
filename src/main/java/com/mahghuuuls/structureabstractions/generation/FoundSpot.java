package com.mahghuuuls.structureabstractions.generation;

import javax.annotation.Nullable;

import com.mahghuuuls.structureabstractions.api.RejectionReason;
import com.mahghuuuls.structureabstractions.geometry.VolumeSet;
import com.mahghuuuls.structureabstractions.ledger.IslandRecord;
import com.mahghuuuls.structureabstractions.ledger.SiteWork;

/**
 * What the rules of a mode answer for a spot: where the structure goes there and what is filled
 * beside its template, or a reason with its detail. Everything after the site rules, the candidate,
 * the rivals, the ledger and the record, uses this answer and never asks which mode gave it.
 */
final class FoundSpot {
    final int anchorY;
    final Foundation foundation;
    /** What an island keeps of its spot; null for any other mode. */
    @Nullable
    final IslandRecord island;
    /** What is added beside the template; empty for a spot that needs only a foundation or an island's fill. */
    final SiteWork work;
    /** The space reserved for all of that: exactly a foundation's, boxes around an island's, and the most that other work can need. */
    final VolumeSet reserved;
    /** The deepest foundation the ground needs, -1 when a column has no ground within reach, null when no foundation was looked for. */
    @Nullable
    final Integer foundationNeeded;
    @Nullable
    final RejectionReason reason;
    @Nullable
    final String detail;

    private FoundSpot(int anchorY, Foundation foundation, @Nullable IslandRecord island, SiteWork work, VolumeSet reserved, @Nullable Integer foundationNeeded,
                @Nullable RejectionReason reason, @Nullable String detail) {
        this.anchorY = anchorY;
        this.foundation = foundation;
        this.island = island;
        this.work = work;
        this.reserved = reserved;
        this.foundationNeeded = foundationNeeded;
        this.reason = reason;
        this.detail = detail;
    }

    /** How many blocks a build at the spot writes beside the template: its foundation, the fill of its island, and other work. */
    long blocksBeside(SiteMode.Spot spot) {
        if (island == null) {
            return foundation.volume().size() + work.size();
        }
        long[] cells = new long[1];
        BuiltBlocks.fill(island, spot.view, spot.anchorX, anchorY, spot.anchorZ, spot.columns, column -> cells[0] += column.sizeY());
        return cells[0];
    }

    static FoundSpot at(int anchorY) {
        return new FoundSpot(anchorY, Foundation.NONE, null, new SiteWork(), VolumeSet.empty(), null, null, null);
    }

    static FoundSpot at(int anchorY, Foundation foundation) {
        return new FoundSpot(anchorY, foundation, null, new SiteWork(), foundation.volume(), foundation.deepest(), null, null);
    }

    static FoundSpot at(int anchorY, IslandRecord island, VolumeSet fill) {
        return new FoundSpot(anchorY, Foundation.NONE, island, new SiteWork(), fill, null, null, null);
    }

    /** @param reserved the most that the work can need, once the real land is known */
    static FoundSpot at(int anchorY, SiteWork work, VolumeSet reserved) {
        return new FoundSpot(anchorY, Foundation.NONE, null, work, reserved, null, null, null);
    }

    static FoundSpot refused(RejectionReason reason, @Nullable String detail) {
        return new FoundSpot(0, Foundation.NONE, null, new SiteWork(), VolumeSet.empty(), null, reason, detail);
    }

    /** Refused by the foundation rules, after the foundation was worked out. */
    static FoundSpot refused(RejectionReason reason, int foundationNeeded) {
        return refused(reason, null, foundationNeeded);
    }

    static FoundSpot refused(RejectionReason reason, @Nullable String detail, @Nullable Integer foundationNeeded) {
        return new FoundSpot(0, Foundation.NONE, null, new SiteWork(), VolumeSet.empty(), foundationNeeded, reason, detail);
    }
}
