package com.mahghuuuls.structureabstractions.generation;

import com.mahghuuuls.structureabstractions.api.StructureTypeSpec;
import com.mahghuuuls.structureabstractions.definition.StructureType;
import com.mahghuuuls.structureabstractions.definition.Template;
import com.mahghuuuls.structureabstractions.geometry.Box;
import com.mahghuuuls.structureabstractions.ledger.Candidate;
import com.mahghuuuls.structureabstractions.ledger.Placement;

/** A ship: water goes on below every column of it, and nothing is written there. */
final class ShipMode extends WaterMode {

    static final ShipMode INSTANCE = new ShipMode();

    private ShipMode() {
    }

    /**
     * The lowest depth of the water: one block more than the template's layers from its ground layer
     * down, or what the author asks for when that is deeper.
     */
    private static int[] depths(int asked, Template template) {
        return new int[] {Math.max(asked, template.declarations().groundLevel() + 2), StructureTypeSpec.ANY_WATER_DEPTH};
    }

    @Override
    int[] depths(StructureType type, Template template) {
        return depths(type.spec().minWaterDepth(), template);
    }

    @Override
    FoundSpot found(Terrain terrain, Spot spot, int anchorY, int[] depths) {
        return FoundSpot.at(anchorY);
    }

    @Override
    Candidate withSettings(Candidate candidate, StructureType type, FoundSpot fit) {
        return candidate.ship(type.spec().minWaterDepth());
    }

    /** Every column still has open water of the depth the placement was approved with. */
    @Override
    PartBuilder.Check check(Terrain terrain, Placement placement, Template template, Box columns, Box area) {
        String wrong = wrongWater(terrain, columns, depths(placement.planWaterDepth(), template));
        return wrong == null ? PartBuilder.Check.pass() : PartBuilder.Check.fail("ground changed", wrong);
    }
}
