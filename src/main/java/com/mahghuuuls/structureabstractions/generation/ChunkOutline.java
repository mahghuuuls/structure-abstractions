package com.mahghuuuls.structureabstractions.generation;

/**
 * The highest ground or liquid block of each column of one chunk: all that a sky site needs to
 * know of the land below it. For land that is not generated yet it is cheaper to make than a
 * {@link ChunkSummary}. Immutable.
 */
final class ChunkOutline {

    /** The height of a column that holds neither ground nor a liquid. */
    static final int EMPTY = -1;

    private final short[] highest = new short[256];

    private ChunkOutline() {
    }

    /** Reads each column from {@code top} down to its first block that is not open. */
    static ChunkOutline of(ChunkSummary.Reader blocks, int top) {
        ChunkOutline o = new ChunkOutline();
        for (int x = 0; x < 16; x++) {
            for (int z = 0; z < 16; z++) {
                int localX = x;
                int localZ = z;
                o.highest[(z << 4) | x] = (short) highest(y -> blocks.at(localX, y, localZ), top);
            }
        }
        return o;
    }

    /** The highest block of a column at or below {@code top} that is not open to the ground search, or {@link #EMPTY}. */
    static int highest(GroundRule.Kinds column, int top) {
        for (int y = top; y >= 0; y--) {
            if (column.at(y) != ChunkSummary.Kind.OPEN) {
                return y;
            }
        }
        return EMPTY;
    }

    int highest(int localX, int localZ) {
        return highest[(localZ << 4) | localX];
    }
}
