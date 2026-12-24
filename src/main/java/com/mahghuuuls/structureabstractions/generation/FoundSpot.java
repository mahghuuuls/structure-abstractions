package com.mahghuuuls.structureabstractions.generation;

import javax.annotation.Nullable;

import com.mahghuuuls.structureabstractions.api.RejectionReason;
import com.mahghuuuls.structureabstractions.geometry.VolumeSet;
import com.mahghuuuls.structureabstractions.ledger.IslandRecord;

/**
 * What the rules of a mode answer for a spot: where the structure goes there and what is filled
 * below its template, or a reason with its detail. Everything after the site rules, the candidate,
 * the rivals, the ledger and the record, uses this answer and never asks which mode gave it.
 */
final class FoundSpot {
    final int anchorY;
    final Foundation foundation;
    /** What an island keeps of its spot; null for any other mode. */
    @Nullable
    final IslandRecord island;
    /** The space reserved for the fill below the template: exactly a foundation's, and boxes around an island's. */
    final VolumeSet below;
    /** The deepest foundation the ground needs, -1 when a column has no ground within reach, null when no foundation was looked for. */
    @Nullable
    final Integer foundationNeeded;
    @Nullable
    final RejectionReason reason;
    @Nullable
    final String detail;

    private FoundSpot(int anchorY, Foundation foundation, @Nullable IslandRecord island, VolumeSet below, @Nullable Integer foundationNeeded,
                @Nullable RejectionReason reason, @Nullable String detail) {
        this.anchorY = anchorY;
        this.foundation = foundation;
        this.island = island;
        this.below = below;
        this.foundationNeeded = foundationNeeded;
        this.reason = reason;
        this.detail = detail;
    }

    /** How many blocks a build at the spot writes below the template: its foundation, or the fill of its island. */
    long blocksBelow(SiteMode.Spot spot) {
        if (island == null) {
            return below.size();
        }
        long[] cells = new long[1];
        BuiltBlocks.fill(island, spot.view, spot.anchorX, anchorY, spot.anchorZ, spot.columns, column -> cells[0] += column.sizeY());
        return cells[0];
    }

    static FoundSpot at(int anchorY) {
        return new FoundSpot(anchorY, Foundation.NONE, null, VolumeSet.empty(), null, null, null);
    }

    static FoundSpot at(int anchorY, Foundation foundation) {
        return new FoundSpot(anchorY, foundation, null, foundation.volume(), foundation.deepest(), null, null);
    }

    static FoundSpot at(int anchorY, IslandRecord island, VolumeSet fill) {
        return new FoundSpot(anchorY, Foundation.NONE, island, fill, null, null, null);
    }

    static FoundSpot refused(RejectionReason reason, @Nullable String detail) {
        return new FoundSpot(0, Foundation.NONE, null, VolumeSet.empty(), null, reason, detail);
    }

    /** Refused by the foundation rules, after the foundation was worked out. */
    static FoundSpot refused(RejectionReason reason, int foundationNeeded) {
        return refused(reason, null, foundationNeeded);
    }

    static FoundSpot refused(RejectionReason reason, @Nullable String detail, @Nullable Integer foundationNeeded) {
        return new FoundSpot(0, Foundation.NONE, null, VolumeSet.empty(), foundationNeeded, reason, detail);
    }
}
