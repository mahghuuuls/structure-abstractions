package com.mahghuuuls.structureabstractions.integration.netherbackport;

import com.mahghuuuls.structureabstractions.geometry.Box;

/** The spaces of the structures of Unseen's Nether Backport, from the verified 0.9 build. */
final class NetherBackportEnvelope {

    /** The lava beside a bastion can flow this far when the bastion opens the rock around it. */
    private static final int FLOW = 8;

    /** Its largest ruined portal is 6 by 8 by 5 blocks and may be turned around its spot. */
    private static final int PORTAL = 8;

    private NetherBackportEnvelope() {
    }

    /** The box around all pieces of one bastion, with the space its lava may take. */
    static Box bastion(int minX, int minY, int minZ, int maxX, int maxY, int maxZ) {
        return Box.between(minX - FLOW, Math.max(0, minY - 2), minZ - FLOW, maxX + FLOW, Math.min(255, maxY + 2), maxZ + FLOW);
    }

    /**
     * The name of one bastion: the chunk it starts in and its box. Its layout is drawn anew each time, so one that
     * is laid out again in the same chunk, after a crash that lost the chunk, must be decided again.
     */
    static String bastionKey(int chunkX, int chunkZ, Box box) {
        return "bastion@" + chunkX + "," + chunkZ + " " + box;
    }

    static Box portal(int x, int y, int z) {
        return Box.between(x - PORTAL, Math.max(0, y - 1), z - PORTAL, x + PORTAL, Math.min(255, y + PORTAL), z + PORTAL);
    }

    static String portalKey(int x, int y, int z) {
        return "portal@" + x + "," + y + "," + z;
    }
}
