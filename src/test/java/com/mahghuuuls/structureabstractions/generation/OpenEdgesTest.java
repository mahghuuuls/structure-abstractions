package com.mahghuuuls.structureabstractions.generation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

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

import net.minecraft.block.BlockTorch;
import net.minecraft.block.BlockWallSign;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.Entity;
import net.minecraft.entity.item.EntityItem;
import net.minecraft.init.Blocks;
import net.minecraft.init.Bootstrap;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.profiler.Profiler;
import net.minecraft.tileentity.TileEntityChest;
import net.minecraft.tileentity.TileEntitySign;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.EnumSkyBlock;
import net.minecraft.world.GameType;
import net.minecraft.world.World;
import net.minecraft.world.WorldProviderSurface;
import net.minecraft.world.WorldSettings;
import net.minecraft.world.WorldType;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.IChunkProvider;
import net.minecraft.world.storage.WorldInfo;

/** Blocks beside a part that is not built yet, in the game's own world and block code. */
class OpenEdgesTest {

    private static final int SIDE = 48;

    @BeforeAll
    static void bootstrap() {
        Bootstrap.register();
    }

    /** Empty chunks, the game's own block code, no light. */
    private static final class SmallWorld extends World {
        private final Map<Long, Chunk> chunks = new HashMap<>();
        private final List<ItemStack> items = new ArrayList<>();
        /** Setting a block here fails, as a block of a broken mod could. */
        @Nullable
        private BlockPos failing;

        SmallWorld() {
            super(null, new WorldInfo(new WorldSettings(0, GameType.SURVIVAL, false, false, WorldType.FLAT), "test"), new WorldProviderSurface(),
                    new Profiler(), false);
            provider.setWorld(this);
            chunkProvider = createChunkProvider();
        }

        @Override
        protected IChunkProvider createChunkProvider() {
            return new IChunkProvider() {
                @Override
                public Chunk getLoadedChunk(int x, int z) {
                    return provideChunk(x, z);
                }

                @Override
                public Chunk provideChunk(int x, int z) {
                    return chunks.computeIfAbsent((long) x << 32 | z & 0xFFFFFFFFL, k -> {
                        Chunk chunk = new Chunk(SmallWorld.this, x, z);
                        // Else a block that goes leaves its saved data behind.
                        chunk.markLoaded(true);
                        return chunk;
                    });
                }

                @Override
                public boolean tick() {
                    return false;
                }

                @Override
                public String makeString() {
                    return "";
                }

                @Override
                public boolean isChunkGeneratedAt(int x, int z) {
                    return true;
                }
            };
        }

        @Override
        protected boolean isChunkLoaded(int x, int z, boolean allowEmpty) {
            return true;
        }

        @Override
        public boolean checkLightFor(EnumSkyBlock type, BlockPos pos) {
            return false;
        }

        @Override
        public boolean setBlockState(BlockPos pos, IBlockState state, int flags) {
            if (pos.equals(failing)) {
                throw new IllegalStateException("fails on purpose");
            }
            return super.setBlockState(pos, state, flags);
        }

        /** Takes and refuses what the game's own method does. */
        @Override
        public boolean spawnEntity(Entity entity) {
            if (entity instanceof EntityItem && !restoringBlockSnapshots) {
                items.add(((EntityItem) entity).getItem());
                return true;
            }
            return false;
        }
    }

    private final PlannedPlacementTest planner = new PlannedPlacementTest();
    private final SmallWorld world = new SmallWorld();
    private final PlacementLedger ledger = planner.ledger();
    private final PartBuilder builder = new PartBuilder(null, null, planner.log, null, null, null, null);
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

    private void write(Template template, Part part) {
        builder.write(world, placement, template, Foundation.NONE, part.area());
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
