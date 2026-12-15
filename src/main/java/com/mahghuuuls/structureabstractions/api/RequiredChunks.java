package com.mahghuuuls.structureabstractions.api;

/**
 * The chunks a placement request needs, as two rectangles of chunk positions with the same lowest
 * corner. Every chunk from the lowest corner to {@link #maxChunkX()}, {@link #maxChunkZ()} must be
 * loaded and decorated when the request is made. The game decorates a chunk only when its
 * neighbours to the east and south exist, so for land that does not exist yet load every chunk up
 * to {@link #generateMaxChunkX()}, {@link #generateMaxChunkZ()} and keep them loaded until the
 * request. Both ends are included. Immutable.
 */
public final class RequiredChunks {

    private final int minChunkX;
    private final int minChunkZ;
    private final int maxChunkX;
    private final int maxChunkZ;

    public RequiredChunks(int minChunkX, int minChunkZ, int maxChunkX, int maxChunkZ) {
        this.minChunkX = minChunkX;
        this.minChunkZ = minChunkZ;
        this.maxChunkX = maxChunkX;
        this.maxChunkZ = maxChunkZ;
    }

    public int minChunkX() {
        return minChunkX;
    }

    public int minChunkZ() {
        return minChunkZ;
    }

    /** The last chunk x that must be decorated. */
    public int maxChunkX() {
        return maxChunkX;
    }

    /** The last chunk z that must be decorated. */
    public int maxChunkZ() {
        return maxChunkZ;
    }

    /** The last chunk x to load so that the game decorates every needed chunk. */
    public int generateMaxChunkX() {
        return maxChunkX + 1;
    }

    /** The last chunk z to load so that the game decorates every needed chunk. */
    public int generateMaxChunkZ() {
        return maxChunkZ + 1;
    }

    @Override
    public String toString() {
        return "chunks " + minChunkX + " " + minChunkZ + " to " + maxChunkX + " " + maxChunkZ + " decorated (load up to " + generateMaxChunkX() + " "
                + generateMaxChunkZ() + ")";
    }
}
