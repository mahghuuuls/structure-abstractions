package com.mahghuuuls.structureabstractions.integration.castle;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import com.mahghuuuls.structureabstractions.geometry.Box;

/**
 * The expected boxes are worked out by hand from the verified 2.2p1 build: nodes 6 blocks apart,
 * layers 5 blocks apart, every node writing 3 blocks around its center and up to 4 above its
 * floor, roofs one block further sideways, the foundation down through its thickness, and room
 * for a liquid or a chain of plants that reacts: 3 blocks sideways, one above and below.
 */
class CastleEnvelopeTest {

    @Test
    void aSmallCastleCoversItsNodesRoofsAndFoundation() {
        // Nodes x 100..130, z 200..230; roofs reach 4 more, reactions 3: x 93..137, z 193..237.
        // Foundation down 15 from 70, reaction 1: y 54. Three layers: top floor 80, roof 4 above, reaction 1: y 85.
        assertEquals(Box.between(93, 54, 193, 137, 85, 237), CastleEnvelope.of(100, 70, 200, 6, 6, 3, 16));
    }

    @Test
    void aLargeCastleGrowsWithItsNodesAndLayers() {
        // Nodes x -50..-8, z -20..16; x -57..-1, z -27..23. Foundation down 11 from 64, reaction 1: y 52. Top floor 84: y 89.
        assertEquals(Box.between(-57, 52, -27, -1, 89, 23), CastleEnvelope.of(-50, 64, -20, 8, 7, 5, 12));
    }

    @Test
    void theFoundationThicknessSetsTheBottom() {
        assertEquals(69, CastleEnvelope.of(100, 70, 200, 6, 6, 3, 1).minY());
        assertEquals(40, CastleEnvelope.of(100, 70, 200, 6, 6, 3, 30).minY());
    }

    @Test
    void everyWriteOfTheBuildLiesInsideWithRoomForReactions() {
        int bx = 100;
        int maxY = 70;
        int bz = 200;
        int w = 7;
        int h = 6;
        int layers = 4;
        int thickness = 16;
        Box env = CastleEnvelope.of(bx, maxY, bz, w, h, layers, thickness);
        int minX = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE;
        int minZ = Integer.MAX_VALUE;
        int maxZ = Integer.MIN_VALUE;
        int top = Integer.MIN_VALUE;
        for (int i = 0; i < w; i++) {
            for (int j = 0; j < h; j++) {
                for (int k = 0; k < layers; k++) {
                    // Any node can carry a roof: towers get one on every layer, the roof layer on top.
                    int reach = 4;
                    minX = Math.min(minX, bx + 6 * i - reach);
                    maxX = Math.max(maxX, bx + 6 * i + reach);
                    minZ = Math.min(minZ, bz + 6 * j - reach);
                    maxZ = Math.max(maxZ, bz + 6 * j + reach);
                    top = Math.max(top, maxY + 5 * k + 4);
                }
            }
        }
        // The foundation: x from bx-3 over the measured width 6w+1, z from bz-3 over 6h+1, from maxY down thickness-1.
        int foundationBottom = maxY - (thickness - 1);
        assertTrue(bx - 3 >= minX && bx - 3 + 6 * w <= maxX && bz - 3 >= minZ && bz - 3 + 6 * h <= maxZ);
        assertEquals(Box.between(minX - 3, foundationBottom - 1, minZ - 3, maxX + 3, top + 1, maxZ + 3), env);
    }

    @Test
    void theObservedPlantChainFits() {
        // A floor, not the pinned value: the exact boxes above pin the 3 blocks the owner chose.
        // A traced test run: a castle 7 by 7 nodes from -978, 586 wrote sideways from x -982 to -938 and z 582 to 626
        // (roofs included), and breaking plants wrote at z 580, 2 blocks beyond it. Heights do not matter here.
        Box env = CastleEnvelope.of(-978, 73, 586, 7, 7, 8, 16);
        assertTrue(env.minZ() <= 580 && env.minX() <= -982 - 2 && env.maxX() >= -938 + 2 && env.maxZ() >= 626 + 2);
    }

    @Test
    void theEntranceIsTheDoorwayInTheOuterWall() {
        assertEquals(Box.between(97, 71, 211, 97, 73, 213), CastleEnvelope.entrance(100, 70, 200, 0, 2, CastleEnvelope.Side.WEST));
        assertEquals(Box.between(133, 71, 217, 133, 73, 219), CastleEnvelope.entrance(100, 70, 200, 5, 3, CastleEnvelope.Side.EAST));
        assertEquals(Box.between(111, 71, 197, 113, 73, 197), CastleEnvelope.entrance(100, 70, 200, 2, 0, CastleEnvelope.Side.NORTH));
        assertEquals(Box.between(117, 71, 233, 119, 73, 233), CastleEnvelope.entrance(100, 70, 200, 3, 5, CastleEnvelope.Side.SOUTH));
    }

    @Test
    void keysNameTheChunk() {
        assertEquals("castle@-3,12", CastleEnvelope.key(-3, 12));
        assertNotEquals(CastleEnvelope.key(3, 12), CastleEnvelope.key(12, 3));
    }
}
