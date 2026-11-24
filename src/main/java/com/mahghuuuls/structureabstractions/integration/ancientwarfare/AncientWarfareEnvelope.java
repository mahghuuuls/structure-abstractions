package com.mahghuuuls.structureabstractions.integration.ancientwarfare;

import com.mahghuuuls.structureabstractions.geometry.Box;

/**
 * Every block one Ancient Warfare 2 structure or town may write, from the verified 2.9.20 build.
 * Before a structure is built, Ancient Warfare 2 smooths a border around its template box,
 * clears up to 50 blocks above it and fills below it, down to near the world's bottom where the
 * ground is open; after it, tree clearing scans 10 blocks around the box. For every chunk that
 * holds a smoothed border block it runs that chunk's biome decoration again (ores, plants,
 * lakes), which writes from the chunk's own first block to 31 blocks on, on each axis, as the
 * game's population does. A town smooths a border around its exterior bounds, up to 20 blocks,
 * the same way. Decoration places springs and lets their liquid flow at once, and a write next
 * to a liquid can set it flowing, so the envelope adds one full water spread, 8 blocks, around
 * all of that; liquid falling down a slope and spreading again can, rarely, go further. The
 * envelope covers the world's full height.
 */
final class AncientWarfareEnvelope {

    /** How far tree clearing scans around a structure's box. */
    static final int TREE_CLEARING = 10;
    /** The most a town's border smoothing reaches beyond its exterior bounds. */
    static final int TOWN_BORDER = 20;
    /** How far a chunk's decoration writes past the chunk's first block, on each axis. */
    static final int DECORATION_REACH = 31;
    /** One full water spread for a liquid that flows at once. */
    static final int LIQUID_SPREAD = 8;
    static final int WORLD_BOTTOM = 0;
    static final int WORLD_TOP = 255;

    private AncientWarfareEnvelope() {
    }

    /**
     * @param box    the template's box where Ancient Warfare 2 places it
     * @param border the template's border size; with none, no border is smoothed or decorated
     */
    static Box structure(Box box, int border) {
        // With a border, the decorated chunks already reach past the border itself.
        Box near = columns(box, TREE_CLEARING + LIQUID_SPREAD);
        return border > 0 ? near.union(decorated(box, border)) : near;
    }

    /** @param exterior the town's exterior bounds */
    static Box town(Box exterior) {
        int border = townBorder(exterior);
        return columns(exterior, border + TREE_CLEARING + LIQUID_SPREAD).union(decorated(exterior, border));
    }

    /** The width of a town's smoothed border: an eighth of its longer side, at most 20. */
    static int townBorder(Box exterior) {
        return Math.min(Math.max(exterior.sizeX(), exterior.sizeZ()) / 8, TOWN_BORDER);
    }

    /** The areas the decoration of every chunk under the box widened by the border writes into. */
    private static Box decorated(Box box, int border) {
        int minX = ((box.minX() - border) >> 4) << 4;
        int minZ = ((box.minZ() - border) >> 4) << 4;
        int maxX = (((box.maxX() + border) >> 4) << 4) + DECORATION_REACH;
        int maxZ = (((box.maxZ() + border) >> 4) << 4) + DECORATION_REACH;
        return Box.between(minX - LIQUID_SPREAD, WORLD_BOTTOM, minZ - LIQUID_SPREAD, maxX + LIQUID_SPREAD, WORLD_TOP, maxZ + LIQUID_SPREAD);
    }

    private static Box columns(Box box, int reach) {
        return Box.between(box.minX() - reach, WORLD_BOTTOM, box.minZ() - reach, box.maxX() + reach, WORLD_TOP, box.maxZ() + reach);
    }

    /** The gate key of a structure: its template and where Ancient Warfare 2 places it. */
    static String structureKey(String template, int x, int y, int z) {
        return template + "@" + x + "," + y + "," + z;
    }

    /** The gate key of a town: its center. */
    static String townKey(int centerX, int centerZ) {
        return "town@" + centerX + "," + centerZ;
    }
}
