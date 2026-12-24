package com.mahghuuuls.structureabstractions.generation;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

import javax.annotation.Nullable;

import net.minecraft.block.Block;
import net.minecraft.block.BlockFalling;
import net.minecraft.block.BlockHugeMushroom;
import net.minecraft.block.BlockLeaves;
import net.minecraft.block.BlockLog;
import net.minecraft.block.material.Material;
import net.minecraft.block.state.IBlockState;
import net.minecraft.init.Blocks;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.IBlockAccess;
import net.minecraft.world.chunk.Chunk;
import net.minecraftforge.fml.common.registry.ForgeRegistries;

/**
 * The one place game blocks are sorted into kinds: the {@link ChunkSummary} kinds, which {@link WorldTerrain} and the chunk
 * summaries both use with {@link GroundRule}, so the planner and the checks before each part read ground the same way;
 * and the tree wood, leaves and leaf decay states that the clear step and {@link CutTrees} use.
 */
final class BlockKinds {

    private BlockKinds() {
    }

    static ChunkSummary.Kind of(IBlockState state) {
        return of(state, Clouds.AETHER);
    }

    /** As {@link #of(IBlockState)}, with the block that is a cloud, or null without one. */
    static ChunkSummary.Kind of(IBlockState state, @Nullable Block cloud) {
        Material material = state.getMaterial();
        if (material == Material.WATER) {
            return ChunkSummary.Kind.WATER;
        }
        if (material.isLiquid()) {
            // Lava and every other liquid, a modded one too: never ground and never allowed.
            return ChunkSummary.Kind.LAVA;
        }
        if (state.getBlock() == cloud || passedOver(state)) {
            return ChunkSummary.Kind.OPEN;
        }
        return state.getBlock() instanceof BlockFalling ? ChunkSummary.Kind.FALLING : ChunkSummary.Kind.SOLID;
    }

    /**
     * The kind of a block to the underground rule: as {@link #of}, except that a bone block,
     * cobblestone, mossy cobblestone and a spawner, which natural ground holds only in a fossil,
     * a dungeon or where lava met water, are open, so a fossil or a dungeon never counts as solid
     * ground around an underground placement.
     */
    static ChunkSummary.Kind underground(IBlockState state) {
        Block block = state.getBlock();
        return block == Blocks.BONE_BLOCK || block == Blocks.COBBLESTONE || block == Blocks.MOSSY_COBBLESTONE || block == Blocks.MOB_SPAWNER
                ? ChunkSummary.Kind.OPEN : of(state);
    }

    /** What the block is to a structure on a floor: its {@link #of} kind, with natural ground told apart from other solid blocks. */
    static OpenSpace.Cell cell(IBlockState state) {
        ChunkSummary.Kind kind = of(state);
        return OpenSpace.Cell.of(kind, naturalGround(state));
    }

    /**
     * Solid blocks of rock or soil that the game or players build with, or that end the world: no
     * natural ground. Built blocks of other mods that have the material of rock cannot be told apart.
     */
    private static final Set<Block> NOT_NATURAL = new HashSet<>(Arrays.asList(Blocks.BEDROCK, Blocks.COBBLESTONE, Blocks.MOSSY_COBBLESTONE, Blocks.STONEBRICK,
            Blocks.BRICK_BLOCK, Blocks.NETHER_BRICK, Blocks.RED_NETHER_BRICK, Blocks.END_BRICKS, Blocks.BONE_BLOCK, Blocks.MOB_SPAWNER, Blocks.OBSIDIAN,
            Blocks.STONE_STAIRS, Blocks.STONE_BRICK_STAIRS, Blocks.BRICK_STAIRS, Blocks.SANDSTONE_STAIRS, Blocks.RED_SANDSTONE_STAIRS, Blocks.QUARTZ_STAIRS,
            Blocks.NETHER_BRICK_STAIRS, Blocks.PURPUR_STAIRS, Blocks.STONE_SLAB, Blocks.DOUBLE_STONE_SLAB, Blocks.STONE_SLAB2, Blocks.DOUBLE_STONE_SLAB2,
            Blocks.PURPUR_SLAB, Blocks.PURPUR_DOUBLE_SLAB, Blocks.COBBLESTONE_WALL, Blocks.NETHER_BRICK_FENCE, Blocks.QUARTZ_BLOCK, Blocks.PURPUR_BLOCK,
            Blocks.PURPUR_PILLAR, Blocks.PRISMARINE, Blocks.CONCRETE, Blocks.CONCRETE_POWDER, Blocks.COAL_BLOCK, Blocks.LAPIS_BLOCK, Blocks.FURNACE,
            Blocks.LIT_FURNACE, Blocks.DISPENSER, Blocks.DROPPER, Blocks.OBSERVER, Blocks.STONE_PRESSURE_PLATE, Blocks.FARMLAND, Blocks.GRASS_PATH, Blocks.HAY_BLOCK));

    /** True for a solid or falling block of natural rock, soil, sand, clay or ice, which a structure may stand on below a roof or in a cave. */
    static boolean naturalGround(IBlockState state) {
        return naturalGround(state, Clouds.AETHER);
    }

    static boolean naturalGround(IBlockState state, @Nullable Block cloud) {
        Material m = state.getMaterial();
        return state.getBlock() != cloud && (m == Material.ROCK || m == Material.GROUND || m == Material.GRASS || m == Material.SAND || m == Material.CLAY || m == Material.ICE
                || m == Material.PACKED_ICE || m == Material.CRAFTED_SNOW) && !NOT_NATURAL.contains(state.getBlock()) && !state.getBlock().hasTileEntity(state);
    }

    /** The clouds of the Aether, which have the material of ice and carry nothing. Looked up by name, once, when the first world is read. */
    private static final class Clouds {
        private static final ResourceLocation NAME = new ResourceLocation("aether_legacy", "aercloud");
        /** Null without the Aether. */
        @Nullable
        static final Block AETHER = ForgeRegistries.BLOCKS.containsKey(NAME) ? ForgeRegistries.BLOCKS.getValue(NAME) : null;
    }

    /** The plants BetterNether grows on the floors and ceilings of the Nether that have the material of wood, as planks do. */
    private static final Set<ResourceLocation> WOODEN_PLANTS = new HashSet<>();

    static {
        for (String name : new String[] {"wart_seed", "stalagnate_bottom", "stalagnate_middle", "stalagnate_top", "smoker", "lucis_mushroom",
                "red_large_mushroom", "brown_large_mushroom", "block_eyeball", "block_eyeball_small"}) {
            WOODEN_PLANTS.add(new ResourceLocation("betternether", name));
        }
    }

    /**
     * The wood of Natura's redwoods, which holds leaves too. A trunk up to 13 blocks wide stays high
     * ground, so nothing on or above the ground is planned where a redwood stands.
     */
    private static final ResourceLocation REDWOOD = new ResourceLocation("natura", "redwood_logs");

    /** Blocks the ground rule passes over: air, fire, clouds and what grows or lies on the ground, huge mushrooms too. */
    private static boolean passedOver(IBlockState state) {
        Material material = state.getMaterial();
        return material == Material.AIR || material == Material.FIRE || material == Material.LEAVES || material == Material.PLANTS
                || material == Material.VINE || material == Material.SNOW || material == Material.WEB || material == Material.CACTUS
                || material == Material.GOURD || treeWood(state);
    }

    /** A log, a huge mushroom block or another plant made of wood: what the ground rule passes over and what does not stay without the ground or the wood below it. */
    static boolean treeWood(@Nullable IBlockState state) {
        return state != null && (state.getBlock() instanceof BlockLog || state.getBlock() instanceof BlockHugeMushroom
                || state.getMaterial() == Material.WOOD && (WOODEN_PLANTS.contains(state.getBlock().getRegistryName())
                        || !REDWOOD.equals(state.getBlock().getRegistryName()) && holdsLeaves(state)));
    }

    /** Whether a wooden block keeps leaves from decaying, as the logs of mods do that have a block class of their own; asked without a place. */
    private static boolean holdsLeaves(IBlockState state) {
        try {
            return state.getBlock().canSustainLeaves(state, null, BlockPos.ORIGIN);
        } catch (RuntimeException | LinkageError e) {
            // Its answer depends on the place, which no log's does.
            return false;
        }
    }

    /** A block that holds up a tree or a huge mushroom: ground to the ground rule, solid or falling. */
    static boolean ground(IBlockState state) {
        ChunkSummary.Kind kind = of(state);
        return kind == ChunkSummary.Kind.SOLID || kind == ChunkSummary.Kind.FALLING;
    }

    /**
     * A leaf block of any kind, as the game's leaf decay asks the block itself; the decay looks
     * for a log through these. {@code blocks} may be null for the game's own blocks.
     */
    static boolean leaves(IBlockState state, @Nullable IBlockAccess blocks, BlockPos pos) {
        return state.getBlock().isLeaves(state, blocks, pos);
    }

    /**
     * A block that keeps leaves from decaying, as the game's leaf decay asks the block itself: a
     * log, or a modded block that says so. {@code blocks} may be null for the game's own blocks.
     */
    static boolean keepsLeaves(IBlockState state, @Nullable IBlockAccess blocks, BlockPos pos) {
        return state.getBlock().canSustainLeaves(state, blocks, pos);
    }

    /** A leaf block the game generated: one that decays. Leaves a player placed do not. */
    static boolean generatedLeaves(IBlockState state) {
        return state.getBlock() instanceof BlockLeaves && state.getPropertyKeys().contains(BlockLeaves.DECAYABLE)
                && state.getValue(BlockLeaves.DECAYABLE);
    }

    /** True when the leaf carries the game's decay check. */
    static boolean decayChecked(IBlockState leaf) {
        return leaf.getPropertyKeys().contains(BlockLeaves.CHECK_DECAY) && leaf.getValue(BlockLeaves.CHECK_DECAY);
    }

    /** The leaf with the game's decay check set, as the game sets it next to a log that is removed. */
    static IBlockState withDecayCheck(IBlockState leaf) {
        return leaf.getPropertyKeys().contains(BlockLeaves.CHECK_DECAY) ? leaf.withProperty(BlockLeaves.CHECK_DECAY, true) : leaf;
    }

    /** Water, or ice, which counts as water on the surface of the sea and nowhere else. */
    static boolean waterOrIce(IBlockState state) {
        Material material = state.getMaterial();
        return material == Material.WATER || material == Material.ICE;
    }

    /** The highest y at which the chunk can hold a block. */
    static int top(Chunk chunk) {
        return chunk.getTopFilledSegment() + 15;
    }

    /** The summary of a chunk as it is now, with its height map and its water at the surface of the sea. */
    static ChunkSummary summarize(Chunk chunk, int seaSurface) {
        return ChunkSummary.of(chunk.x, chunk.z, new ChunkBlocks(chunk), chunk::getHeightValue,
                seaSurface, (x, z) -> waterOrIce(chunk.getBlockState(x, seaSurface, z)));
    }

    /** The blocks of a chunk, read column by column: the same block mostly follows itself, so its answer is kept. */
    private static final class ChunkBlocks implements ChunkSummary.Reader {
        private final Chunk chunk;
        @Nullable
        private IBlockState last;
        private ChunkSummary.Kind kind;
        private boolean natural;

        ChunkBlocks(Chunk chunk) {
            this.chunk = chunk;
        }

        @Override
        public ChunkSummary.Kind at(int localX, int y, int localZ) {
            IBlockState state = chunk.getBlockState(localX, y, localZ);
            if (state != last) {
                last = state;
                kind = of(state);
                natural = naturalGround(state);
            }
            return kind;
        }

        @Override
        public boolean natural() {
            return natural;
        }
    }
}
