package com.mahghuuuls.structureabstractions.integration.chocolatequest;

import com.mahghuuuls.structureabstractions.geometry.Box;
import java.util.List;

/**
 * Every block one Chocolate Quest Repoured structure may write, from the verified 2.8.0B build.
 * A structure is a list of parts: block parts write inside the box of their blocks, a plateau
 * builds a support hill from the ground up over its area widened by its wall size, and a cover
 * puts one block on top of each column of its area; entity parts write no block. A plateau and a
 * cover reach as deep or as high as the ground does, so the envelope covers the world's full
 * height. CQR writes blocks without notifying their neighbours; afterwards it goes over every
 * block of each 16 by 16 by 16 section it wrote into, turns grass under an opaque block into dirt
 * and lets liquids react, anywhere in that section. A block CQR replaces still runs its own
 * removal: a log marks leaves up to 4 blocks away for decay, and a rail, a redstone part or a
 * mixing liquid updates its neighbours. So the envelope is the union of the parts' areas rounded
 * out to whole chunks, widened by 4 blocks sideways, over the full height; a longer chain of
 * blocks reacting to their neighbours (such as plants breaking one after the other) can, rarely,
 * go further.
 */
final class ChocolateQuestEnvelope {

    /** How far a replaced block's own removal reaches: a log marks leaves this far away. */
    static final int REPLACED_BLOCK_REACH = 4;
    static final int WORLD_BOTTOM = 0;
    static final int WORLD_TOP = 255;
    /** The game's limit for block coordinates, on each side of 0. */
    static final int WORLD_LIMIT = 30_000_000;

    private ChocolateQuestEnvelope() {
    }

    /** One part's area as {min x, min z, max x, max z}: a block part's box. */
    static int[] blocks(int minX, int minZ, int maxX, int maxZ) {
        return new int[] {minX, minZ, maxX, maxZ};
    }

    /** A plateau: its area widened by its wall size. */
    static int[] plateau(int startX, int startZ, int endX, int endZ, int wallSize) {
        return new int[] {startX - wallSize, startZ - wallSize, endX + wallSize, endZ + wallSize};
    }

    /** A cover: its area. */
    static int[] cover(int startX, int startZ, int endX, int endZ) {
        return new int[] {startX, startZ, endX, endZ};
    }

    /** The union of the areas, rounded out to whole chunks and widened by the replaced-block reach, over the full height; null when there are none. */
    static Box of(List<int[]> areas) {
        if (areas.isEmpty()) {
            return null;
        }
        int minX = Integer.MAX_VALUE;
        int minZ = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE;
        int maxZ = Integer.MIN_VALUE;
        for (int[] a : areas) {
            minX = Math.min(minX, a[0]);
            minZ = Math.min(minZ, a[1]);
            maxX = Math.max(maxX, a[2]);
            maxZ = Math.max(maxZ, a[3]);
        }
        return Box.between(((minX >> 4) << 4) - REPLACED_BLOCK_REACH, WORLD_BOTTOM, ((minZ >> 4) << 4) - REPLACED_BLOCK_REACH,
                ((maxX >> 4) << 4) + 15 + REPLACED_BLOCK_REACH, WORLD_TOP, ((maxZ >> 4) << 4) + 15 + REPLACED_BLOCK_REACH);
    }

    /**
     * The Wall in the North: CQR builds one wall piece for each chunk of the chunk row at z =
     * -distance, from 8 blocks into that chunk to 7 blocks into the next one on x, and inside the
     * row on z. Each piece is also decided on its own, and its envelope reaches as far as any
     * other's: the row plus the replaced-block reach. The band is the same: that row, widened by the
     * reach on both sides, across the world, at full height, so that no library placement can stand
     * where it would later cancel a piece.
     */
    static Box wallBand(int distance) {
        int z = -distance * 16;
        return Box.between(-WORLD_LIMIT, WORLD_BOTTOM, z - REPLACED_BLOCK_REACH, WORLD_LIMIT - 1, WORLD_TOP, z + 15 + REPLACED_BLOCK_REACH);
    }

    /** The gate key of one structure: its name, with spaces as underscores, and CQR's position for it. */
    static String key(String name, int x, int y, int z) {
        return name.replace(' ', '_') + "@" + x + "," + y + "," + z;
    }

    /** The gate key of the Wall band. */
    static String wallKey(int distance) {
        return "wall_band@" + distance;
    }
}
