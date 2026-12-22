package com.mahghuuuls.structureabstractions.ledger;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.mahghuuuls.structureabstractions.geometry.Box;
import com.mahghuuuls.structureabstractions.geometry.Rotation;
import com.mahghuuuls.structureabstractions.geometry.VolumeSet;

import net.minecraft.util.ResourceLocation;

class VanillaMarginTest {

    private static final ResourceLocation RUIN = new ResourceLocation("test:ruin");
    private static final SpacingRule NO_SPACING = SpacingRule.of(0, null, Collections.<String>emptySet());

    /** A 9 by 4 by 9 structure at x 0 to 8, y 60 to 63, z 0 to 8, with an optional entrance route. */
    private static Candidate body(Box... routes) {
        return new Candidate(RUIN, RUIN, 0, 0, 60, 0, Rotation.NONE, VolumeSet.of(Box.ofSize(0, 60, 0, 9, 4, 9)), VolumeSet.empty(),
                new ArrayList<>(Arrays.asList(routes)), VolumeSet.empty(), NO_SPACING, false);
    }

    /** The index of the piece the rule names, or -1 for none. */
    private static int near(Candidate c, Box... pieces) {
        List<Box> list = Arrays.asList(pieces);
        Box hit = PlacementLedger.nearVanilla(PlacementLedger.vanillaSpace(c), list, b -> b);
        return hit == null ? -1 : list.indexOf(hit);
    }

    @Test
    void piecesAreKeptFourColumnsAwayAtTheHeightsTheyUse() {
        assertEquals(0, near(body(), Box.between(12, 60, 0, 20, 70, 8)), "three empty columns: refused");
        assertEquals(-1, near(body(), Box.between(13, 60, 0, 20, 70, 8)), "four empty columns: allowed");
        assertEquals(0, near(body(), Box.between(0, 55, -7, 8, 60, -4)), "three empty columns to the north, one shared height");
        assertEquals(0, near(body(), Box.between(2, 61, 2, 4, 62, 4)), "inside the structure");
    }

    @Test
    void theMarginDoesNotGrowUpOrDown() {
        assertEquals(-1, near(body(), Box.between(0, 10, 0, 8, 20, 8)), "a deep piece right below");
        assertEquals(-1, near(body(), Box.between(0, 64, 0, 8, 70, 8)), "a piece right above");
        assertEquals(-1, near(body(), Box.between(10, 10, 0, 20, 59, 8)), "a piece below and to the side");
    }

    @Test
    void aPieceThatCountsAtEveryHeightIsKeptAwayAtEveryHeight() {
        assertEquals(0, near(body(), Box.between(12, 0, 0, 20, 255, 8)));
        assertEquals(-1, near(body(), Box.between(13, 0, 0, 20, 255, 8)));
    }

    @Test
    void entranceRoutesAreKeptClearToo() {
        Candidate withRoute = body(Box.between(9, 60, 4, 20, 61, 4));
        assertEquals(0, near(withRoute, Box.between(24, 60, 0, 30, 70, 8)), "three empty columns from the route's end");
        assertEquals(-1, near(body(), Box.between(24, 60, 0, 30, 70, 8)));
    }

    @Test
    void theFirstPieceTooCloseIsNamed() {
        assertEquals(1, near(body(), Box.between(100, 0, 100, 110, 255, 110), Box.between(12, 0, 0, 20, 255, 8),
                Box.between(-10, 60, 0, -5, 70, 8)));
        assertEquals(-1, near(body()));
    }

    @Test
    void theSearchAreaIsTheCandidateWidenedByTheMargin() {
        assertEquals(Box.between(-4, 60, -4, 24, 63, 12), PlacementLedger.vanillaArea(PlacementLedger.vanillaSpace(body(Box.between(9, 60, 4, 20, 61, 4)))));
    }
}
