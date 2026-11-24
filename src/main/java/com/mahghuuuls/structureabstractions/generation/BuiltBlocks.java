package com.mahghuuuls.structureabstractions.generation;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.mahghuuuls.structureabstractions.definition.Rotations;
import com.mahghuuuls.structureabstractions.definition.Template;
import com.mahghuuuls.structureabstractions.definition.TemplateBlock;
import com.mahghuuuls.structureabstractions.geometry.TemplateTransform;
import com.mahghuuuls.structureabstractions.ledger.Placement;

import net.minecraft.block.state.IBlockState;
import net.minecraft.util.Rotation;
import net.minecraft.util.math.BlockPos;

/**
 * The blocks a finished build placed, by world position: the template's non-air blocks, turned,
 * and the foundation's fill, as the builder writes them. Clear-space air is not a placed block.
 * Rebuilt from the placement's record, so it can be asked after a restart.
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
        List<TemplateBlock> blocks = template.blocks();
        for (TemplateBlock block : blocks) {
            if (!block.air()) {
                out.put(new BlockPos(transform.worldX(block.x(), block.z()), transform.worldY(block.y()), transform.worldZ(block.x(), block.z())),
                        block.state().withRotation(rotation));
            }
        }
        return out;
    }
}
