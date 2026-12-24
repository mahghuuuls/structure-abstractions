package com.mahghuuuls.structureabstractions.generation;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import javax.annotation.Nullable;

import com.mahghuuuls.structureabstractions.api.RejectionReason;
import com.mahghuuuls.structureabstractions.api.StructureTypeSpec;
import com.mahghuuuls.structureabstractions.definition.FloorColumn;
import com.mahghuuuls.structureabstractions.definition.StructureType;
import com.mahghuuuls.structureabstractions.definition.Template;
import com.mahghuuuls.structureabstractions.definition.TemplateView;
import com.mahghuuuls.structureabstractions.geometry.Box;
import com.mahghuuuls.structureabstractions.geometry.VolumeSet;
import com.mahghuuuls.structureabstractions.ledger.Candidate;
import com.mahghuuuls.structureabstractions.ledger.IslandRecord;
import com.mahghuuuls.structureabstractions.ledger.Placement;
import com.mahghuuuls.structureabstractions.ledger.PlacementLedger;

import net.minecraft.block.state.IBlockState;

/**
 * In the sea: every column has open water at the surface of the sea, of a depth the type allows; the
 * template's ground layer is level with that surface, and the water under each column whose lowest
 * block lies at or below it is filled down to the sea floor. The space reserved for the fill is one box
 * for each part; which cells are filled is known from the placement's {@link IslandRecord}, read by
 * {@link BuiltBlocks#fill}.
 */
final class IslandMode extends SiteMode {

    static final IslandMode INSTANCE = new IslandMode();

    private IslandMode() {
    }

    @Override
    int around(StructureTypeSpec spec) {
        return 0;
    }

    @Override
    int around(Placement placement) {
        return 0;
    }

    @Override
    int heights(StructureTypeSpec spec, Template template) {
        return 0;
    }

    @Override
    int lowestAnchor(StructureTypeSpec spec, Template template) {
        return 0;
    }

    /** Height from the sea, then the water of every column. */
    @Override
    FoundSpot fit(Terrain terrain, Spot spot) {
        StructureTypeSpec spec = spot.type.spec();
        int anchorY = terrain.seaSurface() - spot.template.declarations().groundLevel();
        if (anchorY < 1 || anchorY + spot.template.sizeY() > terrain.buildHeight()) {
            return FoundSpot.refused(RejectionReason.TERRAIN, "with its ground layer at the surface of the sea, y " + terrain.seaSurface()
                    + ", the template does not fit between the floor and the top of the world");
        }
        for (int[] chunk : cornersFirst(spot.columns)) {
            FoundSpot unreadable = unreadable(terrain.surfaceReadable(chunk[0], chunk[1]), chunk[0], chunk[1]);
            if (unreadable != null) {
                return unreadable;
            }
            Box here = spot.columns.withinColumns(Box.ofSize(chunk[0] << 4, 0, chunk[1] << 4, 16, 1, 16));
            String wrong = wrongWater(terrain, here, spot.type.minWaterDepth(spot.template), spec.maxWaterDepth());
            if (wrong != null) {
                return FoundSpot.refused(RejectionReason.TERRAIN, wrong);
            }
        }
        FoundSpot unreadable = cornersInFull(terrain, spot.columns);
        if (unreadable != null) {
            return unreadable;
        }
        IBlockState fill = spec.islandFill();
        IslandRecord record = new IslandRecord(spot.type.minWaterDepth(spot.template), spec.maxWaterDepth(), fill.getBlock().getRegistryName(),
                fill.getBlock().getMetaFromState(fill), spot.columns);
        readFloor(terrain, spot.view, spot.anchorX, anchorY, spot.anchorZ, record);
        return FoundSpot.at(anchorY, record, VolumeSet.of(boxes(record, spot.view, spot.anchorX, anchorY, spot.anchorZ)));
    }

    /** The first column without open sea of a depth in the range, or null when there is none. */
    @Nullable
    private static String wrongWater(Terrain terrain, Box columns, int minDepth, int maxDepth) {
        for (int x = columns.minX(); x <= columns.maxX(); x++) {
            for (int z = columns.minZ(); z <= columns.maxZ(); z++) {
                int depth = terrain.waterDepth(x, z);
                if (depth == 0) {
                    return "the column at " + x + " " + z + " has no open water at y " + terrain.seaSurface();
                }
                if (depth < minDepth || depth > maxDepth) {
                    return "the water at " + x + " " + z + " is " + depth + " deep, outside " + minDepth + " to " + maxDepth;
                }
            }
        }
        return null;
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
    Box counted(VanillaStructureIndex.Piece piece) {
        return piece.counted;
    }

    @Override
    boolean countsUpward(VanillaStructureIndex.Piece piece, int top) {
        return piece.counted.minY() <= 0 && piece.counted.maxY() >= top;
    }

    @Override
    String describe(VanillaStructureIndex.Piece piece) {
        return piece.toString();
    }

    @Override
    VolumeSet keptFromVanilla(Candidate candidate, int anchorY, Spot spot) {
        return PlacementLedger.vanillaSpace(candidate);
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
        String wrong = wrongWater(terrain, columns, planned.minDepth(), planned.maxDepth());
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
