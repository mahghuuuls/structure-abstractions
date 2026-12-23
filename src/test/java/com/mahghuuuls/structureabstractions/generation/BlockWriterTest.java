package com.mahghuuuls.structureabstractions.generation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import java.util.ArrayDeque;
import java.util.Random;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import net.minecraft.block.state.IBlockState;
import net.minecraft.init.Blocks;
import net.minecraft.init.Bootstrap;
import net.minecraft.tileentity.TileEntityChest;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.EnumSkyBlock;
import net.minecraft.world.World;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.storage.ExtendedBlockStorage;

/** The two ways to write blocks against each other, and the light against the game's rule worked out here in a plain way. */
class BlockWriterTest {

    /** The land is 6 by 6 chunks; what is built lies in its middle. */
    private static final int SIDE = 96;
    private static final int HIGH = 160;
    private static IBlockState[] kinds;

    @BeforeAll
    static void bootstrap() {
        Bootstrap.register();
        kinds = new IBlockState[] {Blocks.STONE.getDefaultState(), Blocks.GLASS.getDefaultState(), Blocks.GLOWSTONE.getDefaultState(),
                Blocks.LEAVES.getDefaultState(), Blocks.WATER.getDefaultState(), Blocks.TORCH.getDefaultState(), Blocks.STONE_SLAB.getDefaultState(),
                Blocks.AIR.getDefaultState(), Blocks.CHEST.getDefaultState(), Blocks.REDSTONE_LAMP.getDefaultState()};
    }

    /** Hills with holes and lights in them, also outside the chunks that are built in, with the light they have by the rule. */
    private static SmallWorld land() {
        SmallWorld world = new SmallWorld();
        Random random = new Random(3);
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int x = 0; x < SIDE; x++) {
            for (int z = 0; z < SIDE; z++) {
                int height = 40 + (int) (6 * Math.sin(x / 7.0) + 6 * Math.cos(z / 9.0));
                for (int y = 0; y <= height; y++) {
                    boolean cave = y > 20 && y < 30 && (x / 6 + z / 5) % 2 == 0;
                    if (!cave) {
                        put(world, pos.setPos(x, y, z), random.nextInt(60) == 0 ? Blocks.GLOWSTONE.getDefaultState() : Blocks.STONE.getDefaultState());
                    }
                }
            }
        }
        // A roof with light below it from its sides, half of it further out than the light is worked out again.
        for (int x = 6; x < 31; x++) {
            for (int z = 10; z < 70; z++) {
                put(world, pos.setPos(x, 70, z), Blocks.STONE.getDefaultState());
            }
        }
        for (Chunk chunk : world.chunks.values()) {
            for (int y = 0; y < 5; y++) {
                if (chunk.getBlockStorageArray()[y] == Chunk.NULL_BLOCK_STORAGE) {
                    // The light of the hill tops reaches it.
                    chunk.getBlockStorageArray()[y] = new ExtendedBlockStorage(y << 4, true);
                }
            }
            chunk.generateSkylightMap();
        }
        byte[][] light = light(world);
        for (int cell = 0; cell < SIDE * SIDE * HIGH; cell++) {
            BlockPos at = at(cell);
            ExtendedBlockStorage section = world.getChunk(at).getBlockStorageArray()[at.getY() >> 4];
            if (section != Chunk.NULL_BLOCK_STORAGE) {
                section.setSkyLight(at.getX() & 15, at.getY() & 15, at.getZ() & 15, light[0][cell]);
                section.setBlockLight(at.getX() & 15, at.getY() & 15, at.getZ() & 15, light[1][cell]);
            }
        }
        assertLight(world, "the land before anything is built");
        return world;
    }

    private static void put(World world, BlockPos pos, IBlockState state) {
        Chunk chunk = world.getChunk(pos);
        ExtendedBlockStorage[] sections = chunk.getBlockStorageArray();
        if (sections[pos.getY() >> 4] == Chunk.NULL_BLOCK_STORAGE) {
            sections[pos.getY() >> 4] = new ExtendedBlockStorage(pos.getY() >> 4 << 4, true);
        }
        sections[pos.getY() >> 4].set(pos.getX() & 15, pos.getY() & 15, pos.getZ() & 15, state);
    }

    private static BlockPos at(int cell) {
        return new BlockPos(cell / HIGH / SIDE, cell % HIGH, cell / HIGH % SIDE);
    }

    private static int cell(BlockPos pos) {
        return (pos.getX() * SIDE + pos.getZ()) * HIGH + pos.getY();
    }

    /** Sky light and block light of the whole land by the rule: each cell passes its light on until nothing changes any more. */
    private static byte[][] light(World world) {
        byte[][] light = new byte[2][SIDE * SIDE * HIGH];
        ArrayDeque<BlockPos> open = new ArrayDeque<>();
        for (int kind = 0; kind < 2; kind++) {
            for (int cell = 0; cell < light[kind].length; cell++) {
                BlockPos pos = at(cell);
                boolean sky = true;
                if (kind == 0) {
                    sky = pos.getY() >= world.getChunk(pos).getHeightValue(pos.getX() & 15, pos.getZ() & 15);
                }
                light[kind][cell] = (byte) (kind == 0 ? (sky ? 15 : 0) : world.getBlockState(pos).getLightValue(world, pos));
                if (light[kind][cell] > 1) {
                    open.add(pos);
                }
            }
            while (!open.isEmpty()) {
                BlockPos from = open.remove();
                int l = light[kind][cell(from)];
                for (EnumFacing side : EnumFacing.VALUES) {
                    BlockPos to = from.offset(side);
                    if (to.getX() < 0 || to.getZ() < 0 || to.getX() >= SIDE || to.getZ() >= SIDE || to.getY() < 0 || to.getY() >= HIGH) {
                        continue;
                    }
                    int takes = Math.max(1, world.getBlockState(to).getLightOpacity(world, to));
                    if (takes < 15 && l - takes > light[kind][cell(to)]) {
                        light[kind][cell(to)] = (byte) (l - takes);
                        open.add(to);
                    }
                }
            }
        }
        return light;
    }

    private static void assertLight(SmallWorld world, String when) {
        byte[][] light = light(world);
        for (int cell = 0; cell < light[0].length; cell++) {
            BlockPos pos = at(cell);
            Chunk chunk = world.getChunk(pos);
            for (EnumSkyBlock kind : EnumSkyBlock.values()) {
                int expected = light[kind == EnumSkyBlock.SKY ? 0 : 1][cell];
                if (chunk.getLightFor(kind, pos) != expected) {
                    assertEquals(expected, chunk.getLightFor(kind, pos), when + ": " + kind + " at " + pos + " in " + world.getBlockState(pos));
                }
            }
        }
    }

    /** A building that covers old light and hill tops, one that floats high above, and holes dug into the ground. */
    private static void build(BlockWriter writer) {
        Random random = new Random(11);
        for (int x = 34; x < 58; x++) {
            for (int z = 36; z < 61; z++) {
                for (int y = 30; y < 60; y++) {
                    boolean wall = x == 34 || x == 57 || z == 36 || z == 60 || y % 6 == 0;
                    IBlockState state = random.nextInt(12) == 0 ? kinds[random.nextInt(kinds.length)]
                            : wall ? Blocks.STONEBRICK.getDefaultState() : Blocks.AIR.getDefaultState();
                    writer.set(new BlockPos(x, y, z), state);
                }
                writer.set(new BlockPos(x, 120, z), random.nextInt(9) == 0 ? kinds[random.nextInt(kinds.length)] : Blocks.STONEBRICK.getDefaultState());
                if ((x + z) % 11 == 0) {
                    writer.set(new BlockPos(x, 119, z), Blocks.GLOWSTONE.getDefaultState());
                }
            }
        }
    }

    @Test
    void theLightIsRightAfterTheBuildAndTheBlocksAreAsTheGameSetsThem() {
        SmallWorld fast = land();
        BlockWriter writer = BlockWriter.lightAtTheEnd(fast);
        build(writer);
        writer.finish();
        assertLight(fast, "after the build");

        SmallWorld game = land();
        writer = BlockWriter.blockByBlock(game);
        build(writer);
        writer.finish();
        int containers = 0;
        for (int cell = 0; cell < SIDE * SIDE * HIGH; cell++) {
            BlockPos pos = at(cell);
            if (game.getBlockState(pos) != fast.getBlockState(pos)) {
                assertEquals(game.getBlockState(pos), fast.getBlockState(pos), "at " + pos);
            }
            assertEquals(game.getTileEntity(pos) instanceof TileEntityChest, fast.getTileEntity(pos) instanceof TileEntityChest, "at " + pos);
            containers += fast.getTileEntity(pos) instanceof TileEntityChest ? 1 : 0;
            assertEquals(game.getHeight(pos), fast.getHeight(pos), "the height at " + pos);
        }
        assertNotEquals(0, containers);

        // Taking everything away again brings the light back.
        writer = BlockWriter.lightAtTheEnd(fast);
        for (int x = 34; x < 58; x++) {
            for (int z = 36; z < 61; z++) {
                for (int y = 30; y < 121; y++) {
                    writer.set(new BlockPos(x, y, z), Blocks.AIR.getDefaultState());
                }
            }
        }
        writer.finish();
        assertLight(fast, "after everything is gone");
    }

    /** A stone roof lets no sky light down; when it goes, the light below changes in sections where no block does. */
    @Test
    void theSectionsWhoseLightIsAnotherOneNowAreNamed() {
        SmallWorld world = new SmallWorld();
        BlockWriter writer = BlockWriter.lightAtTheEnd(world);
        for (int x = 16; x < 80; x++) {
            for (int z = 16; z < 80; z++) {
                writer.set(new BlockPos(x, 10, z), Blocks.STONE.getDefaultState());
                writer.set(new BlockPos(x, 85, z), Blocks.STONE.getDefaultState());
            }
        }
        writer.finish();
        Chunk middle = world.getChunk(2, 2);
        for (int y = 32; y < 80; y += 16) {
            put(world, new BlockPos(33, y, 33), Blocks.GLASS.getDefaultState());
        }
        LightRepair.of(world, java.util.Collections.singleton(net.minecraft.util.math.ChunkPos.asLong(2, 2))).run();
        for (int x = 32; x < 48; x++) {
            for (int z = 32; z < 48; z++) {
                put(world, new BlockPos(x, 85, z), Blocks.AIR.getDefaultState());
            }
        }
        int mask = LightRepair.of(world, java.util.Collections.singleton(net.minecraft.util.math.ChunkPos.asLong(2, 2))).run()
                .get(net.minecraft.util.math.ChunkPos.asLong(2, 2));
        assertEquals(15, middle.getLightFor(EnumSkyBlock.SKY, new BlockPos(40, 40, 40)));
        assertEquals(0b111100, mask & 0b111100, "sections 2 to 5: " + Integer.toBinaryString(mask));
    }

    @Test
    void aPlantInPlaceOfAStoneLetsTheLightThrough() {
        SmallWorld world = land();
        BlockWriter writer = BlockWriter.lightAtTheEnd(world);
        BlockPos at = new BlockPos(45, world.getHeight(45, 45) - 1, 45);
        writer.write(new BlockPos.MutableBlockPos(), new com.mahghuuuls.structureabstractions.definition.TemplateBlock(0, 0, 0,
                Blocks.YELLOW_FLOWER.getDefaultState(), null, false), com.mahghuuuls.structureabstractions.geometry.TemplateTransform.of(1, 1, 1,
                com.mahghuuuls.structureabstractions.geometry.Rotation.NONE, at.getX(), at.getY(), at.getZ()), true);
        writer.finish();
        assertEquals(Blocks.YELLOW_FLOWER, world.getBlockState(at).getBlock());
        assertEquals(at.getY(), world.getHeight(at).getY(), "it is no roof");
        assertLight(world, "after the plant");
    }

    private static void write(BlockWriter writer, BlockPos at, IBlockState state) {
        writer.write(new BlockPos.MutableBlockPos(), new com.mahghuuuls.structureabstractions.definition.TemplateBlock(0, 0, 0, state, null, false),
                com.mahghuuuls.structureabstractions.geometry.TemplateTransform.of(1, 1, 1, com.mahghuuuls.structureabstractions.geometry.Rotation.NONE,
                        at.getX(), at.getY(), at.getZ()), true);
    }

    @Test
    void aGardenOnTopOfASectionLeavesTheSkyLight() {
        SmallWorld world = land();
        BlockWriter writer = BlockWriter.lightAtTheEnd(world);
        assertTrue(world.getChunk(2, 2).getBlockStorageArray()[6] == Chunk.NULL_BLOCK_STORAGE, "nothing was ever above y 95");
        for (int x = 30; x < 50; x++) {
            for (int z = 30; z < 50; z++) {
                write(writer, new BlockPos(x, 95, z), Blocks.DIRT.getDefaultState());
                write(writer, new BlockPos(x, 96, z), Blocks.YELLOW_FLOWER.getDefaultState());
            }
        }
        writer.finish();
        assertLight(world, "above and below the garden");
    }

    @Test
    void theLastBlockOfAPlaceCountsAlsoAfterAPlant() {
        for (boolean fast : new boolean[] {false, true}) {
            SmallWorld world = land();
            BlockWriter writer = fast ? BlockWriter.lightAtTheEnd(world) : BlockWriter.blockByBlock(world);
            BlockPos at = new BlockPos(45, 96, 45);
            write(writer, at, Blocks.RED_FLOWER.getDefaultState());
            write(writer, at, Blocks.LADDER.getDefaultState());
            write(writer, at.up(), Blocks.LADDER.getDefaultState());
            write(writer, at.up(), Blocks.RED_FLOWER.getDefaultState());
            write(writer, at.up(2), Blocks.RED_FLOWER.getDefaultState());
            writer.set(at.up(2), Blocks.AIR.getDefaultState());
            writer.finish();
            assertEquals(Blocks.LADDER, world.getBlockState(at).getBlock(), "fast " + fast);
            assertEquals(Blocks.RED_FLOWER, world.getBlockState(at.up()).getBlock(), "fast " + fast);
            assertEquals(Blocks.AIR, world.getBlockState(at.up(2)).getBlock(), "fast " + fast);
        }
    }

    @Test
    void whenOnePlantFailsTheOthersAreStillWritten() {
        SmallWorld world = land();
        BlockWriter writer = BlockWriter.lightAtTheEnd(world);
        net.minecraft.block.Block broken = new net.minecraft.block.BlockBush() {
            @Override
            public void onBlockAdded(World in, BlockPos pos, IBlockState state) {
                throw new IllegalStateException("a broken plant");
            }
        };
        write(writer, new BlockPos(45, 96, 45), broken.getDefaultState());
        write(writer, new BlockPos(47, 96, 45), Blocks.RED_FLOWER.getDefaultState());
        assertThrows(IllegalStateException.class, writer::finish);
        assertEquals(Blocks.RED_FLOWER, world.getBlockState(new BlockPos(47, 96, 45)).getBlock());
        assertLight(world, "after the failure");
        writer.finish();
    }

    @Test
    void aPlantThatReplacesALeverLeavesNoItemOfWhatFallsBesideIt() {
        SmallWorld world = land();
        BlockPos at = new BlockPos(45, 96, 45);
        put(world, at, Blocks.LEVER.getDefaultState().withProperty(net.minecraft.block.BlockLever.POWERED, true));
        put(world, at.east(), Blocks.TORCH.getDefaultState());
        BlockWriter writer = BlockWriter.lightAtTheEnd(world);
        write(writer, at, Blocks.RED_FLOWER.getDefaultState());
        writer.finish();
        assertEquals(Blocks.AIR, world.getBlockState(at.east()).getBlock(), "the torch had no support");
        assertTrue(world.items.isEmpty(), "items: " + world.items);
    }

    @Test
    void lightFromAChunkThatIsNotLoadedStays() {
        SmallWorld world = new SmallWorld();
        BlockWriter writer = BlockWriter.lightAtTheEnd(world);
        for (int x = 16; x < 80; x++) {
            for (int z = 16; z < 80; z++) {
                writer.set(new BlockPos(x, 30, z), Blocks.STONE.getDefaultState());
            }
        }
        writer.set(new BlockPos(49, 20, 40), Blocks.GLOWSTONE.getDefaultState());
        writer.finish();
        Chunk middle = world.getChunk(2, 2);
        BlockPos beside = new BlockPos(47, 20, 40);
        assertEquals(13, middle.getLightFor(EnumSkyBlock.BLOCK, beside));
        world.missing.add("3 2");
        writer = BlockWriter.lightAtTheEnd(world);
        writer.set(new BlockPos(35, 20, 35), Blocks.STONE.getDefaultState());
        writer.finish();
        assertEquals(13, middle.getLightFor(EnumSkyBlock.BLOCK, beside), "the glowstone is in the chunk that is not loaded");
        assertEquals(9, middle.getLightFor(EnumSkyBlock.BLOCK, new BlockPos(43, 20, 40)), "and lights further in");
    }

    @Test
    void aColumnWithoutAnyBlockLeftIsOpenDownToTheVoid() {
        SmallWorld world = new SmallWorld();
        BlockWriter writer = BlockWriter.lightAtTheEnd(world);
        writer.set(new BlockPos(40, 60, 40), Blocks.STONE.getDefaultState());
        writer.set(new BlockPos(42, 60, 40), Blocks.STONE.getDefaultState());
        writer.finish();
        assertEquals(61, world.getChunk(2, 2).getHeightValue(8, 8));
        writer.set(new BlockPos(40, 60, 40), Blocks.AIR.getDefaultState());
        writer.finish();
        assertEquals(0, world.getChunk(2, 2).getHeightValue(8, 8));
        assertEquals(61, world.getChunk(2, 2).getHeightValue(10, 8));
        assertEquals(15, world.getChunk(2, 2).getLightFor(EnumSkyBlock.SKY, new BlockPos(40, 50, 40)));
    }

    @Test
    void whileTheChangesOfTheWorldAreCapturedEveryBlockIsCaptured() {
        SmallWorld world = new SmallWorld();
        world.captureBlockSnapshots = true;
        BlockWriter writer = BlockWriter.lightAtTheEnd(world);
        writer.set(new BlockPos(1, 5, 1), Blocks.STONE.getDefaultState());
        writer.finish();
        assertEquals(1, world.capturedBlockSnapshots.size(), "so whoever captures them can take them back");
    }
}
