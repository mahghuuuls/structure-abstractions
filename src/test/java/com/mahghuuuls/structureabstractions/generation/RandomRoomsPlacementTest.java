package com.mahghuuuls.structureabstractions.generation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashSet;
import java.util.Set;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import com.mahghuuuls.structureabstractions.api.RejectionReason;
import com.mahghuuuls.structureabstractions.api.RoomSet;
import com.mahghuuuls.structureabstractions.definition.RoomFiles;
import com.mahghuuuls.structureabstractions.definition.StructureType;
import com.mahghuuuls.structureabstractions.definition.Template;
import com.mahghuuuls.structureabstractions.diagnostics.GenerationStats;
import com.mahghuuuls.structureabstractions.geometry.Box;
import com.mahghuuuls.structureabstractions.geometry.Rotation;
import com.mahghuuuls.structureabstractions.ledger.LedgerTestAccess;
import com.mahghuuuls.structureabstractions.ledger.Placement;

import net.minecraft.init.Blocks;
import net.minecraft.init.Bootstrap;

/** Random rooms at a spot in solid rock: which rooms a seed gives, what is recorded, the way in and what is refused. */
class RandomRoomsPlacementTest {

    private final RoomFiles rooms = new RoomFiles();
    private final CandidatePlanner planner = new CandidatePlanner(new GenerationStats(), new PlannedPlacementTest().log, null, null, null, null, null, null);

    @BeforeAll
    static void bootstrap() {
        Bootstrap.register();
    }

    private CandidatePlanner.Outcome place(WaySearchTest.Rock land, StructureType type, Long seed) {
        return planner.evaluateTest(land, LedgerTestAccess.ledgerForRequests(0), type, 100, 100, Rotation.NONE, Purpose.test(false, seed));
    }

    private static StructureType enabled(StructureType type) {
        assertTrue(type.enabled(), type.disabledReasons().toString());
        return type;
    }

    @Test
    void aSeedGivesTheSameRoomsAndEachIsRecorded() {
        StructureType type = enabled(rooms.start(RoomFiles.spec(RoomFiles.set())));
        Set<String> lists = new HashSet<>();
        for (long seed = 1; seed <= 12; seed++) {
            Placement p = place(new WaySearchTest.Rock(), type, seed).placement;
            assertNotNull(p, "seed " + seed);
            assertEquals(p.assembly().toString(), place(new WaySearchTest.Rock(), type, seed).placement.assembly().toString());
            lists.add(p.assembly().toString());
            assertTrue(p.assembly().pieces().size() >= 6 && p.assembly().pieces().size() <= 15);
            // The rock between two rooms stays rock: each room holds its own box.
            assertTrue(p.structureSpace().boxes().size() >= p.assembly().pieces().size(), p.structureSpace().toString());
            // Another start of the server makes the same structure from the saved list, whatever the set says then.
            StructureType changed = enabled(rooms.start(RoomFiles.spec(RoomFiles.set().rooms(2, 4))));
            assertNotEquals(p.assembly().toString(), place(new WaySearchTest.Rock(), changed, seed).placement.assembly().toString());
            Template again = new PlacedTemplates(rooms.registry(RoomFiles.spec(RoomFiles.set().rooms(2, 4)))).same(p);
            assertNotNull(again);
            assertEquals(p.templateIdentity(), again.identity());
        }
        assertEquals(12, lists.size());
    }

    @Test
    void theSpotGivesASeedWhenNoneIsNamed() {
        StructureType type = enabled(rooms.start(RoomFiles.spec(RoomFiles.set())));
        String here = place(new WaySearchTest.Rock(), type, null).placement.assembly().toString();
        assertEquals(here, place(new WaySearchTest.Rock(), type, null).placement.assembly().toString());
        assertNotEquals(here, planner.evaluateTest(new WaySearchTest.Rock(), LedgerTestAccess.ledgerForRequests(0), type, 300, 100, Rotation.NONE).placement.assembly().toString());
    }

    @Test
    void theWayInStartsAtTheStartRoomAndTouchesNoOther() {
        StructureType type = enabled(rooms.start(RoomFiles.spec(RoomFiles.set()).cavePath(32)));
        int ways = 0;
        for (long seed = 1; seed <= 12; seed++) {
            WaySearchTest.Rock land = new WaySearchTest.Rock().fill(70, 8, 80, 72, 63, 180, Blocks.AIR);
            CandidatePlanner.Outcome outcome = place(land, type, seed);
            if (outcome.placement == null) {
                assertEquals(RejectionReason.NO_WAY_IN, outcome.reason, outcome.detail);
                continue;
            }
            ways++;
            Placement p = outcome.placement;
            assertEquals("1/w", p.way().door());
            for (Box dug : p.work().dug()) {
                for (Box room : p.structureSpace().boxes()) {
                    assertFalse(room.intersects(dug), "seed " + seed + ": " + dug + " runs through " + room);
                }
            }
        }
        assertTrue(ways > 0);
    }

    @Test
    void whatCannotBeDoneSaysWhy() {
        // Eight rooms in nine places: most seeds find no order.
        StructureType tight = enabled(rooms.start(RoomFiles.spec(RoomSet.builder(RoomFiles.id("start")).room(RoomFiles.id("corner"), 1, 4, 4)
                .room(RoomFiles.id("treasure"), 1, 3, 3).size(21, 5))));
        int none = 0;
        for (long seed = 0; seed < 20; seed++) {
            CandidatePlanner.Outcome outcome = place(new WaySearchTest.Rock(), tight, seed);
            assertEquals(tight.rooms().template(seed) == null, outcome.reason == RejectionReason.NO_LAYOUT, outcome.detail);
            none += outcome.reason == RejectionReason.NO_LAYOUT ? 1 : 0;
        }
        assertTrue(none > 0 && none < 20);
        StructureType normal = enabled(rooms.start(com.mahghuuuls.structureabstractions.api.StructureTypeSpec.builder().template(RoomFiles.id("start")).underground(10, 60).onMarker("loot", c -> { })));
        assertEquals("structure type test:maze has no random rooms, so a seed changes nothing", place(new WaySearchTest.Rock(), normal, 5L).notAttempted);
    }
}
