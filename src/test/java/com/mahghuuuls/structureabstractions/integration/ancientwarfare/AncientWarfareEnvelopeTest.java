package com.mahghuuuls.structureabstractions.integration.ancientwarfare;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import com.mahghuuuls.structureabstractions.geometry.Box;

/**
 * The expected boxes are worked out by hand from the verified 2.9.20 build: a structure's box
 * widened by the 10-block tree clearing, joined with the areas the decoration of every chunk
 * under its border writes into (the chunk's first block to 31 on), a town's exterior handled the
 * same way with its own border, each widened by one 8-block water spread, over the world's full
 * height.
 */
class AncientWarfareEnvelopeTest {

    private static final Box BOX = Box.between(100, 64, 200, 114, 74, 210);

    @Test
    void aSmallBorderCoversTheTreeClearingAndTheDecoratedChunks() {
        // Tree clearing and spread: x 82..132, z 182..228. Border x 97..117 is in chunks 6 and 7: x 96..143, spread 88..151;
        // z 197..213 in chunks 12 and 13: z 192..239, spread 184..247.
        assertEquals(Box.between(82, 0, 182, 151, 255, 247), AncientWarfareEnvelope.structure(BOX, 3));
    }

    @Test
    void aWideBorderReachesMoreChunks() {
        // Border x 86..128 is in chunks 5 to 8: x 80..159, spread 72..167; z 186..224 in chunks 11 to 14: z 176..255, spread 168..263.
        assertEquals(Box.between(72, 0, 168, 167, 255, 263), AncientWarfareEnvelope.structure(BOX, 14));
    }

    @Test
    void withoutABorderNothingIsDecorated() {
        assertEquals(Box.between(82, 0, 182, 132, 255, 228), AncientWarfareEnvelope.structure(BOX, 0));
    }

    /**
     * A structure placed in the isolated runs (EmpireBarn facing north at -1208, 1112, border 10,
     * from the first probe): its template box, and the box of the writes the world reported.
     */
    @Test
    void aRecordedPlacementFitsAroundItsObservedWrites() {
        Box envelope = AncientWarfareEnvelope.structure(Box.between(-1219, 69, 1096, -1198, 81, 1112), 10);
        assertTrue(envelope.contains(Box.between(-1231, 1, 1074, -1171, 81, 1148)));
    }

    @Test
    void aTownCoversItsBorderTreeClearingAndDecoratedChunks() {
        Box exterior = Box.between(0, 60, 0, 95, 90, 79);
        assertEquals(12, AncientWarfareEnvelope.townBorder(exterior));
        // Border, clearing and spread: x -30..125, z -30..109. Border x -12..107 is in chunks -1 to 6: x -16..127, spread -24..135;
        // z -12..91 in chunks -1 to 5: z -16..111, spread -24..119.
        assertEquals(Box.between(-30, 0, -30, 135, 255, 119), AncientWarfareEnvelope.town(exterior));
        assertEquals(20, AncientWarfareEnvelope.townBorder(Box.between(0, 60, 0, 299, 90, 99)));
    }

    @Test
    void aTownLongerInZTakesItsBorderFromThatSide() {
        Box exterior = Box.between(0, 60, 0, 79, 90, 143);
        assertEquals(18, AncientWarfareEnvelope.townBorder(exterior));
        // Border, clearing and spread: x -36..115, z -36..179. Border x -18..97 is in chunks -2 to 6: x -32..127, spread -40..135;
        // z -18..161 in chunks -2 to 10: z -32..191, spread -40..199.
        assertEquals(Box.between(-40, 0, -40, 135, 255, 199), AncientWarfareEnvelope.town(exterior));
    }

    @Test
    void keysNameTheTemplateAndPositionOrTheTownCenter() {
        assertEquals("small_house@103,65,-40", AncientWarfareEnvelope.structureKey("small_house", 103, 65, -40));
        assertNotEquals(AncientWarfareEnvelope.structureKey("small_house", 103, 65, -40), AncientWarfareEnvelope.structureKey("small_house", 103, 66, -40));
        assertEquals("town@48,-16", AncientWarfareEnvelope.townKey(48, -16));
    }
}
