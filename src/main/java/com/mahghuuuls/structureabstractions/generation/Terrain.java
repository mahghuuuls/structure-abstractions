package com.mahghuuuls.structureabstractions.generation;

import java.util.Set;

import net.minecraft.util.ResourceLocation;

/**
 * What candidate planning reads from a world: its identity and, per column, the ground height
 * and biome. Kept behind this interface so the planner's order of checks can be tested without
 * a game. The world-backed implementation reads only loaded chunks.
 */
interface Terrain {

    /** Returned by {@link #groundHeight} when the column is topped by a liquid that is not allowed. */
    int LIQUID = Integer.MIN_VALUE;

    int dimension();

    boolean hasSkyLight();

    long seed();

    /** Height of the world: blocks may be placed from 0 to this value minus 1. */
    int buildHeight();

    /**
     * Y of the top ground block of a column: the highest block that is not air, a plant, leaves,
     * a snow layer, a web, a cactus, a gourd or a tree trunk; {@link #LIQUID} when the first such
     * block from the top is lava, or water that the type does not allow.
     */
    int groundHeight(int x, int z, boolean allowWater);

    /**
     * True when the chunk was generated while the library was active. A chunk that is not loaded
     * is treated as pre-existing, so nothing is ever placed on the strength of a guess.
     */
    boolean isNewTerrain(int chunkX, int chunkZ);

    /**
     * True when the chunk is loaded and its own decoration (population) has run. A test
     * placement runs outside population, so it asks this for every chunk whose decoration could
     * still write into it and for every chunk next to it.
     */
    boolean isLoadedAndDecorated(int chunkX, int chunkZ);

    ResourceLocation biome(int x, int z);

    /** The biome's Forge biome dictionary type names, upper case. */
    Set<String> biomeTypes(int x, int z);
}
