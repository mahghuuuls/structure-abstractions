package com.mahghuuuls.structureabstractions.generation;

/**
 * The highest ground or liquid block of each column of one chunk, and the depth of its open sea: all
 * that a sky or island site needs to know of the land and water below it. For land that is not generated yet it is cheaper to make than a
 * {@link ChunkSummary}. Immutable.
 */
final class ChunkOutline {

    /** The height of a column that holds neither ground nor a liquid. */
    static final int EMPTY = -1;

    private final short[] highest = new short[256];
    private final byte[] waterDepth = new byte[256];

    private ChunkOutline() {
    }

    /** Reads each column from {@code top} down to its first block that is not open, and on to the floor where that is the open sea. */
    static ChunkOutline of(ChunkSummary.Reader blocks, int top, int seaSurface, ChunkSummary.SeaSurface sea) {
        ChunkOutline o = new ChunkOutline();
        for (int x = 0; x < 16; x++) {
            for (int z = 0; z < 16; z++) {
                int localX = x;
                int localZ = z;
                GroundRule.Kinds column = y -> blocks.at(localX, y, localZ);
                int found = highest(column, top);
                o.highest[(z << 4) | x] = (short) found;
                if (found == seaSurface) {
                    o.waterDepth[(z << 4) | x] = (byte) GroundRule.waterDepth(column, sea.water(x, z), seaSurface, found);
                }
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

    /** The depth of the open sea in a column ({@link GroundRule#waterDepth}). */
    int waterDepth(int localX, int localZ) {
        return waterDepth[(localZ << 4) | localX] & 0xFF;
    }

    /** The number of columns whose sea has another depth than in the other outline. */
    int waterDepthsUnlike(ChunkOutline other) {
        int n = 0;
        for (int i = 0; i < waterDepth.length; i++) {
            if (waterDepth[i] != other.waterDepth[i]) {
                n++;
            }
        }
        return n;
    }
}
