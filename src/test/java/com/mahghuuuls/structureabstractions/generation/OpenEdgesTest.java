package com.mahghuuuls.structureabstractions.generation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import javax.annotation.Nullable;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.mahghuuuls.structureabstractions.api.StructureTypeSpec;
import com.mahghuuuls.structureabstractions.definition.Declarations;
import com.mahghuuuls.structureabstractions.definition.StructureType;
import com.mahghuuuls.structureabstractions.definition.Template;
import com.mahghuuuls.structureabstractions.definition.TemplateBlock;
import com.mahghuuuls.structureabstractions.definition.TemplateBlocks;
import com.mahghuuuls.structureabstractions.geometry.VolumeSet;
import com.mahghuuuls.structureabstractions.ledger.Part;
import com.mahghuuuls.structureabstractions.ledger.PartState;
import com.mahghuuuls.structureabstractions.ledger.Placement;
import com.mahghuuuls.structureabstractions.ledger.PlacementLedger;

import net.minecraft.block.BlockLever;
import net.minecraft.block.BlockTorch;
import net.minecraft.block.BlockWallSign;
import net.minecraft.block.state.IBlockState;
import net.minecraft.init.Blocks;
import net.minecraft.init.Bootstrap;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntityChest;
import net.minecraft.tileentity.TileEntitySign;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

/** Blocks beside a part that is not built yet, in the game's own world and block code. */
class OpenEdgesTest {

    private static final int SIDE = 48;

    @BeforeAll
    static void bootstrap() {
        Bootstrap.register();
    }

    private final PlannedPlacementTest planner = new PlannedPlacementTest();
    private final SmallWorld world = new SmallWorld();
    private final PlacementLedger ledger = planner.ledger();
    private final PartBuilder builder = new PartBuilder(null, null, planner.log, null, null, null, null, null);
    private Placement placement;
    private final List<TemplateBlock> walls = new ArrayList<>();
    private final List<TemplateBlock> attached = new ArrayList<>();

    @BeforeEach
    void plan() {
        StructureType type = PlannedPlacementTest.hall(StructureTypeSpec.builder().chance(1).spacing(0));
        placement = planner.planned(type, ledger);
    }

    /** A block of the template; along Z when {@code turned}, else along X. */
    private static TemplateBlock at(boolean turned, int along, int y, int row, IBlockState state, @Nullable NBTTagCompound data) {
        return new TemplateBlock(turned ? row : along, y, turned ? along : row, state, data, false);
    }

    /** Rows of torches, lit redstone torches and signs with a text, close together, whose walls are on either side of them at every column. */
    private Template furnished() {
        for (boolean turned : new boolean[] {false, true}) {
            int y = turned ? 4 : 1;
            int row = 2;
            for (EnumFacing facing : turned ? new EnumFacing[] {EnumFacing.SOUTH, EnumFacing.NORTH} : new EnumFacing[] {EnumFacing.EAST, EnumFacing.WEST}) {
                for (int parity = 0; parity < 2; parity++) {
                    // Each sign has a redstone torch two rows on, which is placed later and reaches it.
                    for (IBlockState thing : new IBlockState[] {Blocks.WALL_SIGN.getDefaultState().withProperty(BlockWallSign.FACING, facing),
                            Blocks.TORCH.getDefaultState().withProperty(BlockTorch.FACING, facing),
                            Blocks.REDSTONE_TORCH.getDefaultState().withProperty(BlockTorch.FACING, facing)}) {
                        for (int along = 0; along < SIDE; along++) {
                            int wall = along - facing.getAxisDirection().getOffset();
                            if (along % 2 == parity) {
                                walls.add(at(turned, along, y, row, Blocks.STONE.getDefaultState(), null));
                            } else if (wall >= 0 && wall < SIDE) {
                                attached.add(at(turned, along, y, row, thing, thing.getBlock() == Blocks.WALL_SIGN ? text(along, row) : null));
                            }
                        }
                        row++;
                    }
                }
            }
        }
        return template();
    }

    private Template template() {
        List<TemplateBlock> all = new ArrayList<>(walls);
        all.addAll(attached);
        return new Template(new ResourceLocation("test:hall"), SIDE, 6, SIDE, TemplateBlocks.of(all), new Declarations(0, VolumeSet.empty(),
                Collections.emptyList(), Collections.emptyList(), VolumeSet.empty(), VolumeSet.empty(), VolumeSet.empty()));
    }

    private static NBTTagCompound text(int along, int row) {
        NBTTagCompound data = new NBTTagCompound();
        data.setString("id", "minecraft:sign");
        data.setString("Text1", "{\"text\":\"" + along + " " + row + "\"}");
        return data;
    }

    BlockWriter writer(World world) {
        return BlockWriter.lightAtTheEnd(world);
    }

    /** The same rules hold for the game's own way to set blocks. */
    static class BlockByBlock extends OpenEdgesTest {
        @Override
        BlockWriter writer(World world) {
            return BlockWriter.blockByBlock(world);
        }
    }

    private void write(Template template, Part part) {
        BlockWriter writer = writer(world);
        try {
            builder.write(writer, placement, template, Foundation.NONE, part.area());
        } finally {
            writer.finish();
        }
        ledger.setPartState(placement, part, PartState.BUILT);
    }

    private BlockPos pos(TemplateBlock b) {
        return new BlockPos(placement.anchorX() + b.x(), placement.anchorY() + b.y(), placement.anchorZ() + b.z());
    }

    private List<String> missing(Template template) {
        List<String> missing = new ArrayList<>();
        for (TemplateBlock b : template.blocks()) {
            if (world.getBlockState(pos(b)).getBlock() != b.state().getBlock()) {
                missing.add(b.state().getBlock().getRegistryName() + " at " + b.x() + "," + b.y() + "," + b.z());
            } else if (b.tileData() != null) {
                String written = ((TileEntitySign) world.getTileEntity(pos(b))).signText[0].getUnformattedText();
                if (!b.tileData().getString("Text1").contains("\"" + written + "\"")) {
                    missing.add("the text of the sign at " + b.x() + "," + b.y() + "," + b.z() + ", it is \"" + written + "\"");
                }
            }
        }
        return missing;
    }

    @Test
    void everyBlockIsThereWithItsDataInAnyOrderOfTheParts() {
        Template template = furnished();
        List<Part> parts = new ArrayList<>(placement.parts());
        for (int round = 0; round < 6; round++) {
            for (Part part : parts) {
                write(template, part);
            }
            assertEquals(Collections.emptyList(), missing(template), "round " + round);
            assertTrue(world.items.isEmpty(), "no item lies on the ground: " + world.items);
            assertTrue(world.capturedBlockSnapshots.isEmpty() && !world.captureBlockSnapshots && !world.restoringBlockSnapshots, "the world is as before");
            world.chunks.clear();
            for (Part part : placement.parts()) {
                ledger.setPartState(placement, part, PartState.PENDING);
            }
            Collections.shuffle(parts, new java.util.Random(round));
        }
    }

    /** A wall in the part of the first one's east neighbour, with a torch at the edge of the first. */
    private Part[] torchAtAnEdge() {
        for (Part first : placement.parts()) {
            Part second = placement.part(first.chunkX() + 1, first.chunkZ());
            int x = first.area().maxX() - placement.anchorX();
            int z = first.area().minZ() + 4 - placement.anchorZ();
            if (second != null && x >= 4 && x + 1 < SIDE && z >= 0 && z + 4 < SIDE) {
                walls.add(at(false, x + 1, 1, z, Blocks.STONE.getDefaultState(), null));
                attached.add(at(false, x, 1, z, Blocks.TORCH.getDefaultState().withProperty(BlockTorch.FACING, EnumFacing.WEST), null));
                return new Part[] {first, second};
            }
        }
        throw new AssertionError("no edge inside the template");
    }

    /** A block must be told that it was placed, or redstone at an edge does not light the lamp beside it. */
    @Test
    void aLampOverARedstoneTorchIsLitOnBothSidesOfEveryEdge() {
        for (int x = 0; x < SIDE; x++) {
            for (int z = 0; z < SIDE; z += 3) {
                walls.add(at(false, x, 0, z, Blocks.STONE.getDefaultState(), null));
                walls.add(at(false, x, 2, z, Blocks.LIT_REDSTONE_LAMP.getDefaultState(), null));
                attached.add(at(false, x, 1, z, Blocks.REDSTONE_TORCH.getDefaultState().withProperty(BlockTorch.FACING, EnumFacing.UP), null));
            }
        }
        Template template = template();
        for (Part part : placement.parts()) {
            write(template, part);
        }
        assertEquals(Collections.emptyList(), missing(template));
    }

    /** Each lamp has its power from another side, straight or through a block, and comes before it; the parts come in several orders. */
    @Test
    void aLitLampStaysLitWhenItsPowerComesLaterAlsoFromAnotherPart() {
        for (int x = 3; x < SIDE - 3; x++) {
            for (int z = 3; z < SIDE - 3; z += 6) {
                int reach = 1 + x % 2;
                int[] step = new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}[(x / 2 + z / 6) % 4];
                int y = x % 5;
                if (y == 4) {
                    continue;
                }
                attached.add(at(false, x, 1 + y, z, Blocks.LIT_REDSTONE_LAMP.getDefaultState(), null));
                if (reach == 1) {
                    walls.add(at(false, x + step[0], 1 + y, z + step[1], Blocks.REDSTONE_BLOCK.getDefaultState(), null));
                }
            }
        }
        // The lamps first, their power after them.
        List<TemplateBlock> power = new ArrayList<>(walls);
        walls.clear();
        walls.addAll(attached);
        attached.clear();
        attached.addAll(power);
        Template template = template();
        List<TemplateBlock> powered = new ArrayList<>();
        List<TemplateBlock> unpowered = new ArrayList<>();
        for (TemplateBlock lamp : walls) {
            boolean near = false;
            for (TemplateBlock p : power) {
                near |= Math.abs(p.x() - lamp.x()) + Math.abs(p.y() - lamp.y()) + Math.abs(p.z() - lamp.z()) == 1;
            }
            (near ? powered : unpowered).add(lamp);
        }
        assertTrue(powered.size() > 80 && unpowered.size() > 20, powered.size() + " with power, " + unpowered.size() + " without");
        List<Part> parts = new ArrayList<>(placement.parts());
        for (int round = 0; round < 6; round++) {
            for (Part part : parts) {
                write(template, part);
            }
            for (TemplateBlock lamp : powered) {
                assertEquals(Blocks.LIT_REDSTONE_LAMP, world.getBlockState(pos(lamp)).getBlock(), "round " + round + " " + pos(lamp));
            }
            for (TemplateBlock lamp : unpowered) {
                assertEquals(Blocks.REDSTONE_LAMP, world.getBlockState(pos(lamp)).getBlock(), "no power, round " + round + " " + pos(lamp));
            }
            world.chunks.clear();
            for (Part part : placement.parts()) {
                ledger.setPartState(placement, part, PartState.PENDING);
            }
            Collections.shuffle(parts, new java.util.Random(round));
        }
    }

    /** Parts in both orders, each with every block that carries power before what powers it. */
    private void assertPoweredInBothOrders(Template template, java.util.function.Consumer<String> check) {
        List<Part> parts = new ArrayList<>(placement.parts());
        Collections.reverse(parts);
        for (List<Part> order : java.util.Arrays.asList(placement.parts(), parts)) {
            for (Part part : order) {
                write(template, part);
            }
            check.accept(order == parts ? "last part first" : "first part first");
            world.chunks.clear();
            for (Part part : placement.parts()) {
                ledger.setPartState(placement, part, PartState.PENDING);
            }
        }
    }

    /** Lines of a lamp, wire up to 12 blocks long and a source, all in this order in the file; they cross every edge. */
    @Test
    void aLampIsLitThroughWireThatComesBeforeItsSource() {
        IBlockState[] sources = {Blocks.REDSTONE_BLOCK.getDefaultState(), Blocks.REDSTONE_TORCH.getDefaultState().withProperty(BlockTorch.FACING, EnumFacing.UP),
                Blocks.LEVER.getDefaultState().withProperty(BlockLever.FACING, BlockLever.EnumOrientation.UP_X).withProperty(BlockLever.POWERED, true)};
        for (int x = 0; x < SIDE; x++) {
            for (int z = 0; z < SIDE; z++) {
                walls.add(at(false, x, 0, z, Blocks.STONE.getDefaultState(), null));
            }
        }
        List<TemplateBlock> lamps = new ArrayList<>();
        List<TemplateBlock> wires = new ArrayList<>();
        for (int z = 1; z < SIDE; z += 2) {
            int from = z % 7;
            for (int x = from; x + 13 < SIDE; x += 16) {
                int length = 4 + z % 9;
                lamps.add(at(false, x, 1, z, Blocks.LIT_REDSTONE_LAMP.getDefaultState(), null));
                for (int i = 1; i <= length; i++) {
                    wires.add(at(false, x + i, 1, z, Blocks.REDSTONE_WIRE.getDefaultState().withProperty(net.minecraft.block.BlockRedstoneWire.POWER, 15 - length + i), null));
                }
                attached.add(at(false, x + length + 1, 1, z, sources[z / 2 % 3], null));
            }
        }
        assertTrue(lamps.size() > 40, lamps.size() + " lamps");
        walls.addAll(lamps);
        walls.addAll(wires);
        assertPoweredInBothOrders(template(), when -> {
            for (TemplateBlock lamp : lamps) {
                assertEquals(Blocks.LIT_REDSTONE_LAMP, world.getBlockState(pos(lamp)).getBlock(), when + " " + pos(lamp));
            }
            for (TemplateBlock wire : wires) {
                assertEquals(wire.state(), world.getBlockState(pos(wire)), when + " " + pos(wire));
            }
        });
    }

    @Test
    void aPoweredRailStaysPoweredWhenItsLeverComesLater() {
        List<TemplateBlock> rails = new ArrayList<>();
        for (int x = 0; x < SIDE; x++) {
            for (int z = 0; z < SIDE; z++) {
                walls.add(at(false, x, 0, z, Blocks.STONE.getDefaultState(), null));
            }
        }
        for (int z = 1; z < SIDE; z += 3) {
            for (int x = 2; x < SIDE - 8; x += 12) {
                for (int i = 0; i < 6; i++) {
                    rails.add(at(false, x + i, 1, z, Blocks.GOLDEN_RAIL.getDefaultState().withProperty(net.minecraft.block.BlockRailPowered.SHAPE,
                            net.minecraft.block.BlockRailBase.EnumRailDirection.EAST_WEST).withProperty(net.minecraft.block.BlockRailPowered.POWERED, true), null));
                }
                attached.add(at(false, x + 5, 1, z + 1, Blocks.REDSTONE_BLOCK.getDefaultState(), null));
            }
        }
        walls.addAll(rails);
        assertPoweredInBothOrders(template(), when -> {
            for (TemplateBlock rail : rails) {
                assertEquals(rail.state(), world.getBlockState(pos(rail)), when + " " + pos(rail));
            }
        });
    }

    /** Wheat needs light and mushrooms need little of it; a redstone torch beside them makes them look. */
    @Test
    void plantsThatReadTheLightStay() {
        org.junit.jupiter.api.Assumptions.assumeFalse(this instanceof BlockByBlock, "the game's own way takes some of them away");
        List<TemplateBlock> plants = new ArrayList<>();
        for (int x = 0; x < SIDE; x++) {
            for (int z = 0; z < SIDE; z++) {
                boolean light = x % 6 == 0 && z % 6 == 0;
                boolean dark = z >= SIDE / 2;
                walls.add(at(false, x, 0, z, (light && !dark ? Blocks.GLOWSTONE : dark || x % 6 == 3 && z % 6 == 3 ? Blocks.STONE : Blocks.FARMLAND).getDefaultState(), null));
                walls.add(at(false, x, 3, z, Blocks.STONE.getDefaultState(), null));
                if (light || x % 6 == 3 && z % 6 == 3) {
                    attached.add(at(false, x, 1, z, light ? Blocks.STONE.getDefaultState()
                            : Blocks.REDSTONE_TORCH.getDefaultState().withProperty(BlockTorch.FACING, EnumFacing.UP), null));
                } else if ((x + z) % 2 == 0) {
                    plants.add(at(false, x, 1, z, (dark ? Blocks.BROWN_MUSHROOM : Blocks.WHEAT).getDefaultState(), null));
                }
            }
        }
        walls.addAll(plants);
        Template template = template();
        List<Part> parts = new ArrayList<>(placement.parts());
        for (Part part : parts) {
            write(template, part);
        }
        assertEquals(Collections.emptyList(), missing(template));
        assertTrue(world.items.isEmpty(), "no item lies on the ground: " + world.items);
    }

    /** Wire that is told again of its power tells the torch beside it too, which takes itself away without its wall. */
    @Test
    void aTorchWhoseWallIsMissingStaysBesideWireThatGetsItsPowerLater() {
        Part[] parts = torchAtAnEdge();
        TemplateBlock torch = attached.get(0);
        for (int i = 1; i <= 2; i++) {
            walls.add(at(false, torch.x(), 0, torch.z() + i, Blocks.STONE.getDefaultState(), null));
        }
        attached.add(at(false, torch.x(), 1, torch.z() + 1, Blocks.REDSTONE_WIRE.getDefaultState().withProperty(net.minecraft.block.BlockRedstoneWire.POWER, 15), null));
        attached.add(at(false, torch.x(), 1, torch.z() + 2, Blocks.REDSTONE_BLOCK.getDefaultState(), null));
        write(template(), parts[0]);
        assertEquals(Blocks.TORCH, world.getBlockState(pos(torch)).getBlock());
        assertEquals(15, (int) world.getBlockState(pos(attached.get(1))).getValue(net.minecraft.block.BlockRedstoneWire.POWER));
        assertTrue(world.items.isEmpty(), "no item lies on the ground: " + world.items);
    }

    /** Redstone at the edge tells the sea beside it, which would flow into the open side of a dry room before the next part closes it. */
    @Test
    void theSeaInAPartThatIsNotBuiltYetStaysStill() {
        Part[] parts = torchAtAnEdge();
        TemplateBlock place = attached.remove(0);
        walls.add(at(false, place.x(), 0, place.z(), Blocks.STONE.getDefaultState(), null));
        attached.add(at(false, place.x(), 1, place.z(), Blocks.REDSTONE_TORCH.getDefaultState().withProperty(BlockTorch.FACING, EnumFacing.UP), null));
        BlockPos torch = pos(place);
        for (int i = 1; i <= 2; i++) {
            world.setBlockState(torch.east(i), Blocks.WATER.getDefaultState(), 2);
        }
        BlockPos lava = torch.east(1).up();
        world.setBlockState(lava, Blocks.LAVA.getDefaultState().withProperty(net.minecraft.block.BlockLiquid.LEVEL, 3), 2);
        write(template(), parts[0]);
        for (int i = 1; i <= 2; i++) {
            assertSame(Blocks.WATER.getDefaultState(), world.getBlockState(torch.east(i)), "still water, " + i + " beside the torch");
        }
        assertEquals(Blocks.LAVA.getDefaultState().withProperty(net.minecraft.block.BlockLiquid.LEVEL, 3), world.getBlockState(lava));
        world.notifyNeighborsOfStateChange(torch, Blocks.REDSTONE_TORCH, false);
        assertSame(Blocks.FLOWING_WATER, world.getBlockState(torch.east()).getBlock(), "the game's water does begin to flow when it is told");
    }

    /** The source of a wire comes with a later part: the wire then changes along its whole length, beside a part that is still not built. */
    @Test
    void theSeaStaysStillAlongAWireThatGetsItsPowerLater() {
        seaBesideAWire(true);
    }

    /** As a tool can write a template: the game gives the wire its power when it is placed. */
    @Test
    void theSeaStaysStillAlongAWireThatTheTemplateHasWithoutPower() {
        seaBesideAWire(false);
    }

    private void seaBesideAWire(boolean saved) {
        Part wired = null;
        Part source = null;
        for (Part part : placement.parts()) {
            Part north = placement.part(part.chunkX(), part.chunkZ() - 1);
            int x = part.area().maxX() - placement.anchorX();
            if (north != null && placement.part(part.chunkX() + 1, part.chunkZ()) != null && x + 1 < SIDE && part.area().minZ() > placement.anchorZ()
                    && part.area().minZ() + 10 - placement.anchorZ() < SIDE) {
                wired = part;
                source = north;
            }
        }
        int x = wired.area().maxX() - placement.anchorX();
        int z = wired.area().minZ() - placement.anchorZ();
        for (int i = -2; i <= 9; i++) {
            walls.add(at(false, x, 0, z + i, Blocks.STONE.getDefaultState(), null));
            attached.add(at(false, x, 1, z + i, i < -1 ? Blocks.REDSTONE_BLOCK.getDefaultState()
                    : Blocks.REDSTONE_WIRE.getDefaultState().withProperty(net.minecraft.block.BlockRedstoneWire.POWER, saved ? 14 - i : 0), null));
        }
        BlockPos sea = pos(attached.get(10)).east();
        BlockPos river = sea.up();
        BlockPos behind = pos(attached.get(8)).west();
        world.setBlockState(sea, Blocks.WATER.getDefaultState(), 2);
        world.setBlockState(river, Blocks.FLOWING_WATER.getDefaultState(), 2);
        for (Part part : new Part[] {wired, source}) {
            write(template(), part);
            if (part == wired) {
                world.setBlockState(behind, Blocks.WATER.getDefaultState(), 2);
            }
            assertSame(Blocks.WATER.getDefaultState(), world.getBlockState(sea), "still beside the wire");
            assertSame(Blocks.FLOWING_WATER, world.getBlockState(river).getBlock(), "what flowed before goes on");
        }
        assertSame(Blocks.FLOWING_WATER, world.getBlockState(behind).getBlock(), "water in a part that is built flows as the game wants");
        assertEquals(6, (int) world.getBlockState(pos(attached.get(10))).getValue(net.minecraft.block.BlockRedstoneWire.POWER));
    }

    /** A lever on a block powers it, and so the lamp on the other side of that block. */
    @Test
    void aLampIsLitThroughABlockThatStandsInAnotherPart() {
        int lamps = 0;
        for (int x = 0; x < SIDE - 2; x += 1) {
            walls.add(at(false, x, 2, x, Blocks.LIT_REDSTONE_LAMP.getDefaultState(), null));
            walls.add(at(false, x + 1, 2, x, Blocks.STONE.getDefaultState(), null));
            attached.add(at(false, x + 2, 2, x, Blocks.LEVER.getDefaultState().withProperty(BlockLever.FACING, BlockLever.EnumOrientation.EAST)
                    .withProperty(BlockLever.POWERED, true), null));
            lamps++;
        }
        assertTrue(lamps > 40);
        Template template = template();
        List<Part> parts = new ArrayList<>(placement.parts());
        Collections.reverse(parts);
        for (List<Part> order : java.util.Arrays.asList(placement.parts(), parts)) {
            for (Part part : new ArrayList<>(order)) {
                write(template, part);
            }
            assertEquals(Collections.emptyList(), missing(template));
            world.chunks.clear();
            for (Part part : placement.parts()) {
                ledger.setPartState(placement, part, PartState.PENDING);
            }
        }
    }

    @Test
    void theWorldIsFinishedOnceTheLastPartIsWritten() {
        walls.add(at(false, 20, 5, 20, Blocks.STONE.getDefaultState(), null));
        BlockWriter writer = writer(world);
        for (Part part : placement.parts()) {
            builder.write(writer, placement, template(), Foundation.NONE, part.area());
            ledger.setPartState(placement, part, PartState.BUILT);
        }
        // Before the one who asked for the writer finishes it: the handlers of the markers run in between.
        assertEquals(placement.anchorY() + 6, world.getHeight(pos(walls.get(0))).getY(), "the height of the column");
    }

    @Test
    void theLastBlockOfAPlaceNamedTwiceIsPutBack() {
        Part[] parts = torchAtAnEdge();
        TemplateBlock place = attached.remove(0);
        IBlockState sign = Blocks.WALL_SIGN.getDefaultState().withProperty(BlockWallSign.FACING, EnumFacing.WEST);
        attached.add(new TemplateBlock(place.x(), place.y(), place.z(), sign, text(1, 1), false));
        attached.add(new TemplateBlock(place.x(), place.y(), place.z(), sign, text(2, 2), false));
        // Redstone tells the neighbours of its neighbours: this one takes the sign away when it is placed.
        walls.add(at(false, place.x(), 0, place.z() + 2, Blocks.STONE.getDefaultState(), null));
        attached.add(at(false, place.x(), 1, place.z() + 2, Blocks.REDSTONE_TORCH.getDefaultState().withProperty(BlockTorch.FACING, EnumFacing.UP), null));
        write(template(), parts[0]);
        assertEquals("2 2", ((TileEntitySign) world.getTileEntity(pos(place))).signText[0].getUnformattedText());
    }

    /** A plant is written after everything else, so its place is still empty when the blocks at an edge are looked at. */
    @Test
    void aPlantThatIsTheLastBlockOfAPlaceIsTheOneThatStands() {
        for (int x = 0; x < SIDE; x++) {
            for (int z = 0; z < SIDE; z++) {
                walls.add(at(false, x, 0, z, Blocks.GRASS.getDefaultState(), null));
                walls.add(at(false, x, 1, z, (x + z) % 2 == 0 ? Blocks.STONE.getDefaultState() : Blocks.RED_FLOWER.getDefaultState(), null));
                attached.add(at(false, x, 1, z, Blocks.YELLOW_FLOWER.getDefaultState(), null));
            }
        }
        Template template = template();
        for (Part part : placement.parts()) {
            write(template, part);
        }
        for (TemplateBlock flower : attached) {
            assertSame(Blocks.YELLOW_FLOWER, world.getBlockState(pos(flower)).getBlock(), "at " + pos(flower));
        }
    }

    @Test
    void aBlockThatAPlayerTookStaysAway() {
        Part[] parts = torchAtAnEdge();
        Template template = template();
        write(template, parts[0]);
        BlockPos torch = pos(attached.get(0));
        assertEquals(Blocks.TORCH, world.getBlockState(torch).getBlock());
        world.setBlockToAir(torch);
        write(template, parts[1]);
        assertEquals(Blocks.AIR, world.getBlockState(torch).getBlock());
    }

    @Test
    void aFailureHalfWayTakesNothingFromThePartsBuiltBefore() {
        Part[] parts = torchAtAnEdge();
        TemplateBlock torch = attached.get(0);
        // The second part has a redstone torch on a stand next to the wall, which takes the torch away, and then fails; its wall comes last.
        TemplateBlock wall = walls.remove(0);
        walls.add(at(false, wall.x(), 0, wall.z() + 1, Blocks.STONE.getDefaultState(), null));
        attached.add(at(false, wall.x(), 1, wall.z() + 1, Blocks.REDSTONE_TORCH.getDefaultState().withProperty(BlockTorch.FACING, EnumFacing.UP), null));
        attached.add(wall);
        Template template = template();
        write(template, parts[0]);
        world.failing = pos(wall);
        assertThrows(IllegalStateException.class, () -> write(template, parts[1]));
        assertEquals(Blocks.TORCH, world.getBlockState(pos(torch)).getBlock(), "still there after the failure");
        world.failing = null;
        write(template, parts[1]);
        assertEquals(Collections.emptyList(), missing(template));
        assertTrue(world.items.isEmpty(), "no item lies on the ground: " + world.items);
    }

    @Test
    void aReplacedContainerDropsWhatItHolds() {
        walls.add(at(false, 20, 1, 20, Blocks.STONE.getDefaultState(), null));
        Template template = template();
        BlockPos chest = pos(walls.get(0));
        world.setBlockState(chest, Blocks.CHEST.getDefaultState(), 2);
        ((TileEntityChest) world.getTileEntity(chest)).setInventorySlotContents(0, new ItemStack(Items.DIAMOND));
        for (Part part : placement.parts()) {
            write(template, part);
        }
        assertEquals(Collections.emptyList(), missing(template));
        assertEquals(1, world.items.size(), "the diamond of the old chest");
    }
}
