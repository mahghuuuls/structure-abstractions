package com.mahghuuuls.structureabstractions.integration.natura;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.minecraft.util.math.BlockPos;
import org.junit.jupiter.api.Test;

import com.mahghuuuls.structureabstractions.geometry.Box;
import com.mahghuuuls.structureabstractions.integration.AdapterHookAccess;

class RedwoodReachTest {

    @Test
    void aTreeIsAskedAboutWithEveryColumnItsBranchesReachAtAllHeights() {
        assertEquals(Box.between(78, 0, -62, 122, 255, -18), RedwoodReach.of(100, -40));
    }

    /** Without a world every question fails and turns the adapter off, so one that is still on asked nothing. */
    @Test
    void aTreeFromASaplingIsNeverAskedAbout() {
        try {
            AdapterHookAccess.activate(NaturaAdapter.ID);
            assertFalse(NaturaHooks.cancelRedwood(null, new BlockPos(1, 64, 1), true));
            assertTrue(NaturaHooks.active());
            assertFalse(NaturaHooks.cancelRedwood(null, new BlockPos(1, 64, 1), false));
            assertFalse(NaturaHooks.active());
        } finally {
            AdapterHookAccess.clear();
        }
    }

    @Test
    void eachTrunkHasItsOwnName() {
        assertEquals("redwood@100,-40", RedwoodReach.key(100, -40));
        assertNotEquals(RedwoodReach.key(1, 23), RedwoodReach.key(12, 3));
    }
}
