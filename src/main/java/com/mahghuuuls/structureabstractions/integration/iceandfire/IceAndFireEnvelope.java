package com.mahghuuuls.structureabstractions.integration.iceandfire;

import java.util.Arrays;
import java.util.List;

import com.mahghuuuls.structureabstractions.geometry.Box;

/**
 * Every block one Ice and Fire structure may write, from the verified RotN 2.1.0 build, for each
 * family. Most families choose their size while they build, so the box is the largest they can
 * reach from the position they start at; a pixie village and a graveyard know their area first.
 * Every envelope covers the world's full height: dens and hives dig deep, entrances climb to the
 * surface, foundations fill down to the ground.
 */
final class IceAndFireEnvelope {

    static final int WORLD_BOTTOM = 0;
    static final int WORLD_TOP = 255;

    /** A den's main shell: dragon age at most 124, radius age / 5 plus up to 7. */
    static final int DEN_RADIUS = 124 / 5 + 7;
    /** A den's side shells start this far out, in any horizontal direction but east. */
    static final int DEN_SIDE_OFFSET = DEN_RADIUS - 2;
    /** A den's side shells: two thirds of the main radius, twice, plus up to 7. */
    static final int DEN_SIDE_RADIUS = 2 * (DEN_RADIUS / 3) + 7;
    /** How far past its shell a den's decoration (gold piles, ceiling pieces) reaches. */
    static final int DEN_DECORATION = 2;

    /** A roost's outer ring at its largest site (radius 19), and its wall pieces 3 blocks along it. */
    static final int ROOST_REACH = 32 + 3;

    /** A hydra cave's sphere, and the swamp trees on its floor: leaves 3 around the trunk, vines 1 more. */
    static final int HYDRA_REACH = 9 + 3 + 1;
    /** A hydra cave's doorways: 2 or 3 blocks on each side of the center, through its wall at 9. */
    static final int HYDRA_DOOR_HALF = 3;
    static final int HYDRA_WALL = 9;

    /** A mausoleum's template, 21 by 30, at most 15 from its center in any rotation, and 12 around it for snow, supports and its approach. */
    static final int MAUSOLEUM_REACH = 15 + 12;

    /**
     * A myrmex hive at its largest: paths of up to 24 blocks from 9 blocks out of the main room,
     * rooms of radius up to 9 that start new paths 5 blocks from their center, 7 levels of rooms,
     * and an entrance that climbs one block sideways for each block up, taken as at most 64.
     */
    static final int HIVE_PATH = 24;
    static final int HIVE_LEVELS = 7;
    static final int HIVE_ENTRANCE_CLIMB = 64;
    static final int HIVE_REACH = Math.max(9 + HIVE_PATH + (HIVE_LEVELS - 1) * (5 + HIVE_PATH) + 9,
            9 + HIVE_PATH + (HIVE_LEVELS - 1) * (5 + HIVE_PATH) + HIVE_ENTRANCE_CLIMB + 6);
    /** Around a built hive's rooms and entrances: the main room's shell, the largest sphere it writes. */
    static final int HIVE_ROOM = 14;

    /**
     * Around a pixie village's or a graveyard's exact area: blocks next to what they write react
     * at once, as water flowing into a gap a graveyard opens.
     */
    static final int REACTION = 3;

    private IceAndFireEnvelope() {
    }

    /** A dragon den started at this position. */
    static Box den(int x, int z) {
        int around = DEN_SIDE_OFFSET + DEN_SIDE_RADIUS + DEN_DECORATION;
        int east = DEN_RADIUS + DEN_DECORATION;
        return Box.between(x - around, WORLD_BOTTOM, z - around, x + east, WORLD_TOP, z + around);
    }

    /** A dragon roost at its chosen site. */
    static Box roost(int x, int z) {
        return around(x, z, ROOST_REACH);
    }

    /** A hydra cave at its position. */
    static Box hydraCave(int x, int z) {
        return around(x, z, HYDRA_REACH);
    }

    /** The approaches through a hydra cave's four doorways, from its wall to the envelope's edge. */
    static List<Box> hydraDoorways(int x, int z) {
        return Arrays.asList(
                Box.between(x - HYDRA_DOOR_HALF, WORLD_BOTTOM, z - HYDRA_REACH, x + HYDRA_DOOR_HALF, WORLD_TOP, z - HYDRA_WALL),
                Box.between(x - HYDRA_DOOR_HALF, WORLD_BOTTOM, z + HYDRA_WALL, x + HYDRA_DOOR_HALF, WORLD_TOP, z + HYDRA_REACH),
                Box.between(x - HYDRA_REACH, WORLD_BOTTOM, z - HYDRA_DOOR_HALF, x - HYDRA_WALL, WORLD_TOP, z + HYDRA_DOOR_HALF),
                Box.between(x + HYDRA_WALL, WORLD_BOTTOM, z - HYDRA_DOOR_HALF, x + HYDRA_REACH, WORLD_TOP, z + HYDRA_DOOR_HALF));
    }

    /** A mausoleum around the position it chose its site from. */
    static Box mausoleum(int x, int z) {
        return around(x, z, MAUSOLEUM_REACH);
    }

    /** A myrmex hive before it is built, at its largest. */
    static Box hiveWorstCase(int x, int z) {
        return around(x, z, HIVE_REACH);
    }

    /**
     * A built myrmex hive: around its center, rooms and entrances, given as {x, z} pairs. Its paths
     * and entrance tunnels run between those points, so they lie inside.
     */
    static Box hiveBuilt(List<int[]> points) {
        int minX = Integer.MAX_VALUE;
        int minZ = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE;
        int maxZ = Integer.MIN_VALUE;
        for (int[] p : points) {
            minX = Math.min(minX, p[0]);
            minZ = Math.min(minZ, p[1]);
            maxX = Math.max(maxX, p[0]);
            maxZ = Math.max(maxZ, p[1]);
        }
        return Box.between(minX - HIVE_ROOM, WORLD_BOTTOM, minZ - HIVE_ROOM, maxX + HIVE_ROOM, WORLD_TOP, maxZ + HIVE_ROOM);
    }

    /** A pixie village: its pieces' area, clipped to where it is built, and the reaction around it. */
    static Box pixieVillage(int[] pieces, int[] clip) {
        return Box.between(Math.max(pieces[0], clip[0]) - REACTION, WORLD_BOTTOM, Math.max(pieces[1], clip[1]) - REACTION,
                Math.min(pieces[2], clip[2]) + REACTION, WORLD_TOP, Math.min(pieces[3], clip[3]) + REACTION);
    }

    /** A graveyard between two corners of its template, with the dirt filled below it, and the reaction around it. */
    static Box graveyard(int x1, int z1, int x2, int z2) {
        return Box.between(Math.min(x1, x2) - REACTION, WORLD_BOTTOM, Math.min(z1, z2) - REACTION,
                Math.max(x1, x2) + REACTION, WORLD_TOP, Math.max(z1, z2) + REACTION);
    }

    private static Box around(int x, int z, int reach) {
        return Box.between(x - reach, WORLD_BOTTOM, z - reach, x + reach, WORLD_TOP, z + reach);
    }

    /** The gate key of one structure: its family and the position it starts at. */
    static String key(String family, int x, int y, int z) {
        return family + "@" + x + "," + y + "," + z;
    }
}
