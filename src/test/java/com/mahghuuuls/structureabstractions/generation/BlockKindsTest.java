package com.mahghuuuls.structureabstractions.generation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Proxy;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import net.minecraft.block.Block;
import net.minecraft.block.BlockFalling;
import net.minecraft.block.BlockOldLog;
import net.minecraft.block.material.MapColor;
import net.minecraft.block.material.Material;
import net.minecraft.block.material.MaterialLiquid;
import net.minecraft.block.state.IBlockState;
import net.minecraft.init.Bootstrap;

class BlockKindsTest {

    @BeforeAll
    static void bootstrap() {
        Bootstrap.register();
    }

    /** A block state with the given material and block; nothing else is asked of it. */
    private static IBlockState state(Material material, Block block) {
        return (IBlockState) Proxy.newProxyInstance(IBlockState.class.getClassLoader(), new Class<?>[]{IBlockState.class}, (proxy, method, args) -> {
            switch (method.getName()) {
                case "getMaterial":
                    return material;
                case "getBlock":
                    return block;
                default:
                    throw new UnsupportedOperationException(method.getName());
            }
        });
    }

    @Test
    void blocksAreSortedLikeTheGroundRuleNeeds() {
        Block plain = new Block(Material.ROCK);
        Block falling = new BlockFalling(Material.SAND);
        assertEquals(ChunkSummary.Kind.SOLID, BlockKinds.of(state(Material.ROCK, plain)));
        assertEquals(ChunkSummary.Kind.SOLID, BlockKinds.of(state(Material.GROUND, plain)));
        assertEquals(ChunkSummary.Kind.FALLING, BlockKinds.of(state(Material.SAND, falling)));
        assertEquals(ChunkSummary.Kind.WATER, BlockKinds.of(state(Material.WATER, plain)));
        assertEquals(ChunkSummary.Kind.LAVA, BlockKinds.of(state(Material.LAVA, plain)));
        assertEquals(ChunkSummary.Kind.LAVA, BlockKinds.of(state(new MaterialLiquid(MapColor.PURPLE), plain)), "another mod's liquid is never ground");
        assertEquals(ChunkSummary.Kind.OPEN, BlockKinds.of(state(Material.AIR, plain)));
        assertEquals(ChunkSummary.Kind.OPEN, BlockKinds.of(state(Material.FIRE, plain)));
        assertEquals(ChunkSummary.Kind.OPEN, BlockKinds.of(state(Material.LEAVES, plain)));
        assertEquals(ChunkSummary.Kind.OPEN, BlockKinds.of(state(Material.PLANTS, plain)));
        assertEquals(ChunkSummary.Kind.OPEN, BlockKinds.of(state(Material.SNOW, plain)));
        assertEquals(ChunkSummary.Kind.OPEN, BlockKinds.of(state(Material.VINE, plain)));
        assertEquals(ChunkSummary.Kind.OPEN, BlockKinds.of(state(Material.WEB, plain)));
        assertEquals(ChunkSummary.Kind.OPEN, BlockKinds.of(state(Material.CACTUS, plain)));
        assertEquals(ChunkSummary.Kind.OPEN, BlockKinds.of(state(Material.GOURD, plain)));
        assertEquals(ChunkSummary.Kind.OPEN, BlockKinds.of(state(Material.WOOD, new BlockOldLog())), "a tree trunk is passed over");
        assertEquals(ChunkSummary.Kind.SOLID, BlockKinds.of(state(Material.WOOD, plain)), "planks and other wood are ground");
        assertEquals(ChunkSummary.Kind.OPEN, BlockKinds.of(net.minecraft.init.Blocks.BROWN_MUSHROOM_BLOCK.getDefaultState()),
                "a huge mushroom's cap is passed over like a tree");
        assertEquals(ChunkSummary.Kind.OPEN, BlockKinds.of(net.minecraft.init.Blocks.RED_MUSHROOM_BLOCK.getDefaultState()));
    }

    @Test
    void plantsOfBetterNetherThatAreMadeOfWoodArePassedOver() {
        for (String name : new String[] {"wart_seed", "stalagnate_bottom", "stalagnate_middle", "stalagnate_top", "smoker", "lucis_mushroom",
                "red_large_mushroom", "brown_large_mushroom", "block_eyeball", "block_eyeball_small"}) {
            IBlockState plant = state(Material.WOOD, new Block(Material.WOOD).setRegistryName("betternether", name));
            assertEquals(ChunkSummary.Kind.OPEN, BlockKinds.of(plant), name);
            assertEquals(ChunkSummary.Kind.OPEN, BlockKinds.underground(plant), name);
            assertEquals(OpenSpace.Cell.OPEN, BlockKinds.cell(plant), name);
        }
        IBlockState planks = state(Material.WOOD, new Block(Material.WOOD).setRegistryName("betternether", "stalagnate_planks"));
        assertEquals(OpenSpace.Cell.OTHER, BlockKinds.cell(planks), "a building's planks stay in the way");
        IBlockState other = state(Material.WOOD, new Block(Material.WOOD).setRegistryName("another", "smoker"));
        assertEquals(OpenSpace.Cell.OTHER, BlockKinds.cell(other), "only the plants of that mod");
    }


    private static Block holdsLeaves(String name) {
        return new Block(Material.WOOD) {
            @Override
            public boolean canSustainLeaves(IBlockState state, net.minecraft.world.IBlockAccess world, net.minecraft.util.math.BlockPos pos) {
                return true;
            }
        }.setRegistryName("natura", name);
    }

    /** Natura's trees: their logs are wood that holds leaves, but no block of the game's log class. */
    @Test
    void theLogsOfAModWithAClassOfItsOwnArePassedOver() {
        IBlockState log = state(Material.WOOD, holdsLeaves("overworld_logs"));
        assertEquals(ChunkSummary.Kind.OPEN, BlockKinds.of(log), "a branch in the air is no ground");
        assertTrue(BlockKinds.treeWood(log));
        IBlockState redwood = state(Material.WOOD, holdsLeaves("redwood_logs"));
        assertEquals(ChunkSummary.Kind.SOLID, BlockKinds.of(redwood), "no structure is planned where a redwood stands");
        assertFalse(BlockKinds.treeWood(redwood), "and none is cut down");
        IBlockState asks = state(Material.WOOD, new Block(Material.WOOD) {
            @Override
            public boolean canSustainLeaves(IBlockState state, net.minecraft.world.IBlockAccess world, net.minecraft.util.math.BlockPos pos) {
                return !world.isAirBlock(pos);
            }
        });
        assertEquals(ChunkSummary.Kind.SOLID, BlockKinds.of(asks), "a block that must know its place is taken for other wood");
    }

    @Test
    void aCloudCarriesNothing() {
        // It has the material of ice, as the clouds of the Aether.
        Block cloud = new Block(Material.ICE);
        IBlockState state = state(Material.ICE, cloud);
        assertEquals(ChunkSummary.Kind.OPEN, BlockKinds.of(state, cloud));
        assertFalse(BlockKinds.naturalGround(state, cloud));
        assertEquals(ChunkSummary.Kind.SOLID, BlockKinds.of(state, null), "ice of any other kind is ground");
        IBlockState ice = net.minecraft.init.Blocks.ICE.getDefaultState();
        assertEquals(ChunkSummary.Kind.SOLID, BlockKinds.of(ice, cloud));
        assertTrue(BlockKinds.naturalGround(ice, cloud));
    }

    @Test
    void bedrockIsSolidAndABoneBlockIsNotForTheUndergroundRule() {
        assertEquals(ChunkSummary.Kind.SOLID, BlockKinds.underground(net.minecraft.init.Blocks.BEDROCK.getDefaultState()), "bedrock is solid ground");
        assertEquals(ChunkSummary.Kind.SOLID, BlockKinds.underground(net.minecraft.init.Blocks.STONE.getDefaultState()));
        assertEquals(ChunkSummary.Kind.OPEN, BlockKinds.underground(net.minecraft.init.Blocks.BONE_BLOCK.getDefaultState()), "a fossil");
        // A dungeon's blocks are open too, so a dungeon never counts as solid rock around a placement.
        assertEquals(ChunkSummary.Kind.OPEN, BlockKinds.underground(net.minecraft.init.Blocks.COBBLESTONE.getDefaultState()));
        assertEquals(ChunkSummary.Kind.OPEN, BlockKinds.underground(net.minecraft.init.Blocks.MOSSY_COBBLESTONE.getDefaultState()));
        assertEquals(ChunkSummary.Kind.OPEN, BlockKinds.underground(net.minecraft.init.Blocks.MOB_SPAWNER.getDefaultState()));
        assertEquals(ChunkSummary.Kind.SOLID, BlockKinds.of(net.minecraft.init.Blocks.COBBLESTONE.getDefaultState()), "on the surface it is ground");
        assertEquals(ChunkSummary.Kind.SOLID, BlockKinds.of(net.minecraft.init.Blocks.BONE_BLOCK.getDefaultState()), "the surface ground rule is unchanged");
    }
}
