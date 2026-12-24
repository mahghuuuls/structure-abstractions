package com.mahghuuuls.structureabstractions.integration.netherbackport;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import org.junit.jupiter.api.Test;

import com.mahghuuuls.structureabstractions.geometry.Box;

class NetherBackportEnvelopeTest {

    @Test
    void aBastionTakesTheBoxOfItsPiecesAndTheSpaceOfItsLava() {
        assertEquals(Box.between(-108, 23, 192, 8, 81, 308), NetherBackportEnvelope.bastion(-100, 25, 200, 0, 79, 300));
        assertEquals(Box.between(-8, 0, -8, 9, 255, 9), NetherBackportEnvelope.bastion(0, 1, 0, 1, 254, 1));
        Box small = NetherBackportEnvelope.bastion(-100, 25, 200, 0, 79, 300);
        assertEquals("bastion@-7,31 " + small, NetherBackportEnvelope.bastionKey(-7, 31, small));
        assertNotEquals(NetherBackportEnvelope.bastionKey(-7, 31, small), NetherBackportEnvelope.bastionKey(-7, 31, NetherBackportEnvelope.bastion(-100, 25, 200, 1, 79, 300)),
                "another layout in the same chunk is another bastion");
    }

    @Test
    void aPortalTakesEightBlocksEachWayAndStaysInTheWorld() {
        assertEquals(Box.between(92, 49, -58, 108, 58, -42), NetherBackportEnvelope.portal(100, 50, -50));
        assertEquals(Box.between(-8, 0, -8, 8, 8, 8), NetherBackportEnvelope.portal(0, 0, 0));
        assertEquals("portal@100,50,-50", NetherBackportEnvelope.portalKey(100, 50, -50));
    }
}
