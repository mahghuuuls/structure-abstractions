package com.mahghuuuls.structureabstractions.generation;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import com.mahghuuuls.structureabstractions.definition.Template;
import com.mahghuuuls.structureabstractions.definition.TemplateBlock;
import com.mahghuuuls.structureabstractions.geometry.Box;
import com.mahghuuuls.structureabstractions.geometry.TemplateTransform;
import com.mahghuuuls.structureabstractions.ledger.Part;
import com.mahghuuuls.structureabstractions.ledger.PartState;
import com.mahghuuuls.structureabstractions.ledger.Placement;

import net.minecraft.block.state.IBlockState;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

/**
 * The template blocks beside a part that is not built yet. What holds such a block can come with
 * that part, as the wall of a torch: until then the torch takes itself away when it is told that it
 * was placed, or when a block near it changes, and each one that goes can take the next one with it.
 * So after each part is written, those that are gone are put back, without being told.
 * Outside its own part this only undoes what the write of the part itself did.
 */
final class OpenEdges {

    /** How far around a part its write can take blocks away: as far as the chunks are loaded that the part is built in. */
    static final int REACH = 8;
    private static final int[][] BESIDE = {{-1, 0}, {1, 0}, {0, -1}, {0, 1}};

    private final BlockWriter writer;
    private final World world;
    private final TemplateTransform transform;
    /** Blocks of the part that is about to be written. */
    private final List<TemplateBlock> own = new ArrayList<>();
    /** Blocks of parts built before that are there now. */
    private final List<TemplateBlock> earlier = new ArrayList<>();

    private OpenEdges(BlockWriter writer, TemplateTransform transform) {
        this.writer = writer;
        this.world = writer.world;
        this.transform = transform;
    }

    /**
     * Notes, before the part of that area is written, which blocks must be there after it. A block that
     * is gone from a built part already, because a player took it, is not one of them.
     */
    static OpenEdges before(BlockWriter writer, Placement p, Template template, Box area) {
        OpenEdges edges = new OpenEdges(writer, template.transform(p.libraryRotation(), p.anchorX(), p.anchorY(), p.anchorZ()));
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (TemplateBlock block : of(p, template, area)) {
            edges.at(pos, block);
            if (pos.getX() >= area.minX() && pos.getX() <= area.maxX() && pos.getZ() >= area.minZ() && pos.getZ() <= area.maxZ()) {
                edges.own.add(block);
            } else if (writer.world.getBlockState(pos).getBlock() == block.state().getBlock()) {
                edges.earlier.add(block);
            }
        }
        return edges;
    }

    /**
     * The blocks of the area's part that have a column of an unbuilt part beside them, and those of
     * built parts within reach of it that have such a column or one of the area's own part beside them.
     */
    static List<TemplateBlock> of(Placement p, Template template, Box area) {
        List<TemplateBlock> found = new ArrayList<>();
        if (p.parts().size() == 1) {
            return found;
        }
        // Whether the area's own part and those around it are not built yet, by their place around it.
        boolean[][] unbuilt = new boolean[3][3];
        int chunkX = Box.populationAreaChunk(area.minX());
        int chunkZ = Box.populationAreaChunk(area.minZ());
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                Part part = p.part(chunkX + dx, chunkZ + dz);
                unbuilt[dx + 1][dz + 1] = part != null && part.state() != PartState.BUILT;
            }
        }
        TemplateTransform transform = template.transform(p.libraryRotation(), p.anchorX(), p.anchorY(), p.anchorZ());
        Box near = Box.between(area.minX() - REACH, area.minY(), area.minZ() - REACH, area.maxX() + REACH, area.maxY(), area.maxZ() + REACH);
        for (TemplateBlock block : template.blocks().in(transform.toTemplate(near))) {
            int x = transform.worldX(block.x(), block.z());
            int z = transform.worldZ(block.x(), block.z());
            int sideX = side(x, area.minX(), area.maxX());
            int sideZ = side(z, area.minZ(), area.maxZ());
            boolean own = sideX == 1 && sideZ == 1;
            if (block.air() || !own && unbuilt[sideX][sideZ]) {
                continue;
            }
            for (int[] step : BESIDE) {
                int toX = side(x + step[0], area.minX(), area.maxX());
                int toZ = side(z + step[1], area.minZ(), area.maxZ());
                if (unbuilt[toX][toZ] && !(own && toX == 1 && toZ == 1)) {
                    found.add(block);
                    break;
                }
            }
        }
        return found;
    }

    /** 0, 1 or 2 for a coordinate before, in or after the area. */
    private static int side(int at, int min, int max) {
        return at < min ? 0 : at > max ? 2 : 1;
    }

    /**
     * Puts back the noted blocks that are gone now, with their saved data.
     *
     * @param written whether the part was written whole; after a failure its own blocks wait for the retry
     */
    void putBack(boolean written) {
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        putBack(earlier, pos);
        if (written) {
            putBack(own, pos);
        }
    }

    private void putBack(List<TemplateBlock> blocks, BlockPos.MutableBlockPos pos) {
        // From the last to the first: where a template names a place twice, only its last block counts.
        // A plant is written later, so the place can still be empty after its turn.
        Set<BlockPos> done = new HashSet<>();
        for (int i = blocks.size() - 1; i >= 0; i--) {
            TemplateBlock block = blocks.get(i);
            at(pos, block);
            if (!done.add(pos.toImmutable())) {
                continue;
            }
            IBlockState now = world.getBlockState(pos);
            if (now.getBlock().isAir(now, world, pos)) {
                writer.write(pos, block, transform, false);
            }
        }
    }

    private void at(BlockPos.MutableBlockPos pos, TemplateBlock block) {
        pos.setPos(transform.worldX(block.x(), block.z()), transform.worldY(block.y()), transform.worldZ(block.x(), block.z()));
    }
}
