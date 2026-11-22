package com.mahghuuuls.structureabstractions.ledger;

/** Where a placement is in its life. */
public enum PlacementState {
    /** Reserved; no block written yet. */
    APPROVED,
    /** Some blocks written; not finished. */
    UNDER_CONSTRUCTION,
    /** Every block built and checked. */
    COMPLETED,
    /** Stopped; keeps its reservation until an operator resolves it. */
    SUSPENDED,
    /** Resolved by an operator; its space is free again. */
    RELEASED
}
