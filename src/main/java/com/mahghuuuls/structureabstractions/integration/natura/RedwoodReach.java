package com.mahghuuuls.structureabstractions.integration.natura;

import com.mahghuuuls.structureabstractions.geometry.Box;

/**
 * Every column one Natura redwood may write to, from the verified 4.6.2 build: its branches and
 * their leaves reach 22 blocks sideways from the center of the trunk. All heights are taken:
 * whether it comes close to a placement is asked by columns alone. It can reach 19 blocks down and
 * 153 up from its ground.
 */
final class RedwoodReach {

    /** How far a branch with its leaves reaches from the center of the trunk. */
    static final int SIDEWAYS = 22;

    private RedwoodReach() {
    }

    static Box of(int x, int z) {
        return Box.between(x - SIDEWAYS, 0, z - SIDEWAYS, x + SIDEWAYS, 255, z + SIDEWAYS);
    }

    /** The name of one tree in the log: its trunk's column. */
    static String key(int x, int z) {
        return "redwood@" + x + "," + z;
    }
}
