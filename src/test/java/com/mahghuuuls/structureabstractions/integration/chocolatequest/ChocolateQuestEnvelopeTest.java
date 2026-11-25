package com.mahghuuuls.structureabstractions.integration.chocolatequest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.Arrays;
import java.util.Collections;
import org.junit.jupiter.api.Test;

import com.mahghuuuls.structureabstractions.geometry.Box;

/**
 * The expected boxes are worked out by hand from the verified 2.8.0B build: the union of the
 * parts' areas (block parts by their box, a plateau widened by its wall size, a cover by its
 * area), rounded out to whole chunks and widened by 4 blocks for a replaced block's own
 * removal, over the world's full height.
 */
class ChocolateQuestEnvelopeTest {

    @Test
    void blockPartsAloneGiveTheirUnionInWholeChunks() {
        // Union x 100..150, z 190..240: chunks x 96..159, z 176..255; 4 more.
        Box env = ChocolateQuestEnvelope.of(Arrays.asList(ChocolateQuestEnvelope.blocks(100, 200, 130, 240),
                ChocolateQuestEnvelope.blocks(120, 190, 150, 210)));
        assertEquals(Box.between(92, 0, 172, 163, 255, 259), env);
    }

    @Test
    void aPlateauReachesItsWallSizeFurther() {
        // Plateau x 100..130, z 196..236 with wall size 8: x 92..138, z 188..244; chunks x 80..143, z 176..255; 4 more.
        // Without the wall size: chunks x 96..143, z 192..239, so both sides would differ.
        Box env = ChocolateQuestEnvelope.of(Arrays.asList(ChocolateQuestEnvelope.blocks(100, 196, 130, 236),
                ChocolateQuestEnvelope.plateau(100, 196, 130, 236, 8)));
        assertEquals(Box.between(76, 0, 172, 147, 255, 259), env);
    }

    @Test
    void aCoverAddsItsArea() {
        // Union x -20..10, z 0..30: chunks x -32..15, z 0..31; 4 more.
        Box env = ChocolateQuestEnvelope.of(Arrays.asList(ChocolateQuestEnvelope.blocks(0, 0, 10, 10),
                ChocolateQuestEnvelope.cover(-20, 5, 4, 30)));
        assertEquals(Box.between(-36, 0, -4, 19, 255, 35), env);
    }

    @Test
    void noAreaGivesNoEnvelope() {
        assertNull(ChocolateQuestEnvelope.of(Collections.<int[]>emptyList()));
    }

    @Test
    void theWallBandIsTheChunkRowAcrossTheWorld() {
        // Distance 500: chunk row z -500, blocks z -8000..-7985; 4 more on each side, as far as a piece's own envelope.
        assertEquals(Box.between(-30_000_000, 0, -8004, 29_999_999, 255, -7981), ChocolateQuestEnvelope.wallBand(500));
        assertEquals(Box.between(-30_000_000, 0, -20, 29_999_999, 255, 3), ChocolateQuestEnvelope.wallBand(1));
    }

    @Test
    void theWallBandCoversEveryPiecesEnvelopeOnZ() {
        // A piece at chunk x 3 of row -500: blocks x 56..71, z inside -8000..-7985.
        Box piece = ChocolateQuestEnvelope.of(Arrays.asList(ChocolateQuestEnvelope.blocks(56, -7996, 71, -7989)));
        Box band = ChocolateQuestEnvelope.wallBand(500);
        assertEquals(band.minZ(), piece.minZ());
        assertEquals(band.maxZ(), piece.maxZ());
    }

    @Test
    void theObservedGrassToDirtFits() {
        // A traced test run: a CQR Island with its parts from z 1597 turned grass to dirt at z 1585, in the same chunk (z 1584..1599).
        Box env = ChocolateQuestEnvelope.of(Arrays.asList(ChocolateQuestEnvelope.blocks(-3470, 1597, -3411, 1650)));
        assertEquals(1580, env.minZ());
    }

    @Test
    void keysNameTheStructureAndItsPosition() {
        assertEquals("Wall_in_the_North@-152,140,-7992", ChocolateQuestEnvelope.key("Wall in the North", -152, 140, -7992));
        assertEquals("classic_castle@10,64,-20", ChocolateQuestEnvelope.key("classic_castle", 10, 64, -20));
        assertNotEquals(ChocolateQuestEnvelope.key("a", 1, 2, 3), ChocolateQuestEnvelope.key("a", 1, 3, 2));
        assertEquals("wall_band@500", ChocolateQuestEnvelope.wallKey(500));
    }
}
