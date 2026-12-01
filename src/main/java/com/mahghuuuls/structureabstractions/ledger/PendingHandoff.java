package com.mahghuuuls.structureabstractions.ledger;

/**
 * A marker of a completed placement that waits for its chunk to load before it is handed to
 * its handler, once. Immutable.
 */
public final class PendingHandoff {

    private final String marker;
    private final int chunkX;
    private final int chunkZ;

    PendingHandoff(String marker, int chunkX, int chunkZ) {
        this.marker = marker;
        this.chunkX = chunkX;
        this.chunkZ = chunkZ;
    }

    public String marker() {
        return marker;
    }

    /** The chunk the marker lies in. */
    public int chunkX() {
        return chunkX;
    }

    /** The chunk the marker lies in. */
    public int chunkZ() {
        return chunkZ;
    }
}
