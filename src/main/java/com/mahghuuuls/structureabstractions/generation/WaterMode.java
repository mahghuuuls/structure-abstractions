package com.mahghuuuls.structureabstractions.generation;

import javax.annotation.Nullable;

import com.mahghuuuls.structureabstractions.api.RejectionReason;
import com.mahghuuuls.structureabstractions.api.StructureTypeSpec;
import com.mahghuuuls.structureabstractions.definition.StructureType;
import com.mahghuuuls.structureabstractions.definition.Template;
import com.mahghuuuls.structureabstractions.geometry.Box;
import com.mahghuuuls.structureabstractions.geometry.VolumeSet;
import com.mahghuuuls.structureabstractions.ledger.Candidate;
import com.mahghuuuls.structureabstractions.ledger.Placement;
import com.mahghuuuls.structureabstractions.ledger.PlacementLedger;

/**
 * In the sea, for an island and a ship: the template's ground layer is level with the surface of the
 * sea, and every column of the footprint has open water there, of a depth the mode allows. What is
 * written below the template is the mode's own.
 */
abstract class WaterMode extends SiteMode {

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

    /** The lowest and the highest depth the water may have in every column. */
    abstract int[] depths(StructureType type, Template template);

    /** The spot at the height the sea gives, where every column has water of a depth in the range and all land that is needed is read. */
    abstract FoundSpot found(Terrain terrain, Spot spot, int anchorY, int[] depths);

    /** Height from the sea, then the water of every column. */
    @Override
    final FoundSpot fit(Terrain terrain, Spot spot) {
        int anchorY = terrain.seaSurface() - spot.template.declarations().groundLevel();
        if (anchorY < 1 || anchorY + spot.template.sizeY() > terrain.buildHeight()) {
            return FoundSpot.refused(RejectionReason.TERRAIN, "with its ground layer at the surface of the sea, y " + terrain.seaSurface()
                    + ", the template does not fit between the floor and the top of the world");
        }
        int[] depths = depths(spot.type, spot.template);
        for (int[] chunk : cornersFirst(spot.columns)) {
            FoundSpot unreadable = unreadable(terrain.surfaceReadable(chunk[0], chunk[1]), chunk[0], chunk[1]);
            if (unreadable != null) {
                return unreadable;
            }
            String wrong = wrongWater(terrain, spot.columns.withinColumns(Box.ofSize(chunk[0] << 4, 0, chunk[1] << 4, 16, 1, 16)), depths);
            if (wrong != null) {
                return FoundSpot.refused(RejectionReason.TERRAIN, wrong);
            }
        }
        FoundSpot unreadable = cornersInFull(terrain, spot.columns);
        return unreadable != null ? unreadable : found(terrain, spot, anchorY, depths);
    }

    /** The first column without open sea of a depth in the range, or null when there is none. */
    @Nullable
    static String wrongWater(Terrain terrain, Box columns, int[] depths) {
        for (int x = columns.minX(); x <= columns.maxX(); x++) {
            for (int z = columns.minZ(); z <= columns.maxZ(); z++) {
                int depth = terrain.waterDepth(x, z);
                if (depth == 0) {
                    return "the column at " + x + " " + z + " has no open water at y " + terrain.seaSurface();
                }
                if (depth < depths[0] || depth > depths[1]) {
                    return "the water at " + x + " " + z + " is " + depth + " deep, outside " + depths[0] + " to " + depths[1];
                }
            }
        }
        return null;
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
}
