package com.mahghuuuls.structureabstractions.integration.doomlike;

import com.mahghuuuls.structureabstractions.geometry.Box;
import java.util.List;

/**
 * Every block one Doomlike Dungeons dungeon may write, from the verified 1.14.17 build. Its plan
 * is a square grid, {@code width} blocks a side, placed from {@code shiftX, shiftZ}; each chunk it
 * populates gets that chunk's part of the grid. Entrances are placed from a position 8 blocks
 * west and north of the grid's own (the plan's entrance offset): a stair or ladder writes one
 * block around it, from the dungeon up to the surface; a room on the surface writes up to 6
 * blocks around it, from its foundation on the ground to its roof, with its stair or ladder from
 * the dungeon's floor. The dungeon writes with block updates, so a chain of plants next to a
 * written block can react at once (3 blocks, as for Castle Dungeons), and it places water and lava
 * that keep flowing on later ticks, so the envelope also adds one full water spread (8 blocks), as
 * for Ancient Warfare 2; a longer chain or a liquid cascade can, rarely, go further. Entrances
 * reach the surface and rooms stand above it, so the envelope covers the world's full height.
 */
final class DoomlikeEnvelope {

    /** Sideways room for a chain of plants that reacts at once to a written block. */
    static final int SIDEWAYS_REACTION = 3;
    /** Sideways room for a liquid the dungeon places, which keeps flowing: one full water spread. */
    static final int LIQUID_SPREAD = 8;
    /** How far around its position a stair or ladder entrance writes. */
    static final int ENTRANCE_REACH = 1;
    /** How far around its position a room on the surface writes at most (its size is chosen when it is built). */
    static final int TOP_ROOM_REACH = 6;
    static final int WORLD_BOTTOM = 0;
    static final int WORLD_TOP = 255;

    private DoomlikeEnvelope() {
    }

    /** The grid's area as {min x, min z, max x, max z}. */
    static int[] grid(int shiftX, int shiftZ, int width) {
        return new int[] {shiftX, shiftZ, shiftX + width - 1, shiftZ + width - 1};
    }

    /** The world position of an entrance's grid coordinate: the dungeon's center chunk, half the grid back, 8 on. */
    static int entranceWorld(int gridCoordinate, int centerChunk, int width) {
        return gridCoordinate + centerChunk * 16 - width / 2 + 8;
    }

    /** An entrance's area around its world position. */
    static int[] entrance(int wx, int wz, boolean topRoom) {
        int r = topRoom ? TOP_ROOM_REACH : ENTRANCE_REACH;
        return new int[] {wx - r, wz - r, wx + r, wz + r};
    }

    /** An entrance's area over the full height, as the gate's entrance approach. */
    static Box entranceBox(int[] area) {
        return Box.between(area[0], WORLD_BOTTOM, area[1], area[2], WORLD_TOP, area[3]);
    }

    /** The union of the areas, widened sideways for reactions and liquid spread, over the full height. */
    static Box of(List<int[]> areas) {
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
        int reach = SIDEWAYS_REACTION + LIQUID_SPREAD;
        return Box.between(minX - reach, WORLD_BOTTOM, minZ - reach, maxX + reach, WORLD_TOP, maxZ + reach);
    }

    /**
     * The gate key of one planned dungeon: its center chunk, its size in chunks and its theme. The
     * plan follows from the world seed, that chunk and the theme, but Doomlike Dungeons picks the
     * theme in an order that can change from one start to the next, so after a restart a dungeon
     * can be planned again with another theme and size. Every part of the same plan asks about the
     * same key and gets the first decision; a plan made again differently gets a key and a decision
     * of its own, with its own envelope. The other way round, one key names one plan only while
     * Doomlike Dungeons' settings and theme files stay the same: if they change between starts, the
     * grid stays but the entrances can move, at most 3 blocks past the recorded envelope.
     */
    static String key(int centerChunkX, int centerChunkZ, int chunkWidth, String theme) {
        return "dungeon@" + centerChunkX + "," + centerChunkZ + ";size@" + chunkWidth + ";theme@" + theme.replace(' ', '_').replace(';', '_');
    }
}
