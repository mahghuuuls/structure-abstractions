package com.mahghuuuls.structureabstractions.generation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Collections;

import org.junit.jupiter.api.Test;

import com.mahghuuuls.structureabstractions.geometry.Box;
import com.mahghuuuls.structureabstractions.geometry.Rotation;
import com.mahghuuuls.structureabstractions.geometry.VolumeSet;
import com.mahghuuuls.structureabstractions.ledger.Candidate;
import com.mahghuuuls.structureabstractions.ledger.OccurrenceLimit;
import com.mahghuuuls.structureabstractions.ledger.Placement;
import com.mahghuuuls.structureabstractions.ledger.PlacementLedger;
import com.mahghuuuls.structureabstractions.ledger.AirSettings;
import com.mahghuuuls.structureabstractions.ledger.SpacingRule;

import net.minecraft.util.ResourceLocation;
import net.minecraftforge.event.terraingen.DecorateBiomeEvent;
import net.minecraftforge.event.terraingen.OreGenEvent;
import net.minecraftforge.event.terraingen.PopulateChunkEvent;

/** Which of the game's features the two shields deny, and where. */
class DecorationShieldTest {

    private static final ResourceLocation CRYPT = new ResourceLocation("test:crypt");
    private static final ResourceLocation HALL = new ResourceLocation("test:hall");

    private long nextId = 1;

    private PlacementLedger ledger() {
        return new PlacementLedger(0, new PlacementLedger.IdSource() {
            @Override
            public long next() {
                return nextId++;
            }

            @Override
            public void keepAbove(long usedId) {
            }
        }, () -> { });
    }

    /** A 16 by 16 space 8 blocks high, y 20 to 27, at x and z 100 to 115. */
    private static Candidate body(ResourceLocation type, int x, int z) {
        return new Candidate(type, type, 0, x, 20, z, Rotation.NONE, VolumeSet.of(Box.ofSize(x, 20, z, 16, 8, 16)), VolumeSet.empty(),
                new ArrayList<Box>(), VolumeSet.empty(), SpacingRule.of(0, null, Collections.<String>emptySet()), false,
                OccurrenceLimit.UNLIMITED);
    }

    private static Box block(int x, int y, int z) {
        return Box.between(x, y, z, x, y, z);
    }

    @Test
    void lavaThatIsStillToComeLiesInTheChunkOrItsPopulationArea() {
        Box late = FeatureShield.lateLava(-3, 2);
        assertEquals(java.util.Arrays.asList(-48, -25, 32, 55), java.util.Arrays.asList(late.minX(), late.maxX(), late.minZ(), late.maxZ()));
    }

    @Test
    void eachFeatureHasOneShield() {
        // Dungeons, fossils and gravel veins are the decoration shield's; lakes and springs the feature shield's.
        assertEquals("dungeon", DecorationShield.populateFeature(PopulateChunkEvent.Populate.EventType.DUNGEON, true));
        assertNull(DecorationShield.populateFeature(PopulateChunkEvent.Populate.EventType.LAKE, true));
        assertNull(DecorationShield.populateFeature(PopulateChunkEvent.Populate.EventType.LAVA, true));
        assertNull(DecorationShield.populateFeature(PopulateChunkEvent.Populate.EventType.ANIMALS, true));
        assertEquals("fire", DecorationShield.populateFeature(PopulateChunkEvent.Populate.EventType.FIRE, true));
        assertEquals("glowstone", DecorationShield.populateFeature(PopulateChunkEvent.Populate.EventType.GLOWSTONE, true));
        assertEquals("magma", DecorationShield.populateFeature(PopulateChunkEvent.Populate.EventType.NETHER_MAGMA, true));
        for (PopulateChunkEvent.Populate.EventType type : PopulateChunkEvent.Populate.EventType.values()) {
            assertFalse(FeatureShield.liquid(type, true) && DecorationShield.populateFeature(type, true) != null, type + " has two shields");
        }
        for (PopulateChunkEvent.Populate.EventType nether : new PopulateChunkEvent.Populate.EventType[] {PopulateChunkEvent.Populate.EventType.FIRE,
                PopulateChunkEvent.Populate.EventType.GLOWSTONE, PopulateChunkEvent.Populate.EventType.NETHER_MAGMA, PopulateChunkEvent.Populate.EventType.NETHER_LAVA,
                PopulateChunkEvent.Populate.EventType.NETHER_LAVA2}) {
            assertNull(DecorationShield.populateFeature(nether, false), nether + " under the open sky");
            assertFalse(FeatureShield.liquid(nether, false), nether + " under the open sky");
        }
        assertTrue(FeatureShield.liquid(PopulateChunkEvent.Populate.EventType.LAKE, false));
        assertTrue(FeatureShield.liquid(PopulateChunkEvent.Populate.EventType.LAKE, true));
        assertTrue(FeatureShield.liquid(PopulateChunkEvent.Populate.EventType.LAVA, true));
        assertTrue(FeatureShield.liquid(PopulateChunkEvent.Populate.EventType.NETHER_LAVA, true), "the springs");
        assertTrue(FeatureShield.liquid(PopulateChunkEvent.Populate.EventType.NETHER_LAVA2, true), "the pockets hidden in the rock");
        assertEquals("fossil", DecorationShield.decorateFeature(DecorateBiomeEvent.Decorate.EventType.FOSSIL));
        assertNull(DecorationShield.decorateFeature(DecorateBiomeEvent.Decorate.EventType.LAKE_WATER));
        assertNull(DecorationShield.decorateFeature(DecorateBiomeEvent.Decorate.EventType.LAKE_LAVA));
        assertNull(DecorationShield.decorateFeature(DecorateBiomeEvent.Decorate.EventType.TREE));
        // Of the ore generation, only gravel veins: gravel over an open pocket in the shell would not hold.
        assertEquals("gravel vein", DecorationShield.oreFeature(OreGenEvent.GenerateMinable.EventType.GRAVEL));
        assertNull(DecorationShield.oreFeature(OreGenEvent.GenerateMinable.EventType.IRON));
        assertNull(DecorationShield.oreFeature(OreGenEvent.GenerateMinable.EventType.DIRT));
        assertEquals(Box.between(-8, 0, -8, 39, 255, 39), FeatureShield.reach(0, 0, 256), "16 blocks around the population area, every height");
    }

    @Test
    void aNestUnderACeilingGuardsTheBlocksBesideItToo() {
        PlacementLedger ledger = ledger();
        Placement p = ledger.reserve(body(CRYPT, 100, 100).ceiling(new AirSettings(6, 120, 4))).placement();
        assertTrue(DecorationShield.guards(p, block(99, 23, 107)), "beside it");
        assertTrue(DecorationShield.guards(p, block(107, 28, 107)), "the rock it hangs from");
        assertFalse(DecorationShield.guards(p, block(98, 23, 107)));
        assertFalse(DecorationShield.guards(p, block(107, 29, 107)));
        assertEquals(1, DecorationShield.near(ledger, block(99, 23, 107)).size());
    }

    @Test
    void aPlacementOnACaveFloorGuardsOneBlockAroundWhatItHolds() {
        Placement p = ledger().reserve(body(CRYPT, 100, 100).caveFloor()).placement();
        Box held = p.everything().bounds();
        assertTrue(DecorationShield.guards(p, block(held.minX() - 1, held.minY() + 1, held.minZ() + 1)), "beside it");
        assertTrue(DecorationShield.guards(p, block(held.minX() + 1, held.maxY() + 1, held.minZ() + 1)), "above it");
        assertFalse(DecorationShield.guards(p, block(held.minX() - 2, held.minY() + 1, held.minZ() + 1)), "two blocks away");
    }

    @Test
    void anUndergroundPlacementGuardsItsSpaceShellAndCoverAsApproved() {
        Placement p = ledger().reserve(body(CRYPT, 100, 100).underground(1, 4)).placement();
        assertTrue(DecorationShield.guards(p, block(107, 23, 107)), "the space");
        assertTrue(DecorationShield.guards(p, block(99, 23, 107)), "the shell, 1 block west");
        assertFalse(DecorationShield.guards(p, block(98, 23, 107)), "beyond the shell");
        assertTrue(DecorationShield.guards(p, block(107, 19, 107)), "the shell, 1 block below");
        assertFalse(DecorationShield.guards(p, block(107, 18, 107)), "below the shell");
        assertTrue(DecorationShield.guards(p, block(107, 31, 107)), "the cover, 4 blocks above");
        assertFalse(DecorationShield.guards(p, block(107, 32, 107)), "above the cover");
    }

    @Test
    void theGroundThatAPlacementCountsOnIsHeld() {
        PlacementLedger ledger = ledger();
        ledger.reserve(body(CRYPT, 100, 100).underground(1, 4));
        Placement camp = ledger.reserve(body(HALL, 200, 100).caveFloor().withPlanSettings(3, 4, false, false)).placement();
        assertEquals(3, camp.planGroundVariation());
        assertTrue(DecorationShield.holds(ledger, block(107, 23, 107)), "the space");
        assertTrue(DecorationShield.holds(ledger, block(99, 23, 107)), "the shell");
        assertFalse(DecorationShield.holds(ledger, block(98, 23, 107)), "beyond the shell");
        assertTrue(DecorationShield.holds(ledger, block(107, 31, 107)), "the cover");
        assertFalse(DecorationShield.holds(ledger, block(107, 32, 107)), "above the cover");
        int lowest = 19 - camp.planGroundVariation();
        assertTrue(DecorationShield.holds(ledger, block(207, lowest, 107)), "the lowest ground a camp may stand on");
        assertFalse(DecorationShield.holds(ledger, block(207, lowest - 1, 107)));
        assertTrue(DecorationShield.holds(ledger, block(207, 90, 107)), "a ledge from which something could fall into it");
        assertFalse(DecorationShield.holds(ledger, block(218, 90, 107)), "a ledge beside it");
        assertTrue(DecorationShield.holds(ledger, Box.between(207, lowest - 3, 107, 207, lowest, 107)), "one of the blocks is enough");
        Placement nest = ledger.reserve(body(HALL, 300, 100).ceiling(new AirSettings(6, 120, 4)).withPlanSettings(3, 4, false, false)).placement();
        int highest = 28 + nest.planGroundVariation();
        assertTrue(DecorationShield.holds(ledger, block(307, highest, 107)), "the rock that a nest hangs from");
        assertFalse(DecorationShield.holds(ledger, block(307, highest + 1, 107)));
        assertFalse(DecorationShield.holds(ledger, block(150, 23, 107)));
    }

    @Test
    void theOpenCornerOfACampIsHeldToo() {
        PlacementLedger ledger = ledger();
        VolumeSet corner = VolumeSet.of(Box.ofSize(100, 20, 100, 120, 8, 8)).union(VolumeSet.of(Box.ofSize(100, 20, 100, 8, 8, 120)));
        ledger.reserve(new Candidate(CRYPT, CRYPT, 0, 100, 20, 100, Rotation.NONE, corner, VolumeSet.empty(), new ArrayList<Box>(), VolumeSet.empty(),
                SpacingRule.of(0, null, Collections.<String>emptySet()), false, OccurrenceLimit.UNLIMITED).caveFloor());
        assertTrue(DecorationShield.holds(ledger, block(219, 20, 219)), "the corner that the template leaves open");
        assertFalse(DecorationShield.holds(ledger, block(221, 20, 219)));
    }

    @Test
    void aSkyPlacementIsKeptFromEveryFeature() {
        PlacementLedger ledger = ledger();
        ledger.reserve(body(CRYPT, 100, 100).sky(new AirSettings(20, 30, 1)));
        assertTrue(DecorationShield.shielded(ledger, block(100, 27, 115), false), "dungeons, fossils and gravel");
        assertTrue(FeatureShield.shielded(ledger, block(100, 27, 115), false), "lakes and springs");
        assertFalse(DecorationShield.shielded(ledger, block(99, 23, 107), false), "it has no shell");
        assertFalse(DecorationShield.shielded(ledger, block(107, 28, 107), false), "and no cover");
        assertTrue(DecorationShield.shielded(ledger, FeatureShield.reach(5, 5, 256), false), "a feature near it, at any height");
    }

    @Test
    void theLedgerIsAskedWideEnoughForTheWidestShell() {
        PlacementLedger ledger = ledger();
        ledger.reserve(body(CRYPT, 100, 100).underground(3, 4));
        // Only the shell reaches x 97, 3 blocks west of the space: the ledger must be asked 3 blocks wider.
        assertTrue(DecorationShield.shielded(ledger, block(97, 23, 107), false));
        assertFalse(DecorationShield.shielded(ledger, block(96, 23, 107), false));
        assertTrue(FeatureShield.shielded(ledger, block(97, 23, 107), false), "lakes and springs are kept out of the shell too");
        assertFalse(FeatureShield.shielded(ledger, block(96, 23, 107), false));
    }

    @Test
    void lakesAndSpringsAreKeptFromEveryPlacementBuiltInParts() {
        PlacementLedger ledger = ledger();
        ledger.reserve(body(HALL, 300, 300).inParts());
        ledger.reserve(body(HALL, 500, 500));
        assertTrue(FeatureShield.shielded(ledger, block(307, 23, 307), false), "a surface placement built in parts");
        assertFalse(FeatureShield.shielded(ledger, block(507, 23, 507), false), "a placement built in one step is not shielded");
        assertFalse(DecorationShield.shielded(ledger, block(307, 23, 307), false), "dungeons, fossils and gravel only near underground placements");
    }

    @Test
    void belowARoofEveryPlacementIsKeptFromEveryFeature() {
        PlacementLedger ledger = ledger();
        ledger.reserve(body(HALL, 500, 500));
        assertTrue(FeatureShield.shielded(ledger, block(507, 23, 507), true), "one built in one step too");
        assertTrue(DecorationShield.shielded(ledger, block(507, 23, 507), true), "and on the ground too");
        assertFalse(FeatureShield.shielded(ledger, block(499, 23, 507), true), "it has no shell");
    }
}
