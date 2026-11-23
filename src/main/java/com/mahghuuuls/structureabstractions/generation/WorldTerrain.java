package com.mahghuuuls.structureabstractions.generation;

import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import com.mahghuuuls.structureabstractions.geometry.Box;

import net.minecraft.block.BlockFalling;
import net.minecraft.block.BlockLog;
import net.minecraft.block.material.Material;
import net.minecraft.block.state.IBlockState;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraft.world.biome.Biome;
import net.minecraft.world.chunk.Chunk;
import net.minecraftforge.common.BiomeDictionary;

/**
 * {@link Terrain} read from a server world. During population the planner asks only for columns
 * inside the populating chunk's population area, which the game keeps loaded; the anchor column
 * of an anchor-scope biome check can lie just outside it, and the game then answers from the
 * biome provider without loading a chunk. For a test placement the planner first makes sure the
 * chunks under and around the structure are loaded and decorated.
 */
final class WorldTerrain implements Terrain {

    private final World world;
    private final NewTerrainTracker tracker;
    private final VanillaStructureIndex vanilla;

    WorldTerrain(World world, NewTerrainTracker tracker, VanillaStructureIndex vanilla) {
        this.world = world;
        this.tracker = tracker;
        this.vanilla = vanilla;
    }

    @Override
    public List<VanillaStructureIndex.Piece> vanillaPieces(Box area) {
        return vanilla.near(world, area);
    }

    @Override
    public boolean isNewTerrain(int chunkX, int chunkZ) {
        Chunk chunk = world.getChunkProvider().getLoadedChunk(chunkX, chunkZ);
        return chunk != null && tracker.isNew(chunk);
    }

    @Override
    public boolean isLoadedAndDecorated(int chunkX, int chunkZ) {
        Chunk chunk = world.getChunkProvider().getLoadedChunk(chunkX, chunkZ);
        return chunk != null && chunk.isTerrainPopulated();
    }

    @Override
    public int dimension() {
        return world.provider.getDimension();
    }

    @Override
    public boolean hasSkyLight() {
        return world.provider.hasSkyLight();
    }

    @Override
    public long seed() {
        return world.getSeed();
    }

    @Override
    public int buildHeight() {
        return world.getHeight();
    }

    @Override
    public boolean isAir(int x, int y, int z) {
        return world.isAirBlock(new BlockPos(x, y, z));
    }

    @Override
    public int groundBelow(int x, int y, int z, int limit) {
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        return GroundRule.groundBelow(at -> {
            pos.setPos(x, at, z);
            IBlockState state = world.getBlockState(pos);
            if (state.getMaterial().isLiquid() || state.getMaterial() == Material.FIRE || passedOver(state)) {
                return GroundRule.Kind.PASSED_OVER;
            }
            return state.getBlock() instanceof BlockFalling ? GroundRule.Kind.FALLING : GroundRule.Kind.GROUND;
        }, y, limit);
    }

    /** Blocks the ground rule passes over: air and what grows or lies on the ground. */
    private static boolean passedOver(IBlockState state) {
        Material material = state.getMaterial();
        return material == Material.AIR || material == Material.LEAVES || material == Material.PLANTS || material == Material.VINE
                || material == Material.SNOW || material == Material.WEB || material == Material.CACTUS || material == Material.GOURD
                || state.getBlock() instanceof BlockLog;
    }

    @Override
    public int groundHeight(int x, int z, boolean allowWater) {
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos(x, world.getHeight(x, z), z);
        while (pos.getY() > 0) {
            IBlockState state = world.getBlockState(pos);
            Material material = state.getMaterial();
            if (material.isLiquid()) {
                if (material == Material.WATER && allowWater) {
                    pos.setY(pos.getY() - 1);
                    continue;
                }
                return LIQUID;
            }
            if (passedOver(state)) {
                pos.setY(pos.getY() - 1);
                continue;
            }
            return pos.getY();
        }
        return 0;
    }

    @Override
    public ResourceLocation biome(int x, int z) {
        return world.getBiome(new BlockPos(x, 64, z)).getRegistryName();
    }

    @Override
    public Set<String> biomeTypes(int x, int z) {
        Biome biome = world.getBiome(new BlockPos(x, 64, z));
        Set<String> types = new HashSet<>();
        for (BiomeDictionary.Type t : BiomeDictionary.getTypes(biome)) {
            types.add(t.getName().toUpperCase(Locale.ROOT));
        }
        return types;
    }
}
