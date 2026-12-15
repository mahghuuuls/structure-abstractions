package com.mahghuuuls.structureabstractions.ledger;

import javax.annotation.Nullable;

import com.mahghuuuls.structureabstractions.api.RejectionReason;

/** The ledger's answer to a candidate: the new placement, or the reason it was refused. */
public final class ReserveResult {

    private final Placement placement;
    private final RejectionReason reason;
    private final String notSaved;

    private ReserveResult(Placement placement, RejectionReason reason, String notSaved) {
        this.placement = placement;
        this.reason = reason;
        this.notSaved = notSaved;
    }

    static ReserveResult reserved(Placement placement) {
        return new ReserveResult(placement, null, null);
    }

    static ReserveResult refused(RejectionReason reason) {
        return new ReserveResult(null, reason, null);
    }

    static ReserveResult notSaved(String why) {
        return new ReserveResult(null, null, why);
    }

    public boolean reserved() {
        return placement != null;
    }

    /** The new placement, when reserved. */
    @Nullable
    public Placement placement() {
        return placement;
    }

    /** Why the record of a requested placement could not be saved, so that nothing was reserved, or null. */
    @Nullable
    public String notSaved() {
        return notSaved;
    }

    /** Why the candidate was refused, when it was. */
    @Nullable
    public RejectionReason reason() {
        return reason;
    }
}
