package com.mahghuuuls.structureabstractions.integration.recurrentcomplex;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import org.junit.jupiter.api.Test;

import com.mahghuuuls.structureabstractions.geometry.Box;

/**
 * The Recurrent Complex envelope: the structure's box widened sideways by how far its cloud
 * transformers can write, over the full height. The reach follows the cloud's arithmetic: the
 * strength starts at 1 and drops by value / distance per step (side factor 1, the largest), with
 * value at least 1 minus the randomization; a block is written while the strength stays above 0,
 * so at most ceil(distance / lowest value) - 1 blocks, and one more is taken to spare rounding.
 */
class RecurrentComplexEnvelopeTest {

    @Test
    void theDefaultFoundationAndAirReachFiveBlocks() {
        // Foundation: distance 4, randomization 6: 4 / 0.94 = 4.26, so at most 4 blocks; 5 taken.
        assertEquals(5, RecurrentComplexEnvelope.cloudReach(4, 6));
        // Air: distance 4, randomization 10: 4 / 0.9 = 4.44.
        assertEquals(5, RecurrentComplexEnvelope.cloudReach(4, 10));
        // The largest randomization among the shipped structures, 11.26: 4 / 0.8874 = 4.51.
        assertEquals(5, RecurrentComplexEnvelope.cloudReach(4, 11.256830215454102));
        // No randomization: 4 / 1 = 4, the 4th step reaches 0, so at most 3 blocks; 4 taken.
        assertEquals(4, RecurrentComplexEnvelope.cloudReach(4, 0));
        // A small custom distance from a shipped structure: 1.42 / 0.894 = 1.59.
        assertEquals(2, RecurrentComplexEnvelope.cloudReach(1.4207650423049927, 10.601092338562012));
        // A larger custom distance: 12 / 0.8 = 15.
        assertEquals(15, RecurrentComplexEnvelope.cloudReach(12, 20));
    }

    @Test
    void aCloudWhoseStrengthCanFailToDropGetsTheUnknownReach() {
        assertEquals(RecurrentComplexEnvelope.UNKNOWN_REACH, RecurrentComplexEnvelope.cloudReach(4, 100));
        assertEquals(RecurrentComplexEnvelope.UNKNOWN_REACH, RecurrentComplexEnvelope.cloudReach(4, 150));
        assertEquals(16, RecurrentComplexEnvelope.UNKNOWN_REACH);
    }

    @Test
    void populationCellsStartEightBlocksIntoAChunk() {
        assertEquals(88, RecurrentComplexEnvelope.cellStart(100));
        assertEquals(88, RecurrentComplexEnvelope.cellStart(88));
        assertEquals(72, RecurrentComplexEnvelope.cellStart(87));
        assertEquals(-6008, RecurrentComplexEnvelope.cellStart(-6005));
        assertEquals(-8, RecurrentComplexEnvelope.cellStart(-1));
    }

    @Test
    void theWholeCellsAndAtLeastTheReachAndTheAirPassOverTheFullHeight() {
        // Box x 100..120, z 200..210, reach 5 + 2: x cells 88..135 are wider than 93..127; z 193..217 is wider than the cells 200..215.
        assertEquals(Box.between(88, 0, 193, 135, 255, 217), RecurrentComplexEnvelope.of(100, 200, 120, 210, 5));
        // No reach: 2 for the air pass, the cells wider on every side but the north.
        assertEquals(Box.between(88, 0, 198, 135, 255, 215), RecurrentComplexEnvelope.of(100, 200, 120, 210, 0));
        // West of 0: the cell of -6005 starts at -6008; 7 blocks reach further west.
        assertEquals(Box.between(-6012, 0, 584, -5988, 255, 615), RecurrentComplexEnvelope.of(-6005, 595, -5995, 604, 5));
    }

    @Test
    void aTreesAreaIsItsBoxWidenedByTheReachAndTheAirPassWithoutCells() {
        // A 6 by 7 tree at x -379..-374, z 696..702 with reach 5: 7 blocks on every side, not the cells -392..-361, 696..711.
        assertEquals(Box.between(-386, 0, 689, -367, 255, 709), RecurrentComplexEnvelope.small(-379, 696, -374, 702, 5));
        assertEquals(Box.between(-381, 0, 694, -372, 255, 704), RecurrentComplexEnvelope.small(-379, 696, -374, 702, 0));
    }

    @Test
    void keysNameTheStructureAndItsCorner() {
        assertEquals("DesertHut@100,64,-200", RecurrentComplexEnvelope.key("DesertHut", 100, 64, -200));
        assertEquals("my_hut_a@1,2,3", RecurrentComplexEnvelope.key("my hut;a", 1, 2, 3));
        assertNotEquals(RecurrentComplexEnvelope.key("A", 1, 2, 3), RecurrentComplexEnvelope.key("A", 1, 3, 2));
        assertNotEquals(RecurrentComplexEnvelope.key("A", 1, 2, 3), RecurrentComplexEnvelope.key("B", 1, 2, 3));
    }
}
