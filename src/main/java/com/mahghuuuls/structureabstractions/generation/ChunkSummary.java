package com.mahghuuuls.structureabstractions.generation;

import java.util.BitSet;

/**
 * What the large and underground checks need to know about one chunk: for every block, whether
 * it is solid ground, loose ground that falls, open space, water or lava. Built from a real chunk
 * or from a preview, and kept apart from world access so the checks can be tested without a game.
 */
final class ChunkSummary {

    /** What one block is to the ground checks. */
    enum Kind {
        /** Holds up what is on it and is natural rock or soil. */
        SOLID,
        /** Sand, gravel and the like: solid only when what is under it holds it up. */
        FALLING,
        /** Air, plants, leaves, logs, snow layers and other blocks the ground search passes over. */
        OPEN,
        WATER,
        LAVA
    }

    /** Reads the kind of a block of one chunk; local coordinates 0 to 15. */
    interface Reader {
        Kind at(int localX, int y, int localZ);
    }

    /** Reads a column's height map value: one above its highest block that blocks light. */
    interface Heights {
        int at(int localX, int localZ);
    }

    static final int HEIGHT = 256;
    private static final int BLOCKS = 16 * 16 * HEIGHT;

    private final int chunkX;
    private final int chunkZ;
    private final BitSet open = new BitSet(BLOCKS);
    private final BitSet water = new BitSet(BLOCKS);
    private final BitSet lava = new BitSet(BLOCKS);
    private final BitSet falling = new BitSet(BLOCKS);
    private final int[] heights = new int[256];

    private ChunkSummary(int chunkX, int chunkZ) {
        this.chunkX = chunkX;
        this.chunkZ = chunkZ;
    }

    /** Reads every block and height map value of the chunk once. */
    static ChunkSummary of(int chunkX, int chunkZ, Reader reader, Heights heightMap) {
        ChunkSummary s = new ChunkSummary(chunkX, chunkZ);
        for (int x = 0; x < 16; x++) {
            for (int z = 0; z < 16; z++) {
                s.heights[(z << 4) | x] = heightMap.at(x, z);
                for (int y = 0; y < HEIGHT; y++) {
                    int i = index(x, y, z);
                    switch (reader.at(x, y, z)) {
                        case OPEN:
                            s.open.set(i);
                            break;
                        case WATER:
                            s.water.set(i);
                            break;
                        case LAVA:
                            s.lava.set(i);
                            break;
                        case FALLING:
                            s.falling.set(i);
                            break;
                        default:
                            break;
                    }
                }
            }
        }
        return s;
    }

    private static int index(int x, int y, int z) {
        return (y << 8) | (z << 4) | x;
    }

    int chunkX() {
        return chunkX;
    }

    int chunkZ() {
        return chunkZ;
    }

    /** The kind of a block; heights outside 0 to 255 are open. */
    Kind kind(int localX, int y, int localZ) {
        if (y < 0 || y >= HEIGHT) {
            return Kind.OPEN;
        }
        int i = index(localX, y, localZ);
        if (open.get(i)) {
            return Kind.OPEN;
        }
        if (water.get(i)) {
            return Kind.WATER;
        }
        if (lava.get(i)) {
            return Kind.LAVA;
        }
        return falling.get(i) ? Kind.FALLING : Kind.SOLID;
    }

    /** The ground height of a column, by {@link GroundRule#groundHeight} from its height map value, as {@link Terrain#groundHeight}. */
    int groundHeight(int localX, int localZ, boolean allowWater) {
        return GroundRule.groundHeight(y -> kind(localX, y, localZ), heights[(localZ << 4) | localX], allowWater);
    }

    /**
     * True when the block holds up what is around it for the underground checks: solid, or
     * falling with solid ground under its whole run.
     */
    boolean holds(int localX, int y, int localZ) {
        Kind k = kind(localX, y, localZ);
        if (k == Kind.SOLID) {
            return true;
        }
        if (k != Kind.FALLING) {
            return false;
        }
        int under = y - 1;
        while (under >= 0 && kind(localX, under, localZ) == Kind.FALLING) {
            under--;
        }
        return under >= 0 && kind(localX, under, localZ) == Kind.SOLID;
    }

    /** How two summaries of the same chunk differ: columns whose ground height differs and blocks whose kind differs. */
    static final class Difference {
        final int columns;
        final int blocks;
        final String firstBlock;

        Difference(int columns, int blocks, String firstBlock) {
            this.columns = columns;
            this.blocks = blocks;
            this.firstBlock = firstBlock;
        }

        boolean none() {
            return columns == 0 && blocks == 0;
        }
    }

    Difference differenceFrom(ChunkSummary other) {
        int columns = 0;
        for (int x = 0; x < 16; x++) {
            for (int z = 0; z < 16; z++) {
                if (groundHeight(x, z, false) != other.groundHeight(x, z, false)) {
                    columns++;
                }
            }
        }
        int blocks = 0;
        String first = null;
        for (int y = 0; y < HEIGHT; y++) {
            for (int z = 0; z < 16; z++) {
                for (int x = 0; x < 16; x++) {
                    Kind a = kind(x, y, z);
                    Kind b = other.kind(x, y, z);
                    if (a != b) {
                        blocks++;
                        if (first == null) {
                            first = (chunkX * 16 + x) + " " + y + " " + (chunkZ * 16 + z) + ": " + a + " here, " + b + " there";
                        }
                    }
                }
            }
        }
        return new Difference(columns, blocks, first);
    }
}
