package com.mahghuuuls.structureabstractions.generation;

import com.mahghuuuls.structureabstractions.api.RejectionReason;
import com.mahghuuuls.structureabstractions.api.StructureTypeSpec;
import com.mahghuuuls.structureabstractions.definition.Template;
import com.mahghuuuls.structureabstractions.geometry.Box;
import com.mahghuuuls.structureabstractions.geometry.VolumeSet;
import com.mahghuuuls.structureabstractions.ledger.Candidate;
import com.mahghuuuls.structureabstractions.ledger.Placement;

/**
 * A template with a marked front, which must face a certain land: the first allowed turn that fits is
 * taken. What is decided before the land is read uses the columns of every turn ({@link Spot#columns}),
 * so it does not depend on the turn that is found.
 */
abstract class FrontMode extends SiteMode {

    /** The columns of a turned spot whose biomes the type's rules are asked for. */
    abstract Box biomeColumns(Spot turned);

    /** The site rules for one turn, whose biomes are allowed. */
    abstract FoundSpot fitTurned(Terrain terrain, Spot turned);

    /**
     * The first highest column by the surface alone. For land that is not generated yet that surface can be
     * one block off ({@link LandShape}) and a cave or ravine can be missing in it, so it only tells which chunk to read
     * in full first: what is refused must be refused by the land as it will be, or it depended on what is loaded.
     */
    static int[] highestColumn(Terrain terrain, Box columns) {
        int[] found = null;
        int highest = Integer.MIN_VALUE;
        for (int x = columns.minX(); x <= columns.maxX(); x++) {
            for (int z = columns.minZ(); z <= columns.maxZ(); z++) {
                int surface = terrain.highestSurface(x, z);
                if (surface > highest) {
                    highest = surface;
                    found = new int[] {x, z};
                }
            }
        }
        return found;
    }

    static String turn(Spot spot) {
        return "turned " + spot.rotation.label() + ", ";
    }

    /** The first turn that fits. When none does, the refusal of the first turn that was refused by its land, or for the biome. */
    @Override
    final FoundSpot fit(Terrain terrain, Spot spot) {
        FoundSpot refused = null;
        for (Spot turned : spot.turns) {
            Box columns = biomeColumns(turned);
            FoundSpot found = SiteRules.biomesAllowed(terrain, spot.type.spec(), columns, (columns.minX() + columns.maxX()) >> 1, (columns.minZ() + columns.maxZ()) >> 1)
                    ? fitTurned(terrain, turned) : FoundSpot.refused(RejectionReason.BIOME, null);
            if (found.reason == null) {
                return found.of(turned);
            }
            if (refused == null || refused.reason == RejectionReason.BIOME) {
                refused = found;
            }
        }
        return refused;
    }

    @Override
    final boolean findsTurn() {
        return true;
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

    @Override
    Box counted(VanillaStructureIndex.Piece piece) {
        return SurfaceMode.INSTANCE.counted(piece);
    }

    @Override
    boolean countsUpward(VanillaStructureIndex.Piece piece, int top) {
        return SurfaceMode.INSTANCE.countsUpward(piece, top);
    }

    @Override
    String describe(VanillaStructureIndex.Piece piece) {
        return SurfaceMode.INSTANCE.describe(piece);
    }

    @Override
    VolumeSet keptFromVanilla(Candidate candidate, int anchorY, Spot spot) {
        return SurfaceMode.INSTANCE.keptFromVanilla(candidate, anchorY, spot);
    }
}
