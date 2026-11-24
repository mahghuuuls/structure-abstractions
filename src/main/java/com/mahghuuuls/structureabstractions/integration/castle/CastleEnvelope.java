package com.mahghuuuls.structureabstractions.integration.castle;

import com.mahghuuuls.structureabstractions.geometry.Box;

/**
 * Every block one Castle Dungeons castle may write, from the verified 2.2p1 build. A castle is a
 * grid of nodes, w wide on x and h deep on z, in L layers (the roof layer included). Node (i, j)
 * of layer k stands at x = bx + 6i, y = maxY + 5k, z = bz + 6j; a node writes from 3 blocks before
 * to 3 blocks after its center on each side, up to 4 blocks above its floor, and a roof reaches
 * one block further sideways. The foundation fills empty blocks under the nodes, from maxY down
 * through the configured foundation thickness. A liquid next to a written block can react at
 * once and change one block more, and a plant next to one can break at once when its neighbour
 * changes, which can break the next plant in turn (seen 2 blocks out). So the envelope adds 3
 * blocks sideways and one above and below; a longer chain of breaking plants can, rarely, go
 * further.
 */
final class CastleEnvelope {

    /** Blocks between one node's center and the next. */
    static final int NODE_STEP = 6;
    /** Blocks between one layer's floor and the next. */
    static final int LAYER_STEP = 5;
    /** How far a roof reaches beyond its node's center sideways, and above its floor. */
    static final int ROOF_REACH = 4;
    /** Sideways room for a liquid or a chain of plants that reacts at once to a written block. */
    static final int SIDEWAYS_REACTION = 3;
    /** Room above and below for a liquid or a plant that reacts at once to a written block. */
    static final int VERTICAL_REACTION = 1;

    /** Sides of the ground layer an entrance can open to. */
    enum Side {
        WEST(-1, 0), EAST(1, 0), NORTH(0, -1), SOUTH(0, 1);

        final int dx;
        final int dz;

        Side(int dx, int dz) {
            this.dx = dx;
            this.dz = dz;
        }
    }

    private CastleEnvelope() {
    }

    /**
     * @param bx        the build position's x, the center of node (0, 0)
     * @param maxY      the build position's y, the ground layer's floor
     * @param bz        the build position's z
     * @param width     nodes on x
     * @param depth     nodes on z
     * @param layers    layers, the roof layer included
     * @param thickness the configured foundation thickness
     */
    static Box of(int bx, int maxY, int bz, int width, int depth, int layers, int thickness) {
        int reach = ROOF_REACH + SIDEWAYS_REACTION;
        return Box.between(bx - reach, maxY - (thickness - 1) - VERTICAL_REACTION, bz - reach,
                bx + NODE_STEP * (width - 1) + reach, maxY + LAYER_STEP * (layers - 1) + ROOF_REACH + VERTICAL_REACTION,
                bz + NODE_STEP * (depth - 1) + reach);
    }

    /**
     * The entrance: the doorway, 3 blocks wide and 3 high above the floor, in the outer wall of
     * ground-layer node (i, j) on the given side.
     */
    static Box entrance(int bx, int maxY, int bz, int i, int j, Side side) {
        int cx = bx + NODE_STEP * i + 3 * side.dx;
        int cz = bz + NODE_STEP * j + 3 * side.dz;
        int wideX = side.dx == 0 ? 1 : 0;
        int wideZ = side.dz == 0 ? 1 : 0;
        return Box.between(cx - wideX, maxY + 1, cz - wideZ, cx + wideX, maxY + 3, cz + wideZ);
    }

    /**
     * The gate key of one castle: its chunk. Castle Dungeons builds at most one castle for each
     * chunk it populates, at a random spot inside, so the chunk names the castle across restarts.
     */
    static String key(int chunkX, int chunkZ) {
        return "castle@" + chunkX + "," + chunkZ;
    }
}
