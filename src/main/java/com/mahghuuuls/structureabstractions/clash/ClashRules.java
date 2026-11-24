package com.mahghuuuls.structureabstractions.clash;

import com.mahghuuuls.structureabstractions.geometry.Box;

/**
 * The clash rules that need no world: which changes are natural, how a column is hashed, and
 * which chunks can still write into a placement. The monitor turns blocks into {@link Kind}s.
 */
final class ClashRules {

    /** What a block is, as far as the natural-change filter cares. */
    enum Kind {
        /** Sand, gravel and other blocks that fall by themselves. */
        FALLING,
        LEAVES,
        SNOW_LAYER,
        /** Flowers, grass, saplings, crops and other plants. */
        PLANT,
        /** Water, lava and other fluids. */
        FLUID,
        /** Grass blocks, dirt, mycelium, podzol, farmland and grass paths, which turn into each other. */
        SOIL,
        AIR,
        OTHER
    }

    private ClashRules() {
    }

    /**
     * Whether a cell's change from the block the build placed to the block there now is natural:
     * the placed block falls, decays, melts or grows on its own, a fluid is involved on either
     * side, or soil turned into other soil. Everything else counts as a clash, a placed block
     * turned into air included.
     */
    static boolean natural(Kind placed, Kind now) {
        switch (placed) {
            case FALLING:
            case LEAVES:
            case SNOW_LAYER:
            case PLANT:
            case FLUID:
                return true;
            case SOIL:
                return now == Kind.SOIL || now == Kind.FLUID;
            default:
                return now == Kind.FLUID;
        }
    }

    /** Folds one cell (its height and block state id) into a column's hash; start from {@link #EMPTY}. */
    static int mix(int hash, int y, int stateId) {
        hash = (hash ^ y) * 0x01000193;
        return (hash ^ stateId) * 0x01000193;
    }

    /** The hash of a column without cells. */
    static final int EMPTY = 0x811c9dc5;

    /**
     * The first and last chunk along one axis whose population can write into the blocks from min
     * to max. The game populates a chunk only when the chunks after it on both axes are loaded,
     * and its features stay within that chunk and those neighbours: chunk k writes blocks 16k to
     * 16k + 31. So chunk k reaches the blocks when 16k <= max and 16k + 31 >= min.
     */
    static int[] writerChunkRange(int min, int max) {
        return new int[] {Math.floorDiv(min - 31 + 15, 16), Math.floorDiv(max, 16)};
    }

    /**
     * The chunks whose population can still write into the columns of the box, as chunk x and z
     * ranges: {first x, last x, first z, last z}.
     */
    static int[] writerChunks(Box columns) {
        int[] x = writerChunkRange(columns.minX(), columns.maxX());
        int[] z = writerChunkRange(columns.minZ(), columns.maxZ());
        return new int[] {x[0], x[1], z[0], z[1]};
    }

    /** The chunks the columns of the box lie in, as {first x, last x, first z, last z}. */
    static int[] touchedChunks(Box columns) {
        return new int[] {columns.minX() >> 4, columns.maxX() >> 4, columns.minZ() >> 4, columns.maxZ() >> 4};
    }

    /**
     * The chunks where a player ends a watch: the chunks the columns lie in and the chunks next to
     * them, since a player can reach blocks across a chunk border (owner decision).
     */
    static int[] contactChunks(Box columns) {
        int[] t = touchedChunks(columns);
        return new int[] {t[0] - 1, t[1] + 1, t[2] - 1, t[3] + 1};
    }
}
