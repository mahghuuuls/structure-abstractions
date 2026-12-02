package com.mahghuuuls.structureabstractions.generation;

import java.util.function.Predicate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Collections;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.mahghuuuls.structureabstractions.api.RejectionReason;
import com.mahghuuuls.structureabstractions.geometry.Box;

/** The solid-ground rule of underground placement, over block kinds given by a function. */
class UndergroundFitTest {

    /** A 16 by 16 structure space 8 blocks high, at anchor height 0. */
    private static final List<Box> SPACE = Collections.singletonList(Box.between(0, 0, 0, 15, 7, 15));

    /** Solid rock up to y 64, open above, except where the given test says open or lava. */
    private static UndergroundFit.BlockSource rock(Predicate<int[]> open, Predicate<int[]> lava) {
        return (x, y, z) -> {
            int[] at = {x, y, z};
            if (lava.test(at)) {
                return ChunkSummary.Kind.LAVA;
            }
            return y > 64 || y < 0 || open.test(at) ? ChunkSummary.Kind.OPEN : ChunkSummary.Kind.SOLID;
        };
    }

    private static UndergroundFit.BlockSource solid() {
        return rock(at -> false, at -> false);
    }

    @Test
    void solidRockTakesTheSeededStartHeight() {
        UndergroundFit.Result r = UndergroundFit.find(solid(), SPACE, 10, 33, 5, 1, 4);
        assertTrue(r.fits());
        assertEquals(15, r.anchorY);
        assertEquals(10, UndergroundFit.find(solid(), SPACE, 10, 33, 24, 1, 4).anchorY, "the start wraps around the range");
    }

    @Test
    void theSearchGoesUpFromTheStartAndWraps() {
        // Open at y 20 to 30: from a start of y 15, y 15 to 31 meet it through the shell or cover; 32 and 33 fit.
        UndergroundFit.BlockSource band = rock(at -> at[1] >= 20 && at[1] <= 30, at -> false);
        assertEquals(32, UndergroundFit.find(band, SPACE, 10, 33, 5, 1, 4).anchorY);
        // Open at y 30 to 40: only heights whose cover ends below 30 fit, so from y 25 it wraps to y 10.
        UndergroundFit.BlockSource high = rock(at -> at[1] >= 30 && at[1] <= 40, at -> false);
        assertEquals(10, UndergroundFit.find(high, SPACE, 10, 33, 15, 1, 4).anchorY);
    }

    @Test
    void theShellAndCoverMustHold() {
        // A single open block 1 beside the structure space, at every height: the shell meets it.
        UndergroundFit.BlockSource beside = rock(at -> at[0] == -1 && at[2] == 4, at -> false);
        UndergroundFit.Result r = UndergroundFit.find(beside, SPACE, 10, 33, 0, 1, 4);
        assertEquals(RejectionReason.CAVE, r.reason);
        assertTrue(r.detail.startsWith("y 10: -1 "), r.detail);
        assertTrue(UndergroundFit.find(beside, SPACE, 10, 33, 0, 0, 4).fits(), "with no shell it fits");
        // One open block at y 21.
        UndergroundFit.BlockSource above = rock(at -> at[1] == 21 && at[0] == 3 && at[2] == 3, at -> false);
        assertEquals(23, UndergroundFit.find(above, SPACE, 10, 33, 0, 1, 4).anchorY, "its space, shell or cover meets y 21 from heights 10 to 22");
    }

    @Test
    void liquidAtTheStartHeightIsTheReason() {
        UndergroundFit.BlockSource lava = rock(at -> false, at -> at[0] == 8 && at[2] == 8);
        UndergroundFit.Result r = UndergroundFit.find(lava, SPACE, 10, 20, 3, 1, 4);
        assertEquals(RejectionReason.LIQUID, r.reason);
        assertTrue(r.detail.startsWith("y 13: 8 "), r.detail);
        assertTrue(r.detail.endsWith("is lava"), r.detail);
        // An open block read before the lava: the reason is still liquid, and the detail names the lava.
        UndergroundFit.BlockSource both = rock(at -> at[0] == 0 && at[2] == 0, at -> at[0] == 8 && at[2] == 8);
        UndergroundFit.Result r2 = UndergroundFit.find(both, SPACE, 10, 20, 3, 1, 4);
        assertEquals(RejectionReason.LIQUID, r2.reason);
        assertTrue(r2.detail.startsWith("y 13: 8 ") && r2.detail.endsWith("is lava"), r2.detail);
    }

    @Test
    void fallingGroundHoldsOnlyOnSolidGround() {
        UndergroundFit.BlockSource gravelOnAir = (x, y, z) -> {
            if (x == 4 && z == 4 && y == 30) {
                return ChunkSummary.Kind.FALLING;
            }
            if (x == 4 && z == 4 && y == 29) {
                return ChunkSummary.Kind.OPEN;
            }
            return y > 64 ? ChunkSummary.Kind.OPEN : ChunkSummary.Kind.SOLID;
        };
        assertFalse(UndergroundFit.holds(gravelOnAir, 4, 30, 4));
        UndergroundFit.BlockSource gravelOnStone = (x, y, z) -> x == 4 && z == 4 && y == 30 ? ChunkSummary.Kind.FALLING
                : y > 64 ? ChunkSummary.Kind.OPEN : ChunkSummary.Kind.SOLID;
        assertTrue(UndergroundFit.holds(gravelOnStone, 4, 30, 4));
        assertTrue(UndergroundFit.find(gravelOnStone, SPACE, 25, 30, 0, 1, 4).fits());
    }

    @Test
    void theShellMayLieInTheBedrockLayers() {
        // Range from y 5, shell 1: the shell's lowest layer is y 4, which holds when it is solid (bedrock is solid ground).
        assertEquals(5, UndergroundFit.find(solid(), SPACE, 5, 20, 0, 1, 4).anchorY);
        UndergroundFit.Result belowTheWorld = UndergroundFit.find(solid(), SPACE, 5, 5, 0, 6, 4);
        assertEquals(RejectionReason.CAVE, belowTheWorld.reason, "a shell below y 0 never holds");
    }

    @Test
    void anEmptyRangeIsInvalid() {
        assertEquals(RejectionReason.INVALID, UndergroundFit.find(solid(), SPACE, 20, 10, 0, 1, 4).reason);
        assertNull(UndergroundFit.find(solid(), SPACE, 10, 10, 7, 1, 4).reason);
    }

    @Test
    void theGuardedBoxesGrowByShellAndCover() {
        assertEquals(Box.between(-1, 9, -1, 16, 21, 16), UndergroundFit.guarded(SPACE, 10, 1, 4).get(0));
        assertEquals(33, UndergroundFit.anchorRange(10, 40, 8)[1], "an 8 high template's anchor stays at y 33 or lower in y 10 to 40");
    }
}
