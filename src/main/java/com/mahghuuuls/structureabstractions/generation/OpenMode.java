package com.mahghuuuls.structureabstractions.generation;

import com.mahghuuuls.structureabstractions.api.StructureTypeSpec;
import com.mahghuuuls.structureabstractions.definition.Template;
import com.mahghuuuls.structureabstractions.geometry.Box;
import com.mahghuuuls.structureabstractions.geometry.VolumeSet;
import com.mahghuuuls.structureabstractions.ledger.Candidate;
import com.mahghuuuls.structureabstractions.ledger.Placement;

/**
 * On the ground, in a form that is found from the land: a turn or a length ({@link Spot#turns}). The
 * height follows from the ground, and vanilla structures count as they do for any structure on the ground.
 */
abstract class OpenMode extends SiteMode {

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
