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

        /** Whether the solid or falling block read last is natural ground ({@link BlockKinds#naturalGround}). */
        default boolean natural() {
            return true;
        }
    }

    /** Reads a column's height map value: one above its highest block that blocks light. */
    interface Heights {
        int at(int localX, int localZ);
    }

    /** Tells whether the block of a column at the surface of the sea is water or ice ({@link BlockKinds#waterOrIce}). */
    interface SeaSurface {
        boolean water(int localX, int localZ);
    }

    static final int HEIGHT = 256;
    private static final int BLOCKS = 16 * 16 * HEIGHT;

    private final int chunkX;
    private final int chunkZ;
    private final BitSet open = new BitSet(BLOCKS);
    private final BitSet water = new BitSet(BLOCKS);
    private final BitSet lava = new BitSet(BLOCKS);
    private final BitSet falling = new BitSet(BLOCKS);
    /** The solid and falling blocks that are no natural ground: few, so the set stays small. */
    private final BitSet notNatural = new BitSet();
    private final int[] heights = new int[256];
    private final BitSet sea = new BitSet(256);
    private int seaSurface;

    private ChunkSummary(int chunkX, int chunkZ) {
        this.chunkX = chunkX;
        this.chunkZ = chunkZ;
    }

    /** Reads every block and height map value of the chunk once. */
    static ChunkSummary of(int chunkX, int chunkZ, Reader reader, Heights heightMap, int seaSurface, SeaSurface sea) {
        ChunkSummary s = new ChunkSummary(chunkX, chunkZ);
        s.seaSurface = seaSurface;
        for (int x = 0; x < 16; x++) {
            for (int z = 0; z < 16; z++) {
                s.heights[(z << 4) | x] = heightMap.at(x, z);
                s.sea.set((z << 4) | x, sea.water(x, z));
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
                            s.notNatural.set(i, !reader.natural());
                            break;
                        default:
                            s.notNatural.set(i, !reader.natural());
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

    /** What a block is to a structure on a floor; heights outside 0 to 255 are open. */
    OpenSpace.Cell cell(int localX, int y, int localZ) {
        Kind kind = kind(localX, y, localZ);
        return OpenSpace.Cell.of(kind, kind == Kind.OPEN || !notNatural.get(index(localX, y, localZ)));
    }

    /** The highest ground or liquid block of each column, and the depth of its water. */
    ChunkOutline outline() {
        return ChunkOutline.of(this::kind, HEIGHT - 1, seaSurface, (x, z) -> sea.get((z << 4) | x));
    }

    /** The depth of the open sea in a column ({@link GroundRule#waterDepth}). */
    int waterDepth(int localX, int localZ) {
        GroundRule.Kinds column = y -> kind(localX, y, localZ);
        return GroundRule.waterDepth(column, sea.get((localZ << 4) | localX), seaSurface, ChunkOutline.highest(column, HEIGHT - 1));
    }

    /** The ground height of a column, by {@link GroundRule#groundHeight} from its height map value, as {@link Terrain#groundHeight}. */
    int groundHeight(int localX, int localZ, boolean allowWater) {
        return GroundRule.groundHeight(y -> kind(localX, y, localZ), heights[(localZ << 4) | localX], allowWater);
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
