package com.mahghuuuls.structureabstractions.definition;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import com.mahghuuuls.structureabstractions.api.StructureTypeSpec;

class DimensionRuleTest {

    private static StructureTypeSpec.Builder crypt() {
        return StructureTypeSpec.builder().underground(10, 60);
    }

    private static boolean overworld(StructureTypeSpec.Builder spec) {
        return DimensionRule.allows(spec.build(), 0, "overworld", true);
    }

    private static boolean nether(StructureTypeSpec.Builder spec) {
        return DimensionRule.allows(spec.build(), -1, "the_nether", false);
    }

    @Test
    void aTypeThatNamesNoDimensionStaysWhereSkyLightIs() {
        assertTrue(overworld(crypt()));
        assertTrue(DimensionRule.allows(crypt().build(), 42, "far", true));
        assertFalse(nether(crypt()), "also where its kind works");
        assertFalse(DimensionRule.allows(crypt().build(), 42, "cavern", false));
    }

    private static boolean end(StructureTypeSpec.Builder spec) {
        return DimensionRule.allows(spec.allowDimensionTypes("the_end").build(), 1, "the_end", false);
    }

    @Test
    void aDimensionIsNamedByNumberOrByName() {
        assertTrue(nether(crypt().allowDimensions(-1)));
        assertTrue(nether(crypt().allowDimensionTypes("the_nether")));
        assertFalse(nether(crypt().surfacePath().allowDimensionTypes("the_nether")), "no surface there");
        assertTrue(nether(crypt().surfacePath().cavePath().allowDimensionTypes("the_nether")));
        assertTrue(overworld(crypt().surfacePath().allowDimensionTypes("the_nether").allowDimensions(0)));
        assertFalse(overworld(crypt().allowDimensionTypes("the_nether")));
        assertFalse(overworld(crypt().allowDimensions(-1)));
        assertTrue(overworld(crypt().allowDimensions(0).allowDimensionTypes("the_nether")), "the two lists count together");
        assertTrue(nether(crypt().allowDimensions(0).allowDimensionTypes("the_nether")));
        assertFalse(nether(crypt().allowDimensionTypes("The_Nether")));
        assertTrue(DimensionRule.allows(StructureTypeSpec.builder().allowDimensionTypes("cavern").build(), 42, "cavern", false),
                "a dimension without sky light the table does not know has every kind");
    }

    @Test
    void denyingWins() {
        assertFalse(overworld(crypt().allowDimensions(0).denyDimensions(0)));
        assertFalse(overworld(crypt().allowDimensions(0).denyDimensionTypes("overworld")));
        assertFalse(nether(crypt().allowDimensionTypes("the_nether").denyDimensions(-1)));
        assertFalse(overworld(crypt().denyDimensionTypes("overworld")));
        assertTrue(overworld(crypt().denyDimensionTypes("the_nether")), "a type that only denies is still placed elsewhere");
        assertFalse(nether(crypt().denyDimensions(0)), "and denying another dimension does not name this one");
    }

    @Test
    void aKindThatDoesNotWorkInADimensionIsNeverPlacedThere() {
        assertFalse(nether(StructureTypeSpec.builder().sky(60, 100).allowDimensions(-1)));
        assertFalse(nether(StructureTypeSpec.builder().island().allowDimensions(-1)));
        assertTrue(end(StructureTypeSpec.builder()));
        assertTrue(end(StructureTypeSpec.builder().sky(100, 200)));
        assertTrue(end(crypt()));
        assertTrue(end(StructureTypeSpec.builder().caveFloor(10, 60)));
        assertTrue(end(StructureTypeSpec.builder().ceiling(10, 60)));
        assertTrue(nether(StructureTypeSpec.builder().ceiling(10, 60).allowDimensions(-1)));
        assertFalse(end(StructureTypeSpec.builder().island()), "no sea");
        assertTrue(DimensionRule.allows(StructureTypeSpec.builder().sky(100, 200).build(), 4, "AetherI", true));
        assertFalse(DimensionRule.allows(StructureTypeSpec.builder().island().build(), 4, "AetherI", true), "it has no sea");
        assertTrue(DimensionRule.allows(StructureTypeSpec.builder().island().build(), 4, "far", true));
        assertFalse(nether(StructureTypeSpec.builder().ship().allowDimensions(-1)));
        assertFalse(end(StructureTypeSpec.builder().ship()));
        assertFalse(DimensionRule.allows(StructureTypeSpec.builder().ship().build(), 4, "AetherI", true));
        assertTrue(DimensionRule.allows(StructureTypeSpec.builder().ship().build(), 4, "far", true));
        assertFalse(nether(StructureTypeSpec.builder().coast().allowDimensions(-1)));
        assertFalse(end(StructureTypeSpec.builder().coast()));
        assertFalse(DimensionRule.allows(StructureTypeSpec.builder().coast().build(), 4, "AetherI", true));
        assertTrue(DimensionRule.allows(StructureTypeSpec.builder().coast().build(), 4, "far", true));
        assertFalse(nether(StructureTypeSpec.builder().mountainSide().allowDimensions(-1)));
        assertTrue(end(StructureTypeSpec.builder().mountainSide().allowDimensions(1)));
        assertTrue(DimensionRule.allows(StructureTypeSpec.builder().mountainSide().build(), 4, "AetherI", true));
    }

    @Test
    void numbersAndNamesAreListedTogether() {
        StructureTypeSpec spec = crypt().allowDimensions(0, -1).allowDimensionTypes("AetherI").build();
        assertEquals("[0, -1, AetherI]", DimensionRule.listed(spec.allowedDimensions(), spec.allowedDimensionTypes()).toString());
    }
}
