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

    private TestPlacement(Placement placement, RejectionReason reason, String notAttempted) {
        this.placement = placement;
        this.reason = reason;
        this.notAttempted = notAttempted;
    }

    static TestPlacement placed(Placement placement) {
        return new TestPlacement(placement, null, null);
    }

    static TestPlacement refused(RejectionReason reason) {
        return new TestPlacement(null, reason, null);
    }

    static TestPlacement notAttempted(String why) {
        return new TestPlacement(null, null, why);
    }

    /** The built test placement, or null. */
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
