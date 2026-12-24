package com.mahghuuuls.structureabstractions.generation;

import javax.annotation.Nullable;

import com.mahghuuuls.structureabstractions.api.RejectionReason;
import com.mahghuuuls.structureabstractions.definition.Template;
import com.mahghuuuls.structureabstractions.geometry.VolumeSet;
import com.mahghuuuls.structureabstractions.ledger.IslandRecord;
import com.mahghuuuls.structureabstractions.ledger.SiteWork;
import com.mahghuuuls.structureabstractions.ledger.WayIn;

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
    /** The way that leads in, part of {@link #work}; null for a spot without one. */
    @Nullable
    final WayIn way;
    /** The template that is placed when the spot changes it, such as one with its door opened; null for the spot's own. */
    @Nullable
    final Template made;
    /** The space reserved for all of that: exactly a foundation's, boxes around an island's, and the most that other work can need. */
    final VolumeSet reserved;
    /** The deepest foundation the ground needs, -1 when a column has no ground within reach, null when no foundation was looked for. */
    @Nullable
    final Integer foundationNeeded;
    @Nullable
    final RejectionReason reason;
    @Nullable
    final String detail;
    /** The spot that was taken, for a mode that finds the turn or the length from the land; null for any other. */
    @Nullable
    final SiteMode.Spot turned;

    private FoundSpot(int anchorY, Foundation foundation, @Nullable IslandRecord island, SiteWork work, VolumeSet reserved, @Nullable Integer foundationNeeded,
                @Nullable RejectionReason reason, @Nullable String detail) {
        this(anchorY, foundation, island, work, reserved, foundationNeeded, reason, detail, null, null, null);
    }

    private FoundSpot(int anchorY, Foundation foundation, @Nullable IslandRecord island, SiteWork work, VolumeSet reserved, @Nullable Integer foundationNeeded,
                @Nullable RejectionReason reason, @Nullable String detail, @Nullable WayIn way, @Nullable Template made,
                @Nullable SiteMode.Spot turned) {
        this.turned = turned;
        this.way = way;
        this.made = made;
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

    /** @param free space beside the foundation that nothing may fill later */
    static FoundSpot at(int anchorY, Foundation foundation, VolumeSet free) {
        return new FoundSpot(anchorY, foundation, null, new SiteWork(), foundation.volume().union(free), foundation.deepest(), null, null);
    }

    static FoundSpot at(int anchorY, IslandRecord island, VolumeSet fill) {
        return new FoundSpot(anchorY, Foundation.NONE, island, new SiteWork(), fill, null, null, null);
    }

    /** @param reserved the most that the work can need, once the real land is known */
    static FoundSpot at(int anchorY, SiteWork work, VolumeSet reserved) {
        return new FoundSpot(anchorY, Foundation.NONE, null, work, reserved, null, null, null);
    }

    /** @param made the template with the door of the way opened */
    static FoundSpot withWay(int anchorY, SiteWork work, VolumeSet reserved, WayIn way, Template made) {
        return new FoundSpot(anchorY, Foundation.NONE, null, work, reserved, null, null, null, way, made, null);
    }

    /**
     * This answer with a slope beside the structure.
     *
     * @param most the most that the slope can need, once the real land is known
     */
    FoundSpot withSlope(SiteWork slope, VolumeSet most) {
        return new FoundSpot(anchorY, foundation, island, slope, reserved.union(most), foundationNeeded, reason, detail, way, made, turned);
    }

    /** This answer, found for one of the turns of an open spot, or for another length of it. */
    FoundSpot of(SiteMode.Spot turn) {
        return new FoundSpot(anchorY, foundation, island, work, reserved, foundationNeeded, reason, detail, way, made, turn);
    }

    /** The columns, turn and anchor that are used: the spot asked for, or the form of it that was found. */
    SiteMode.Spot used(SiteMode.Spot asked) {
        return turned == null ? asked : turned;
    }

    /** The template that is placed at the spot. */
    Template template(SiteMode.Spot spot) {
        return made == null ? used(spot).template : made;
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
