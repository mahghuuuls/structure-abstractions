package com.mahghuuuls.structureabstractions.integration.dungeons2;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import com.mahghuuuls.structureabstractions.geometry.Box;

/**
 * The expected boxes are worked out by hand from the verified 2.1.0 build: the rooms' box with
 * the entrance room, widened by 6 blocks sideways and by one block up and down.
 */
class DungeonsEnvelopeTest {

    @Test
    void roomsAndEntranceWidenedSixSidewaysAndOneUpAndDown() {
        // Rooms x 100..160, y 30..50, z 200..260; the entrance room on the surface north of them.
        Box rooms = Box.between(100, 30, 200, 160, 50, 260);
        Box entrance = Box.between(120, 70, 190, 128, 76, 198);
        // Together: x 100..160, y 30..76, z 190..260.
        assertEquals(Box.between(94, 29, 184, 166, 77, 266), DungeonsEnvelope.of(rooms, entrance));
    }

    @Test
    void aDoorwayAtAnyOuterWallStaysInside() {
        Box rooms = Box.between(0, 10, 0, 40, 40, 40);
        Box entrance = Box.between(10, 60, 10, 16, 66, 16);
        Box envelope = DungeonsEnvelope.of(rooms, entrance);
        // A door one block outside an outer wall, 5 blocks cleared outward from it at floor + 1 and + 2, and one more block for a liquid that reacts.
        assertTrue(envelope.contains(Box.between(41, 11, 20, 46, 12, 21)));
        assertTrue(envelope.contains(Box.between(-6, 11, 20, -1, 12, 21)));
        assertTrue(envelope.contains(Box.between(20, 11, -6, 21, 12, -1)));
        assertTrue(envelope.contains(Box.between(20, 11, 41, 21, 12, 46)));
        assertEquals(Box.between(-6, 9, -6, 46, 67, 46), envelope);
    }

    /**
     * Plans and writes recorded in the isolated runs: the rooms' bounds Dungeons2 logged for the
     * dungeon, its entrance room from the recorded approach, and the box of the writes the world
     * reported while it was built.
     */
    @Test
    void recordedPlansGiveEnvelopesAroundTheObservedWrites() {
        Box rooms = Box.between(-464, 12, 577, -415, 56, 623);
        Box entrance = Box.between(-451, 64, 594, -443, 70, 602);
        Box envelope = DungeonsEnvelope.of(rooms, entrance);
        assertEquals(Box.between(-470, 11, 571, -409, 71, 629), envelope);
        assertTrue(envelope.contains(Box.between(-464, 12, 577, -415, 70, 623)));

        rooms = Box.between(-208, 11, 576, -156, 55, 622);
        entrance = Box.between(-196, 63, 596, -188, 74, 604);
        envelope = DungeonsEnvelope.of(rooms, entrance);
        assertEquals(Box.between(-214, 10, 570, -150, 75, 628), envelope);
        // This dungeon wrote 3 blocks east of its rooms' box.
        assertTrue(envelope.contains(Box.between(-208, 10, 576, -153, 74, 622)));
    }

    @Test
    void theApproachWidensTheEntranceRoomSidewaysAndLiesInTheEnvelope() {
        Box rooms = Box.between(0, 10, 0, 40, 40, 40);
        Box entrance = Box.between(0, 64, 0, 6, 69, 6);
        assertEquals(Box.between(-2, 64, -2, 8, 69, 8), DungeonsEnvelope.approach(entrance));
        assertTrue(DungeonsEnvelope.of(rooms, entrance).contains(DungeonsEnvelope.approach(entrance)));
    }

    @Test
    void theKeyNamesTheSiteAndTheEntranceRoom() {
        Box entrance = Box.between(-451, 64, 594, -443, 70, 602);
        assertEquals("site@-440,64,600;entrance@-451,64,594", DungeonsEnvelope.key(-440, 64, 600, entrance));
        assertNotEquals(DungeonsEnvelope.key(-440, 64, 600, entrance), DungeonsEnvelope.key(-440, 64, 600, entrance.offset(1, 0, 0)),
                "a site planned again with another entrance gets its own key");
    }
}
