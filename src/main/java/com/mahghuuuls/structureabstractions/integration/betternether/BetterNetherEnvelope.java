package com.mahghuuuls.structureabstractions.integration.betternether;

import com.mahghuuuls.structureabstractions.geometry.Box;

/** The spaces of BetterNether's structures, worked out from the verified 0.1.9.4 build before its first block. */
final class BetterNetherEnvelope {

    /** The lava of a city's caves can flow this far past the blocks the city writes. */
    private static final int FLOW = 8;

    /** Its largest small building is 15 by 11 by 15 blocks around the spot; the two more are for its edge. */
    private static final int BUILDING = 9;

    private BetterNetherEnvelope() {
    }

    /**
     * Everything a city may write: a chunk of a city covers the blocks 8 to 23 past the chunk's
     * corner. All heights are taken, because its caves reach from near the bottom to y 125.
     */
    static Box city(int chunkMinX, int chunkMinZ, int chunkMaxX, int chunkMaxZ) {
        return Box.between(chunkMinX * 16 + 8 - FLOW, 0, chunkMinZ * 16 + 8 - FLOW,
                chunkMaxX * 16 + 23 + FLOW, 255, chunkMaxZ * 16 + 23 + FLOW);
    }

    /** The name of one city: the chunk of its center. */
    static String cityKey(int chunkX, int chunkZ) {
        return "city@" + chunkX + "," + chunkZ;
    }

    /** Everything a small building or altar may write around its spot. One kind of room is sunk 5 blocks into the ground. */
    static Box building(int x, int y, int z) {
        return Box.between(x - BUILDING, Math.max(0, y - 5), z - BUILDING, x + BUILDING, Math.min(255, y + 17), z + BUILDING);
    }

    static String buildingKey(int x, int y, int z) {
        return "building@" + x + "," + y + "," + z;
    }
}
