package com.mahghuuuls.structureabstractions.ledger;

import javax.annotation.Nullable;

import com.mahghuuuls.structureabstractions.api.RejectionReason;

/** The ledger's answer to a candidate: the new placement, or the reason it was refused. */
public final class ReserveResult {

    private final Placement placement;
    private final RejectionReason reason;

    private ReserveResult(Placement placement, RejectionReason reason) {
        this.placement = placement;
        this.reason = reason;
    }

    static ReserveResult reserved(Placement placement) {
        return new ReserveResult(placement, null);
    }

    static ReserveResult refused(RejectionReason reason) {
        return new ReserveResult(null, reason);
    }

    public boolean reserved() {
        return placement != null;
    }

    /** The new placement, when reserved. */
    @Nullable
    public Placement placement() {
        return placement;
    }

    /** Why the candidate was refused, when it was. */
    @Nullable
    public RejectionReason reason() {
        return reason;
    }
}
