package com.mahghuuuls.structureabstractions.generation;

import java.util.List;
import java.util.function.Function;
import java.util.Set;

import javax.annotation.Nullable;

import com.mahghuuuls.structureabstractions.geometry.Box;

import net.minecraft.block.state.IBlockState;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.ChunkPos;

/**
 * What candidate planning reads from a world: its identity and, per column, the ground height
 * and biome. Kept behind this interface so the planner's order of checks can be tested without
 * a game. The world-backed implementation reads only loaded chunks.
 */
interface Terrain {

    /** Returned by {@link #groundHeight} when the column is topped by a liquid that is not allowed. */
    int LIQUID = Integer.MIN_VALUE;

    int dimension();

    /** The registered name of the dimension's type, such as "overworld". */
    String dimensionType();

    boolean hasSkyLight();

    /** True when the dimension has a roof of bedrock over all its land, as the Nether has. */
    boolean roofed();

    long seed();

    /** Height of the world: blocks may be placed from 0 to this value minus 1. */
    int buildHeight();

    /** The height below which the land lies: {@link #buildHeight}, or less when the dimension is lower or {@link #roofed}. */
    int usableHeight();

    /**
     * Y of the top ground block of a column: the highest block that is not air, a plant, leaves,
     * a snow layer, a web, a cactus, a gourd or a tree trunk; {@link #LIQUID} when the first such
     * block from the top is lava, or water that the type does not allow.
     */
    int groundHeight(int x, int z, boolean allowWater);

    /**
     * Y of the highest ground or liquid block of a column, water and lava alike; what the ground
     * search passes over (air, plants, leaves, trunks, snow layers) does not count.
     * {@link ChunkOutline#EMPTY} when there is none.
     */
    int highestSurface(int x, int z);

    /** The height of the top water block of the sea: one below the sea level. */
    int seaSurface();

    /**
     * The depth of the open sea in a column, from {@link #seaSurface} down to the floor; 0 when the
     * column has none ({@link GroundRule#waterDepth}). Ice on the surface counts as water.
     */
    int waterDepth(int x, int z);

    /** The same in the land as it will be, for a chunk that was made {@link #readable}: {@link #waterDepth} may know only the surface. */
    default int waterDepthInFull(int x, int z) {
        return waterDepth(x, z);
    }

    /**
     * As {@link #readable}, for {@link #highestSurface} and {@link #waterDepth} only: cheaper for land that is not
     * generated yet. It does not make the vanilla structures near the chunk known.
     */
    @Nullable
    String surfaceReadable(int chunkX, int chunkZ);

    /**
     * True when the chunk was generated while the library was active. A chunk that is not loaded
     * is treated as pre-existing, so nothing is ever placed on the strength of a guess.
     */
    boolean isNewTerrain(int chunkX, int chunkZ);

    /**
     * The highest block at or below {@code y} and no lower than {@code y - limit} that
     * {@link #groundHeight} would accept as ground; air, liquids and the blocks that rule passes
     * over are not ground, and neither is a run of sand or gravel resting on any of those, which
     * may fall ({@link GroundRule}). {@link #NONE} when there is none in that range.
     */
    int groundBelow(int x, int y, int z, int limit);

    /** True when the position holds air. */
    boolean isAir(int x, int y, int z);

    /** The block at a position, or null where the land is only a preview, which knows kinds but no blocks. */
    @Nullable
    default IBlockState block(int x, int y, int z) {
        return null;
    }

    /** The kind of the block at a position to the underground rule ({@link BlockKinds#underground}); heights outside the world are open. */
    ChunkSummary.Kind undergroundKind(int x, int y, int z);

    /** What the block at a position is to a structure on a floor ({@link BlockKinds#cell}); heights outside the world are open. */
    OpenSpace.Cell cell(int x, int y, int z);

    /**
     * Makes the chunk's blocks readable when it can: null when they are, or the rejection reason
     * name when they are not ("old terrain" for a chunk of unknown age, "terrain" otherwise).
     * After that the vanilla structures that start up to 8 chunks from it are known to
     * {@link #vanillaPieces}.
     */
    @Nullable
    String readable(int chunkX, int chunkZ);

    /** Returned by {@link #groundBelow} when there is no ground in the range. */
    int NONE = Integer.MIN_VALUE + 1;

    /**
     * True when the chunk is loaded and its own decoration (population) has run. A test
     * placement runs outside population, so it asks this for every chunk whose decoration could
     * still write into it and for every chunk next to it.
     */
    boolean isLoadedAndDecorated(int chunkX, int chunkZ);

    /**
     * True while the game decorates a chunk somewhere in the save. The game marks a chunk as
     * decorated before it starts, so until it has finished {@link #isLoadedAndDecorated} also holds
     * for a chunk whose trees and lakes are still to come.
     */
    boolean decorationRunning();

    /**
     * The chunks whose population has started and whose own features are not done, other than the
     * one the library is asked for: the game was in the middle of them when it had to make more land.
     */
    List<ChunkPos> populating();

    ResourceLocation biome(int x, int z);

    /** The biome's Forge biome dictionary type names, upper case. */
    Set<String> biomeTypes(int x, int z);

    /**
     * Makes every vanilla structure known to {@link #vanillaPieces} that starts within
     * {@link VanillaStructureIndex#REACH} chunks of the columns, or tells why it cannot. The game itself
     * records those within {@link VanillaStructureIndex#RECORDED} chunks of a chunk it makes.
     */
    @Nullable
    String knowStarts(Box columns);

    /** The vanilla structure pieces that meet the area with the box the caller counts them with. */
    List<VanillaStructureIndex.Piece> vanillaPieces(Box area, Function<VanillaStructureIndex.Piece, Box> form);

    /** The world spawn point of the dimension as x and z, or null while the game still searches for it. */
    @Nullable
    int[] spawn();
}
