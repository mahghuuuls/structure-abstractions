package com.mahghuuuls.structureabstractions.integration.rexs;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.Test;

import com.mahghuuuls.structureabstractions.geometry.Box;

/**
 * The expected boxes are worked out by hand from vanilla's template turn and from Rex's own
 * foundation steps in the verified 2.5.0 build: a 7 wide (x), 5 high, 3 deep (z) template at
 * 100, 64, 200.
 */
class RexsEnvelopeTest {

    @Test
    void unturned() {
        assertEquals(Box.between(100, 54, 200, 106, 68, 202), RexsEnvelope.of(100, 64, 200, 7, 5, 3, 0));
    }

    @Test
    void halfTurn() {
        assertEquals(Box.between(94, 54, 198, 100, 68, 200), RexsEnvelope.of(100, 64, 200, 7, 5, 3, 2));
    }

    @Test
    void quarterTurnsCoverTheTemplateAndRexsOwnFoundationWalk() {
        // Clockwise: template x 98..100, z 200..206; Rex's foundation walk x 94..100, z 200..202.
        assertEquals(Box.between(94, 54, 200, 100, 68, 206), RexsEnvelope.of(100, 64, 200, 7, 5, 3, 1));
        // Counterclockwise: template x 100..102, z 194..200; foundation walk x 100..106, z 198..200.
        assertEquals(Box.between(100, 54, 194, 106, 68, 200), RexsEnvelope.of(100, 64, 200, 7, 5, 3, 3));
    }

    @Test
    void oneBlockTemplate() {
        assertEquals(Box.between(5, -10, 5, 5, 0, 5), RexsEnvelope.of(5, 0, 5, 1, 1, 1, 0));
    }

    @Test
    void anEmptyTemplateHasNoEnvelope() {
        assertNull(RexsEnvelope.of(100, 64, 200, 0, 0, 0, 0));
        assertNull(RexsEnvelope.of(100, 64, 200, 7, 0, 3, 1));
        assertNull(RexsEnvelope.of(100, 64, 200, 0, 5, 3, 2));
        assertNull(RexsEnvelope.of(100, 64, 200, 7, 5, 0, 3));
    }
}
