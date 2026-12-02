package com.mahghuuuls.structureabstractions.ledger;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Collections;

import org.junit.jupiter.api.Test;

import com.mahghuuuls.structureabstractions.geometry.Box;
import com.mahghuuuls.structureabstractions.geometry.VolumeSet;

class SpacingRuleTest {

    private static final SpacingRule EIGHT = SpacingRule.of(8, null, Collections.<String>emptySet());
    private static final SpacingRule TWELVE = SpacingRule.of(12, null, Collections.<String>emptySet());
    private static final SpacingRule HALLS = SpacingRule.of(8, "halls", Collections.singleton("crypts"));
    private static final SpacingRule CRYPTS = SpacingRule.of(8, "crypts", Collections.singleton("halls"));

    private static VolumeSet at(int x, int y, int z) {
        return VolumeSet.of(Box.ofSize(x, y, z, 10, 4, 10));
    }

    @Test
    void exactlyTheClearanceApartIsNotTooClose() {
        // The first box ends at x 9; the second starts at x 18: 8 empty columns between them.
        assertFalse(EIGHT.tooClose(at(0, 60, 0), EIGHT, at(18, 60, 0)));
        assertTrue(EIGHT.tooClose(at(0, 60, 0), EIGHT, at(17, 60, 0)));
    }

    @Test
    void theLargerClearanceApplies() {
        assertTrue(EIGHT.tooClose(at(0, 60, 0), TWELVE, at(18, 60, 0)));
        assertTrue(TWELVE.tooClose(at(0, 60, 0), EIGHT, at(18, 60, 0)));
        assertFalse(EIGHT.tooClose(at(0, 60, 0), TWELVE, at(22, 60, 0)));
    }

    @Test
    void heightPlaysNoPart() {
        assertTrue(EIGHT.tooClose(at(0, 60, 0), EIGHT, at(17, 10, 0)));
        assertTrue(EIGHT.tooClose(at(0, 60, 0), EIGHT, at(0, 10, 0)), "stacked without an exception is too close");
    }

    @Test
    void groupsThatShareColumnsMayStackButNotStandSideBySide() {
        assertFalse(HALLS.tooClose(at(0, 60, 0), CRYPTS, at(3, 10, 3)), "over common columns");
        assertTrue(HALLS.tooClose(at(0, 60, 0), CRYPTS, at(12, 10, 0)), "side by side the clearance still applies");
        assertTrue(HALLS.tooClose(at(0, 60, 0), HALLS, at(3, 10, 3)), "the halls group does not share with itself");
    }
}
