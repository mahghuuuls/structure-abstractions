package com.mahghuuuls.structureabstractions.integration.iceandfire;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import java.util.Arrays;

import org.junit.jupiter.api.Test;

import com.mahghuuuls.structureabstractions.geometry.Box;

/** Each Ice and Fire family's envelope, worked out by hand from the target's numbers; all full height. */
class IceAndFireEnvelopeTest {

    @Test
    void aDenReachesItsSideShellsWestNorthAndSouthAndOnlyItsMainShellEast() {
        // Main radius 124 / 5 + 7 = 31; side shells 29 out, radius 2 * 10 + 7 = 27; decoration 2 more.
        assertEquals(31, IceAndFireEnvelope.DEN_RADIUS);
        assertEquals(27, IceAndFireEnvelope.DEN_SIDE_RADIUS);
        // 29 + 27 + 2 = 58 west, north and south; 31 + 2 = 33 east.
        assertEquals(Box.between(42, 0, 142, 133, 255, 258), IceAndFireEnvelope.den(100, 200));
    }

    @Test
    void roostsHydraCavesAndMausoleumsAreSquaresAroundTheirPosition() {
        assertEquals(Box.between(-35, 0, -35, 35, 255, 35), IceAndFireEnvelope.roost(0, 0));
        assertEquals(Box.between(87, 0, -13, 113, 255, 13), IceAndFireEnvelope.hydraCave(100, 0));
        assertEquals(Box.between(-27, 0, 73, 27, 255, 127), IceAndFireEnvelope.mausoleum(0, 100));
    }

    @Test
    void aHydraCavesDoorwaysRunFromItsWallToTheEnvelopesEdge() {
        assertEquals(Arrays.asList(
                Box.between(-3, 0, -13, 3, 255, -9), Box.between(-3, 0, 9, 3, 255, 13),
                Box.between(-13, 0, -3, -9, 255, 3), Box.between(9, 0, -3, 13, 255, 3)), IceAndFireEnvelope.hydraDoorways(0, 0));
    }

    @Test
    void aHiveIsDecidedOnItsLargestExtentAndRecordedAroundWhatItBuilt() {
        // Rooms: 9 + 24 + 6 * (5 + 24) + 9 = 216; an entrance at the last path's end, 64 up and 6 around: 207 + 64 + 6 = 277.
        assertEquals(277, IceAndFireEnvelope.HIVE_REACH);
        assertEquals(Box.between(-277, 0, -277, 277, 255, 277), IceAndFireEnvelope.hiveWorstCase(0, 0));
        assertEquals(Box.between(-14, 0, -34, 64, 255, 14),
                IceAndFireEnvelope.hiveBuilt(Arrays.asList(new int[] {0, 0}, new int[] {50, -20}, new int[] {10, 0})));
    }

    @Test
    void aPixieVillageIsItsPiecesClippedAndAGraveyardItsCornersBothWithTheirReaction() {
        assertEquals(3, IceAndFireEnvelope.REACTION);
        // Pieces -20..50 by -40..10, clipped to -32..32: -20..32 by -32..10, then 3 around.
        assertEquals(Box.between(-23, 0, -35, 35, 255, 13),
                IceAndFireEnvelope.pixieVillage(new int[] {-20, -40, 50, 10}, new int[] {-32, -32, 32, 32}));
        // Corners in any order: 5..18 by 7..22, then 3 around.
        assertEquals(Box.between(2, 0, 4, 21, 255, 25), IceAndFireEnvelope.graveyard(18, 7, 5, 22));
    }

    @Test
    void keysNameTheFamilyAndThePosition() {
        assertEquals("fire_dragon_den@1,30,-2", IceAndFireEnvelope.key("fire_dragon_den", 1, 30, -2));
        assertNotEquals(IceAndFireEnvelope.key("hydra_cave", 1, 2, 3), IceAndFireEnvelope.key("hydra_cave", 1, 3, 2));
        assertNotEquals(IceAndFireEnvelope.key("hydra_cave", 1, 2, 3), IceAndFireEnvelope.key("mausoleum", 1, 2, 3));
    }
}
