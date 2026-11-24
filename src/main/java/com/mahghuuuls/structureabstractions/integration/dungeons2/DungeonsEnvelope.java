package com.mahghuuuls.structureabstractions.integration.dungeons2;

import com.mahghuuuls.structureabstractions.geometry.Box;

/**
 * Every block one planned Dungeons2 dungeon may write, from the verified 2.1.0 build. The plan
 * holds the box of all its rooms over every level and its entrance room on the surface. Rooms,
 * hallways and shafts write inside that box or next to it. Doorways reach further: from a door,
 * Dungeons2 clears air onward through 5 blocks, at the entrance room's door and at hallway
 * doors, and a hallway door can stand one block outside a room, so a doorway can end 5 blocks
 * beyond the box. A liquid next to a written block can react at once and change one block
 * more. So the envelope is the rooms' box with the entrance room, widened by 6 blocks on every
 * side and by one block above and below.
 */
final class DungeonsEnvelope {

    /** How far a doorway, with one block for a liquid that reacts, may reach beyond the rooms' box sideways. */
    static final int SIDEWAYS_REACH = 6;
    /** How far writes next to the rooms' box, or a liquid that reacts, may reach above and below it. */
    static final int VERTICAL_REACH = 1;
    /** How far around the entrance room its approach reaches. */
    static final int APPROACH_MARGIN = 2;

    private DungeonsEnvelope() {
    }

    /**
     * @param rooms    the box of every room of every level
     * @param entrance the entrance room's box
     */
    static Box of(Box rooms, Box entrance) {
        Box base = rooms.union(entrance);
        return Box.between(base.minX() - SIDEWAYS_REACH, base.minY() - VERTICAL_REACH, base.minZ() - SIDEWAYS_REACH,
                base.maxX() + SIDEWAYS_REACH, base.maxY() + VERTICAL_REACH, base.maxZ() + SIDEWAYS_REACH);
    }

    /** The entrance approach: the entrance room widened sideways, at its own heights. */
    static Box approach(Box entrance) {
        return Box.between(entrance.minX() - APPROACH_MARGIN, entrance.minY(), entrance.minZ() - APPROACH_MARGIN,
                entrance.maxX() + APPROACH_MARGIN, entrance.maxY(), entrance.maxZ() + APPROACH_MARGIN);
    }

    /**
     * The gate key of one planned dungeon: its site and where its entrance room stands. A plan
     * is random, so a site planned again gets a new key and its own decision; the queue plans
     * each site once, and the key stays the same for that dungeon across restarts.
     */
    static String key(int siteX, int siteY, int siteZ, Box entrance) {
        return "site@" + siteX + "," + siteY + "," + siteZ + ";entrance@" + entrance.minX() + "," + entrance.minY() + "," + entrance.minZ();
    }
}
