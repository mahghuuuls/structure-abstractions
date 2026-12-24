package com.mahghuuuls.structureabstractions.generation;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import com.mahghuuuls.structureabstractions.geometry.Box;
import com.mahghuuuls.structureabstractions.ledger.LoadedChunks;
import com.mahghuuuls.structureabstractions.ledger.Part;
import com.mahghuuuls.structureabstractions.ledger.PartState;
import com.mahghuuuls.structureabstractions.ledger.Placement;

import net.minecraft.block.Block;
import net.minecraft.block.BlockLiquid;
import net.minecraft.block.state.IBlockState;
import net.minecraft.init.Blocks;
import net.minecraft.util.math.BlockPos;

/**
 * Keeps the liquid still that lies beside built parts, in parts that are not built yet. Redstone tells the
 * blocks around its neighbours, and a still sea that is told begins to flow a moment later, through the open
 * side of a dry room. A liquid set still again in the same moment does not flow. Liquid that flowed before the
 * part was written goes on. Redstone that acts later, such as a repeater, is not covered.
 */
final class StillLiquids {

    /** How far away a block that changes can tell others of it: redstone tells the neighbours of its neighbours. */
    private static final int TOLD = 2;

    private interface Cell {
        void at(BlockPos.MutableBlockPos pos, IBlockState flowing);
    }

    private final BlockWriter writer;
    private final Placement p;
    /** The area that is written and, when it can change wires there, those of the parts built before. */
    private final List<Box> areas = new ArrayList<>();
    private final Set<BlockPos> flowed = new HashSet<>();

    private StillLiquids(BlockWriter writer, Placement p) {
        this.writer = writer;
        this.p = p;
    }

    /**
     * Notes, before the part of that area is written, what flows already.
     *
     * @param wires whether a wire of the area can change others far away, in any part built before
     */
    static StillLiquids before(BlockWriter writer, Placement p, Box area, boolean wires) {
        StillLiquids liquids = new StillLiquids(writer, p);
        if (p.parts().size() > 1) {
            liquids.areas.add(area);
            for (Part part : p.parts()) {
                if (wires && part.state() == PartState.BUILT) {
                    liquids.areas.add(part.area());
                }
            }
            liquids.forEach((pos, state) -> liquids.flowed.add(pos.toImmutable()));
        }
        return liquids;
    }

    /** Stops what began to flow since. */
    void settle() {
        forEach((pos, state) -> {
            if (!flowed.contains(pos)) {
                Block still = state.getBlock() == Blocks.FLOWING_LAVA ? Blocks.LAVA : Blocks.WATER;
                writer.set(pos, still.getDefaultState().withProperty(BlockLiquid.LEVEL, state.getValue(BlockLiquid.LEVEL)), false);
            }
        });
    }

    /** Every flowing liquid beside the areas in a part that is neither built nor written now. */
    private void forEach(Cell cell) {
        if (areas.isEmpty()) {
            return;
        }
        Box space = p.structureSpace().bounds();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (Box area : areas) {
            for (int x = area.minX() - TOLD; x <= area.maxX() + TOLD; x++) {
                for (int z = area.minZ() - TOLD; z <= area.maxZ() + TOLD; z++) {
                    if (!waits(x, z)) {
                        continue;
                    }
                    for (int y = Math.max(0, space.minY() - TOLD); y <= Math.min(255, space.maxY() + TOLD); y++) {
                        IBlockState now = writer.world.getBlockState(pos.setPos(x, y, z));
                        if (now.getBlock() == Blocks.FLOWING_WATER || now.getBlock() == Blocks.FLOWING_LAVA) {
                            cell.at(pos, now);
                        }
                    }
                }
            }
        }
    }

    /** Whether a column lies in a loaded chunk, in a part that is not built and is not the one that is written. */
    private boolean waits(int x, int z) {
        Part part = p.part(Box.populationAreaChunk(x), Box.populationAreaChunk(z));
        return part != null && part.state() != PartState.BUILT && !part.area().equals(areas.get(0)) && LoadedChunks.get(writer.world, x >> 4, z >> 4) != null;
    }
}
