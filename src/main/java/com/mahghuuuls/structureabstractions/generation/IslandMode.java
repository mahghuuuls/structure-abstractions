package com.mahghuuuls.structureabstractions.generation;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;


import com.mahghuuuls.structureabstractions.definition.FloorColumn;
import com.mahghuuuls.structureabstractions.definition.StructureType;
import com.mahghuuuls.structureabstractions.definition.Template;
import com.mahghuuuls.structureabstractions.definition.TemplateView;
import com.mahghuuuls.structureabstractions.geometry.Box;
import com.mahghuuuls.structureabstractions.geometry.VolumeSet;
import com.mahghuuuls.structureabstractions.ledger.Candidate;
import com.mahghuuuls.structureabstractions.ledger.IslandRecord;
import com.mahghuuuls.structureabstractions.ledger.Placement;

import net.minecraft.block.state.IBlockState;

/**
 * An island: the water under each column whose lowest
 * block lies at or below it is filled down to the sea floor. The space reserved for the fill is one box
 * for each part; which cells are filled is known from the placement's {@link IslandRecord}, read by
 * {@link BuiltBlocks#fill}.
 */
final class IslandMode extends WaterMode {

    static final IslandMode INSTANCE = new IslandMode();

    private IslandMode() {
    }

    @Override
    int[] depths(StructureType type, Template template) {
        return new int[] {type.minWaterDepth(template), type.spec().maxWaterDepth()};
    }

    @Override
    FoundSpot found(Terrain terrain, Spot spot, int anchorY, int[] depths) {
        IBlockState fill = spot.type.spec().islandFill();
        IslandRecord record = new IslandRecord(depths[0], depths[1], fill.getBlock().getRegistryName(), fill.getBlock().getMetaFromState(fill), spot.columns);
        readFloor(terrain, spot.view, spot.anchorX, anchorY, spot.anchorZ, record);
        return FoundSpot.at(anchorY, record, VolumeSet.of(boxes(record, spot.view, spot.anchorX, anchorY, spot.anchorZ)));
    }

    /** Sets, for every column of the record that stands on the sea floor, the height its fill starts at. All of them have open sea. */
    private static void readFloor(Terrain terrain, TemplateView view, int anchorX, int anchorY, int anchorZ, IslandRecord record) {
        for (FloorColumn c : view.floorColumns()) {
            int x = anchorX + c.x();
            int z = anchorZ + c.z();
            if (inside(record.columns(), x, z)) {
                int lowest = terrain.seaSurface() - terrain.waterDepth(x, z) + 1;
                record.fillFrom(x, z, lowest < anchorY + c.bottomY() ? lowest : IslandRecord.NONE);
            }
        }
    }

    private static boolean inside(Box columns, int x, int z) {
        return x >= columns.minX() && x <= columns.maxX() && z >= columns.minZ() && z <= columns.maxZ();
    }

    /** One box for each part with fill in the columns of the record: around the filled columns, from their lowest height to their highest. */
    private static List<Box> boxes(IslandRecord record, TemplateView view, int anchorX, int anchorY, int anchorZ) {
        Map<Long, Box> byPart = new HashMap<>();
        for (FloorColumn c : view.floorColumns()) {
            int x = anchorX + c.x();
            int z = anchorZ + c.z();
            int lowest = inside(record.columns(), x, z) ? record.lowest(x, z) : IslandRecord.NONE;
            if (lowest != IslandRecord.NONE) {
                byPart.merge((long) Box.populationAreaChunk(x) << 32 ^ (Box.populationAreaChunk(z) & 0xFFFFFFFFL),
                        Box.between(x, lowest, z, x, anchorY + c.bottomY() - 1, z), Box::union);
            }
        }
        return new ArrayList<>(byPart.values());
    }

    @Override
    Candidate withSettings(Candidate candidate, StructureType type, FoundSpot fit) {
        return candidate.island(fit.island);
    }

    /**
     * Every column still has open water of a depth the placement was approved with. The fill then goes
     * down to the floor that is there now; where that is deeper than planned, the check names the space
     * to reserve too.
     */
    @Override
    PartBuilder.Check check(Terrain terrain, Placement placement, Template template, Box columns, Box area) {
        IslandRecord planned = placement.island();
        if (BuiltBlocks.fillBlock(placement) == null) {
            return PartBuilder.Check.fail("missing definition", "its fill block " + planned.block() + " is not registered now");
        }
        String wrong = wrongWater(terrain, columns, new int[] {planned.minDepth(), planned.maxDepth()});
        if (wrong != null) {
            return PartBuilder.Check.fail("ground changed", wrong);
        }
        TemplateView view = template.view(placement.libraryRotation());
        IslandRecord real = new IslandRecord(planned.minDepth(), planned.maxDepth(), planned.block(), planned.metadata(), columns);
        readFloor(terrain, view, placement.anchorX(), placement.anchorY(), placement.anchorZ(), real);
        List<Box> beyond = new ArrayList<>();
        for (Box needed : boxes(real, view, placement.anchorX(), placement.anchorY(), placement.anchorZ())) {
            if (!holds(placement.terrainChangeSpace(), needed)) {
                beyond.add(needed);
            }
        }
        return PartBuilder.Check.island(real, VolumeSet.of(beyond));
    }

    /** True when one box of the space holds the whole box, as the box reserved for a part's fill does unless the floor is deeper than planned. */
    private static boolean holds(VolumeSet space, Box needed) {
        for (Box b : space.boxes()) {
            if (b.union(needed).equals(b)) {
                return true;
            }
        }
        return false;
    }
}
