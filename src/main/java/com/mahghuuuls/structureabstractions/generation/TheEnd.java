package com.mahghuuuls.structureabstractions.generation;

import javax.annotation.Nullable;

import com.mahghuuuls.structureabstractions.geometry.Box;

/**
 * What the game puts into the End that no other dimension has: the fight in its middle, and what it
 * adds to the outer land without telling mods.
 */
final class TheEnd {

    static final String TYPE = "the_end";

    /** World generation keeps the whole middle free, up to where the game makes the outer land. */
    static final int INNER = 1024;

    /** A request or a test placement keeps the dragon, the portal, the ring of gateways and the arrival platform free. */
    static final int FIGHT = 192;

    /** The highest block of the small islands the game adds far from the land. */
    static final int SMALL_ISLANDS_TOP = 70;

    /** How far a gateway can reach above the land: the game puts its middle up to 9 blocks above it, with 2 more. */
    static final int GATEWAY = 12;

    private TheEnd() {
    }

    static boolean is(Terrain terrain) {
        return TYPE.equals(terrain.dimensionType());
    }

    /** Why the columns are too near the middle of the End, or null; in any other dimension null. */
    @Nullable
    static String tooNear(Terrain terrain, Box columns, boolean generation) {
        if (!is(terrain)) {
            return null;
        }
        int far = generation ? INNER : FIGHT;
        long x = nearest(columns.minX(), columns.maxX());
        long z = nearest(columns.minZ(), columns.maxZ());
        return x * x + z * z <= (long) far * far ? "within " + far + " blocks of the middle of the End" : null;
    }

    private static int nearest(int min, int max) {
        return min > 0 ? min : Math.min(max, 0);
    }
}
