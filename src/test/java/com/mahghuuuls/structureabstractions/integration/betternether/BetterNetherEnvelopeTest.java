package com.mahghuuuls.structureabstractions.integration.betternether;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

import com.mahghuuuls.structureabstractions.geometry.Box;

class BetterNetherEnvelopeTest {

    @Test
    void aCityTakesEveryBlockItsChunksWriteAndEightMoreAtAllHeights() {
        // Chunks -3 to 4 write the blocks -40 to 87, chunks 10 to 12 the blocks 168 to 215.
        assertEquals(Box.between(-48, 0, 160, 95, 255, 223), BetterNetherEnvelope.city(-3, 10, 4, 12));
        assertEquals("city@-3,12", BetterNetherEnvelope.cityKey(-3, 12));
    }

    @Test
    void aSmallBuildingTakesNineBlocksEachWayAndStaysInTheWorld() {
        assertEquals(Box.between(91, 45, -59, 109, 67, -41), BetterNetherEnvelope.building(100, 50, -50));
        assertEquals(Box.between(-9, 0, -9, 9, 20, 9), BetterNetherEnvelope.building(0, 3, 0));
        assertEquals(Box.between(-9, 245, -9, 9, 255, 9), BetterNetherEnvelope.building(0, 250, 0));
        assertEquals("building@100,50,-50", BetterNetherEnvelope.buildingKey(100, 50, -50));
    }
}
