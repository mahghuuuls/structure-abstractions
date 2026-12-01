package com.mahghuuuls.structureabstractions.ledger;

/** Where one part of a placement is in its life. */
public enum PartState {
    /** Not written yet: its population area has not populated since the placement was reserved. */
    PENDING,
    /** Written inside its population area. */
    BUILT,
    /**
     * Not finished: the placement was suspended before this part was done. A part of a placement
     * built in parts failed its check before writing, so nothing of it was written; the one part
     * of a placement built in one step may have been stopped part way.
     */
    FAILED
}
