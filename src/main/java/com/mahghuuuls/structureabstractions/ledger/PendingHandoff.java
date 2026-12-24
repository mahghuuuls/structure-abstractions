package com.mahghuuuls.structureabstractions.ledger;

import com.mahghuuuls.structureabstractions.definition.Marker;
import javax.annotation.Nullable;

/**
 * A marker of a completed placement that waits for its chunk to load before it is handed to
 * its handler, once. Immutable.
 */
public final class PendingHandoff {

    private final String marker;
    private final int chunkX;
    private final int chunkZ;
    /** Its x, y, z and facing in the world, or null when they are the template's to tell. */
    @Nullable
    private final int[] at;

    PendingHandoff(String marker, int chunkX, int chunkZ, @Nullable int[] at) {
        this.marker = marker;
        this.chunkX = chunkX;
        this.chunkZ = chunkZ;
        this.at = at == null ? null : at.clone();
    }

    /** The marker as it lies in the world, or null when only the template knows. */
    @Nullable
    public Marker placed() {
        return at == null ? null : new Marker(marker, at[0], at[1], at[2], at[3]);
    }

    @Nullable
    int[] at() {
        return at;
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
