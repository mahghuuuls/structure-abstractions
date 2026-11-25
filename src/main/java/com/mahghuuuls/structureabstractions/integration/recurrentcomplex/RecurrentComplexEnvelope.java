package com.mahghuuuls.structureabstractions.integration.recurrentcomplex;

import com.mahghuuuls.structureabstractions.geometry.Box;

/**
 * Every block one Recurrent Complex structure may write, from the verified 1.4.8.7 build. A
 * structure writes its own box; its cloud transformers (the natural foundation under it and the
 * natural air around it) grow from its blocks into the world, each step losing part of its
 * strength, so they reach a few blocks past the box on each side; the natural air's last pass then
 * clears plants that cannot stay up to 2 blocks around its cloud, and a chain of floating leaves
 * or logs connected to them; its pillar transformers run a column up or down to the world's limit.
 * A structure Recurrent Complex builds chunk by chunk (natural ones, and those that replace
 * vanilla structures) writes only inside the population cells (chunks shifted by 8 blocks) its box
 * touches, whatever its transformers reach. So the envelope covers those whole cells and at least
 * the box widened sideways by the reach and the 2 blocks, over the world's full height.
 */
final class RecurrentComplexEnvelope {

    static final int WORLD_BOTTOM = 0;
    static final int WORLD_TOP = 255;
    /** How far around its cloud the natural air's last pass clears plants that cannot stay. */
    static final int AIR_CHECK = 2;
    /** A population cell: a chunk shifted by 8 blocks, the area one pass of a chunk-by-chunk build writes in. */
    static final int CELL = 16;
    static final int CELL_SHIFT = 8;
    /**
     * The reach taken when it cannot be worked out: a structure Recurrent Complex does not know by
     * name, or a cloud whose strength can fail to drop (randomization of 100% or more): one
     * population cell. A structure built chunk by chunk stays inside its cells anyway; one built at
     * once can go further, which the adapter's known limits say.
     */
    static final int UNKNOWN_REACH = 16;

    private RecurrentComplexEnvelope() {
    }

    /**
     * How far past the structure's blocks one cloud transformer can write. Its strength starts at
     * 1 on the structure's blocks and drops by {@code value / (side factor x distance)} per step,
     * where {@code value} varies around 1 by up to the randomization in percent; it writes while
     * the strength stays above 0, so at most {@code ceil(distance / lowest value) - 1} blocks; one
     * more is taken, to spare the rounding of the mod's float arithmetic. The side factor is at
     * most 1 (the natural foundation uses 0.5 sideways), so 1 is taken.
     *
     * @param distance      the transformer's expansion distance
     * @param randomization the transformer's expansion randomization, in percent
     */
    static int cloudReach(double distance, double randomization) {
        if (randomization >= 100 || distance < 0) {
            return UNKNOWN_REACH;
        }
        double lowestValue = 1 - randomization / 100;
        return (int) Math.ceil(distance / lowestValue);
    }

    /**
     * The whole population cells the box touches, and at least the box widened sideways by the
     * reach and the air's last pass, over the world's full height.
     */
    static Box of(int minX, int minZ, int maxX, int maxZ, int reach) {
        int r = reach + AIR_CHECK;
        return Box.between(Math.min(minX - r, cellStart(minX)), WORLD_BOTTOM, Math.min(minZ - r, cellStart(minZ)),
                Math.max(maxX + r, cellStart(maxX) + CELL - 1), WORLD_TOP, Math.max(maxZ + r, cellStart(maxZ) + CELL - 1));
    }

    /**
     * The area of a tree, big mushroom or cactus Recurrent Complex grows in place of a vanilla
     * one: the box widened sideways by the reach and the air's last pass, over the world's full
     * height, without the whole cells, as for a vanilla tree. A chain of leaves it clears can pass
     * it; the adapter's known limits say so.
     */
    static Box small(int minX, int minZ, int maxX, int maxZ, int reach) {
        int r = reach + AIR_CHECK;
        return Box.between(minX - r, WORLD_BOTTOM, minZ - r, maxX + r, WORLD_TOP, maxZ + r);
    }

    /** The first block of the population cell that holds this coordinate. */
    static int cellStart(int v) {
        return ((v - CELL_SHIFT) >> 4) * CELL + CELL_SHIFT;
    }

    /**
     * The gate key of one structure: its name and the lower corner of its box. Recurrent Complex
     * asks once per structure, before its first block, and builds the rest from its own save
     * without asking again; the start event that follows uses the same name and box.
     */
    static String key(String name, int x, int y, int z) {
        return name.replace(' ', '_').replace(';', '_') + "@" + x + "," + y + "," + z;
    }
}
