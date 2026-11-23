package com.mahghuuuls.structureabstractions.generation;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

import org.junit.jupiter.api.Test;

import com.mahghuuuls.structureabstractions.api.StructureTypeSpec;
import com.mahghuuuls.structureabstractions.geometry.Box;

import net.minecraft.util.ResourceLocation;

class SiteRulesTest {

    private static final ResourceLocation PLAINS = new ResourceLocation("minecraft:plains");
    private static final ResourceLocation SUNFLOWERS = new ResourceLocation("minecraft:mutated_plains");
    private static final ResourceLocation DESERT = new ResourceLocation("minecraft:desert");

    private static Set<String> types(String... names) {
        return new HashSet<>(Arrays.asList(names));
    }

    @Test
    void dimensionFilter() {
        StructureTypeSpec open = StructureTypeSpec.builder().build();
        assertTrue(SiteRules.dimensionAllowed(open, 0, true));
        assertTrue(SiteRules.dimensionAllowed(open, 42, true));
        assertFalse(SiteRules.dimensionAllowed(open, -1, false), "no sky light: never a ground-surface placement");

        StructureTypeSpec overworld = StructureTypeSpec.builder().allowDimensions(0).build();
        assertTrue(SiteRules.dimensionAllowed(overworld, 0, true));
        assertFalse(SiteRules.dimensionAllowed(overworld, 1, true));

        StructureTypeSpec both = StructureTypeSpec.builder().allowDimensions(0).denyDimensions(0).build();
        assertFalse(SiteRules.dimensionAllowed(both, 0, true), "the deny list wins");
    }

    @Test
    void biomeFilter() {
        assertTrue(SiteRules.biomeAllowed(StructureTypeSpec.builder().build(), DESERT, types("SANDY", "HOT", "DRY")), "empty lists allow all");

        StructureTypeSpec plainsOnly = StructureTypeSpec.builder().allowBiomeTypes("PLAINS").denyBiomes(SUNFLOWERS).build();
        assertTrue(SiteRules.biomeAllowed(plainsOnly, PLAINS, types("PLAINS")));
        assertFalse(SiteRules.biomeAllowed(plainsOnly, SUNFLOWERS, types("PLAINS", "RARE")), "deny list wins over an allowed type");
        assertFalse(SiteRules.biomeAllowed(plainsOnly, DESERT, types("SANDY", "HOT", "DRY")));

        StructureTypeSpec groups = StructureTypeSpec.builder().allowBiomes(PLAINS, DESERT).allowBiomeTypes("hot").build();
        assertTrue(SiteRules.biomeAllowed(groups, DESERT, types("SANDY", "HOT", "DRY")), "both groups pass; type names ignore case");
        assertFalse(SiteRules.biomeAllowed(groups, PLAINS, types("PLAINS")), "every non-empty allow group must pass");

        StructureTypeSpec noCold = StructureTypeSpec.builder().denyBiomeTypes("COLD").build();
        assertFalse(SiteRules.biomeAllowed(noCold, PLAINS, types("PLAINS", "COLD")));
        assertTrue(SiteRules.biomeAllowed(noCold, PLAINS, Collections.<String>emptySet()));
    }

    @Test
    void everyNeighbourOfAPopulationAreaBlockLiesInTheFourChunksPopulationKeepsLoaded() {
        // A chunk is populated only while it and its east, south and south-east neighbours are
        // loaded, so a block that looks at its neighbours, such as a chest, loads nothing new.
        for (int chunk = -40; chunk <= 40; chunk++) {
            int[] area = SiteRules.anchorRange(chunk, 0, 0);
            assertEquals(Box.POPULATION_AREA_SIZE - 1, area[1] - area[0]);
            assertEquals(chunk, (area[0] - 1) >> 4, "the west neighbour of the area's first column");
            assertEquals(chunk + 1, (area[1] + 1) >> 4, "the east neighbour of the area's last column");
        }
    }

    @Test
    void anchorRangeKeepsTheExtentInsideThePopulationArea() {
        // Chunk 2: population area x 40..55. A 9 wide extent at 0..8 may start at 40..47.
        assertArrayEquals(new int[] {40, 47}, SiteRules.anchorRange(2, 0, 8));
        // An extent that starts 3 blocks after its anchor (air margin cut away).
        assertArrayEquals(new int[] {37, 44}, SiteRules.anchorRange(2, 3, 11));
        // 16 wide fits exactly; negative chunks work the same.
        assertArrayEquals(new int[] {-24, -24}, SiteRules.anchorRange(-2, 0, 15));
        int[] tooWide = SiteRules.anchorRange(0, 0, 16);
        assertTrue(tooWide[1] < tooWide[0]);
    }

    @Test
    void groundVariation() {
        assertTrue(SiteRules.evenEnough(64, 66, 2));
        assertFalse(SiteRules.evenEnough(64, 67, 2));
        assertTrue(SiteRules.evenEnough(70, 70, 0));
    }
}
