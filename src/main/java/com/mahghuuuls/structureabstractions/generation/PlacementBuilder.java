package com.mahghuuuls.structureabstractions.generation;

import com.mahghuuuls.structureabstractions.definition.Rotations;
import com.mahghuuuls.structureabstractions.definition.Template;
import com.mahghuuuls.structureabstractions.definition.TemplateBlock;
import com.mahghuuuls.structureabstractions.diagnostics.GenerationStats;
import com.mahghuuuls.structureabstractions.geometry.Box;
import com.mahghuuuls.structureabstractions.geometry.TemplateTransform;
import com.mahghuuuls.structureabstractions.geometry.VolumeSet;
import com.mahghuuuls.structureabstractions.ledger.Placement;
import com.mahghuuuls.structureabstractions.ledger.PlacementLedger;
import com.mahghuuuls.structureabstractions.ledger.PlacementState;

import net.minecraft.block.BlockFalling;
import net.minecraft.block.state.IBlockState;
import net.minecraft.init.Blocks;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.Rotation;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

/**
 * Builds a reserved placement in one step: clears its declared clear spaces, fills its foundation,
 * then writes its non-air blocks, rotated, with their tile entity data. Captured air is never
 * written, so the world's own blocks stay wherever the template has air outside a clear space.
 * Nothing is written inside a preserve space: a {@link Template} cannot hold blocks or clear spaces
 * there, and the planner leaves preserve spaces out of the foundation.
 * Every write lies inside the columns of
 * the template's extent, which the planner placed inside the population area or, for a test
 * placement, inside chunks it found loaded and decorated.
 */
public final class PlacementBuilder {

    /**
     * Block update flags: send to clients (2) and skip observer updates (16), without neighbour
     * notifications. Blocks that notify their own neighbours when added, such as chests, still
     * do; those neighbours lie within chunks the planner found loaded.
     */
    private static final int FLAGS = 2 | 16;

    private final GenerationStats stats;

    public PlacementBuilder(GenerationStats stats) {
        this.stats = stats;
    }

    /**
     * Builds the placement and records it as completed in its ledger. Statistics count world
     * generation only, so a test placement's construction is not counted.
     *
     * @param foundation the foundation the planner worked out for this placement; its boxes are
     *                   part of the placement's terrain-change space
     */
    void build(World world, PlacementLedger ledger, Placement placement, Template template, Foundation foundation) {
        // Blocks and clear spaces both follow the placement's own anchor and rotation.
        TemplateTransform transform = template.transform(placement.libraryRotation(), placement.anchorX(), placement.anchorY(), placement.anchorZ());
        long start = System.nanoTime();
        ledger.setState(placement, PlacementState.UNDER_CONSTRUCTION, "");
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        VolumeSet clearSpaces = template.view(placement.libraryRotation()).clear().offset(placement.anchorX(), placement.anchorY(),
                placement.anchorZ());
        for (Box world0 : clearSpaces.boxes()) {
            for (int x = world0.minX(); x <= world0.maxX(); x++) {
                for (int y = world0.minY(); y <= world0.maxY(); y++) {
                    for (int z = world0.minZ(); z <= world0.maxZ(); z++) {
                        pos.setPos(x, y, z);
                        if (!world.isAirBlock(pos)) {
                            world.setBlockState(pos, Blocks.AIR.getDefaultState(), FLAGS);
                        }
                    }
                }
            }
        }
        Rotation rotation = Rotations.toMinecraft(transform.rotation());
        for (Foundation.Fill fill : foundation.fills()) {
            IBlockState state = foundationBlock(fill.bottom, rotation);
            for (int y = fill.box.minY(); y <= fill.box.maxY(); y++) {
                pos.setPos(fill.box.minX(), y, fill.box.minZ());
                world.setBlockState(pos, state, FLAGS);
            }
        }
        for (TemplateBlock block : template.blocks()) {
            if (block.air()) {
                continue;
            }
            pos.setPos(transform.worldX(block.x(), block.z()), transform.worldY(block.y()), transform.worldZ(block.x(), block.z()));
            world.setBlockState(pos, block.state().withRotation(rotation), FLAGS);
            NBTTagCompound data = block.tileData();
            if (data != null) {
                TileEntity tile = world.getTileEntity(pos);
                if (tile != null) {
                    data.setInteger("x", pos.getX());
                    data.setInteger("y", pos.getY());
                    data.setInteger("z", pos.getZ());
                    tile.readFromNBT(data);
                    tile.rotate(rotation);
                    tile.markDirty();
                }
            }
        }
        ledger.setState(placement, PlacementState.COMPLETED, "");
        if (!placement.test()) {
            stats.completed(placement.dimension(), placement.id());
            stats.buildTime(System.nanoTime() - start);
        }
    }

    /**
     * The block a foundation column is filled with: the column's lowest template block, turned,
     * when it is a full opaque cube without block data and does not fall, so the foundation
     * continues the wall or floor the author built above it; otherwise cobblestone, so stairs,
     * slabs, chests, sand and the like are never repeated downward. The author chooses the
     * lowest blocks, so whatever full block they put there is repeated.
     */
    @SuppressWarnings("deprecation")
    static IBlockState foundationBlock(TemplateBlock bottom, Rotation rotation) {
        IBlockState state = bottom.state();
        if (bottom.tileData() == null && state.isFullCube() && state.isOpaqueCube() && !state.getBlock().hasTileEntity(state)
                && !(state.getBlock() instanceof BlockFalling)) {
            return state.withRotation(rotation);
        }
        return Blocks.COBBLESTONE.getDefaultState();
    }
}
