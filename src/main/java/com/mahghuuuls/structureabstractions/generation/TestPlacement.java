package com.mahghuuuls.structureabstractions.generation;

import javax.annotation.Nullable;

import com.mahghuuuls.structureabstractions.api.RejectionReason;
import com.mahghuuuls.structureabstractions.ledger.Placement;

/**
 * What a test placement did: built a placement, refused it with a rejection reason, or did not
 * attempt it and says why. Exactly one of the three is set.
 */
public final class TestPlacement {

    @Nullable
    private final Placement placement;
    @Nullable
    private final RejectionReason reason;
    @Nullable
    private final String notAttempted;
    @Nullable
    private final String pausedAt;
    @Nullable
    private final String detail;

    private TestPlacement(Placement placement, RejectionReason reason, String notAttempted, String pausedAt, String detail) {
        this.placement = placement;
        this.reason = reason;
        this.notAttempted = notAttempted;
        this.pausedAt = pausedAt;
        this.detail = detail;
    }

    static TestPlacement placed(Placement placement, @Nullable String pausedAt) {
        return new TestPlacement(placement, null, null, pausedAt, null);
    }

    static TestPlacement refused(RejectionReason reason, @Nullable String detail) {
        return new TestPlacement(null, reason, null, null, detail);
    }

    static TestPlacement notAttempted(String why) {
        return new TestPlacement(null, null, why, null, null);
    }

    /** What the refusing rule met, when it says (a vanilla piece, for example), or null. */
    @Nullable
    public String detail() {
        return detail;
    }

    /** The developer pause point the build stopped at, or null when it ran to the end. */
    @Nullable
    public String pausedAt() {
        return pausedAt;
    }

    /** The reserved test placement, built or paused, or null. */
    @Nullable
    public Placement placement() {
        return placement;
    }

    /** The rule that refused the placement, or null. */
    @Nullable
    public RejectionReason reason() {
        return reason;
    }

    /** Why nothing was attempted, or null. */
    @Nullable
    public String notAttempted() {
        return notAttempted;
    }
}
