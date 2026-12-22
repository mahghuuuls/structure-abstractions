package com.mahghuuuls.structureabstractions.generation;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Predicate;

import javax.annotation.Nullable;

import com.mahghuuuls.structureabstractions.definition.Rotations;
import com.mahghuuuls.structureabstractions.definition.Template;
import com.mahghuuuls.structureabstractions.definition.TemplateBlock;
import com.mahghuuuls.structureabstractions.geometry.Box;
import com.mahghuuuls.structureabstractions.geometry.TemplateTransform;
import com.mahghuuuls.structureabstractions.geometry.VolumeSet;
import com.mahghuuuls.structureabstractions.ledger.Placement;

import net.minecraft.block.Block;
import net.minecraft.block.state.IBlockState;
import net.minecraft.util.Rotation;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

/**
 * The blocks a finished build placed, by world position: the template's non-air blocks, turned,
 * and the foundation's fill, as the builder writes them. Clear-space air is not a placed block.
 * Rebuilt from the placement's record, so it can be asked after a restart. Also the one rule for
 * whether what a build did is still in the world ({@link #changed}).
 */
public final class BuiltBlocks {

    private BuiltBlocks() {
    }

    /**
     * Whether the template is the one the placement was planned with: the identities match, or the
     * record has none (0).
     */
    public static boolean sameTemplate(Template template, Placement placement) {
        return placement.templateIdentity() == 0L || placement.templateIdentity() == template.identity();
    }

    /** The placed blocks of a placement built from this template (the one its record names). */
    public static Map<BlockPos, IBlockState> of(Template template, Placement placement) {
        return of(template, placement, template.blocks().size());
    }

    /** The blocks a build has placed when it wrote the first {@code written} blocks of its template; the foundation is written before them. */
    private static Map<BlockPos, IBlockState> of(Template template, Placement placement, int written) {
        Map<BlockPos, IBlockState> out = new LinkedHashMap<>();
        TemplateTransform transform = template.transform(placement.libraryRotation(), placement.anchorX(), placement.anchorY(), placement.anchorZ());
        Rotation rotation = Rotations.toMinecraft(placement.libraryRotation());
        Foundation foundation = Foundation.fromRecord(placement.foundation(), template.view(placement.libraryRotation()), placement.anchorX(),
                placement.anchorY(), placement.anchorZ());
        for (Foundation.Fill fill : foundation.fills()) {
            IBlockState state = PlacementBuilder.foundationBlock(fill.bottom, rotation);
            for (int y = fill.box.minY(); y <= fill.box.maxY(); y++) {
                out.put(new BlockPos(fill.box.minX(), y, fill.box.minZ()), state);
            }
        }
        for (TemplateBlock block : template.blocks().between(0, written)) {
            if (!block.air()) {
                out.put(new BlockPos(transform.worldX(block.x(), block.z()), transform.worldY(block.y()), transform.worldZ(block.x(), block.z())),
                        block.state().withRotation(rotation));
            }
        }
        return out;
    }

    /** The world as {@link #changed} reads it. */
    interface Blocks {
        Block at(BlockPos pos);

        boolean air(BlockPos pos);

        static Blocks in(World world) {
            return new Blocks() {
                @Override
                public Block at(BlockPos pos) {
                    return world.getBlockState(pos).getBlock();
                }

                @Override
                public boolean air(BlockPos pos) {
                    return world.isAirBlock(pos);
                }
            };
        }
    }

    /**
     * Where the world no longer holds what a build did, as a short text, or null when it does:
     * every block it placed, its foundation too, is still that block, and every other cell of its
     * clear spaces is still air. Entrance route cells are left out, as they have their own recheck.
     * It does not guess who changed a cell: the work of a marker's handler counts as a change too.
     *
     * @param written how many of the template's blocks, in order, the build wrote; more than none
     * @param built   the cells the build came to
     */
    @Nullable
    static String changed(Template template, Placement p, int written, Predicate<BlockPos> built, Blocks world) {
        Map<BlockPos, IBlockState> placed = of(template, p, written);
        for (Map.Entry<BlockPos, IBlockState> e : placed.entrySet()) {
            BlockPos at = e.getKey();
            if (built.test(at) && world.at(at) != e.getValue().getBlock()) {
                return "the " + e.getValue().getBlock().getRegistryName() + " it placed at " + xyz(at) + " is " + world.at(at).getRegistryName() + " now";
            }
        }
        VolumeSet routes = VolumeSet.of(p.accessRoutes());
        for (Box box : template.view(p.libraryRotation()).clear().offset(p.anchorX(), p.anchorY(), p.anchorZ()).boxes()) {
            for (BlockPos at : BlockPos.getAllInBox(new BlockPos(box.minX(), box.minY(), box.minZ()), new BlockPos(box.maxX(), box.maxY(), box.maxZ()))) {
                if (built.test(at) && !placed.containsKey(at) && !routes.contains(at.getX(), at.getY(), at.getZ())
                        && !world.air(at)) {
                    return "the cell it cleared at " + xyz(at) + " holds " + world.at(at).getRegistryName() + " now";
                }
            }
        }
        return null;
    }

    private static String xyz(BlockPos at) {
        return at.getX() + " " + at.getY() + " " + at.getZ();
    }
}
