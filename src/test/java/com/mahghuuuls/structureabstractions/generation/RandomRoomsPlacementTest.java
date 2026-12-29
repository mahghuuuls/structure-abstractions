package com.mahghuuuls.structureabstractions.generation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import com.mahghuuuls.structureabstractions.api.RejectionReason;
import com.mahghuuuls.structureabstractions.api.RequiredChunks;
import com.mahghuuuls.structureabstractions.api.RoomSet;
import com.mahghuuuls.structureabstractions.api.StructureTypeSpec;
import com.mahghuuuls.structureabstractions.definition.RoomFiles;
import com.mahghuuuls.structureabstractions.definition.StructureType;
import com.mahghuuuls.structureabstractions.definition.Template;
import com.mahghuuuls.structureabstractions.diagnostics.GenerationStats;
import com.mahghuuuls.structureabstractions.geometry.Box;
import com.mahghuuuls.structureabstractions.geometry.Rotation;
import com.mahghuuuls.structureabstractions.ledger.LedgerTestAccess;
import com.mahghuuuls.structureabstractions.ledger.Placement;
import com.mahghuuuls.structureabstractions.ledger.PlacementLedger;

import net.minecraft.init.Blocks;
import net.minecraft.init.Bootstrap;

/** Random rooms at a spot in solid rock: which rooms a seed gives, what is recorded, the way in and what is refused. */
class RandomRoomsPlacementTest {

    private final RoomFiles rooms = new RoomFiles();
    private final CandidatePlanner planner = new CandidatePlanner(new GenerationStats(), new PlannedPlacementTest().log, null, null, null, null, null, null, new ServerRunRules(null, null, null));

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
            assertTrue(p.assembly().pieces().get(0).openDoors().contains("w"), "its door is opened");
            assertTrue(p.assembly().pieces().stream().skip(1).noneMatch(q -> q.openDoors().contains("w") && q.template().equals(RoomFiles.id("start"))));
            for (Box dug : p.work().dug()) {
                for (Box room : p.structureSpace().boxes()) {
                    assertFalse(room.intersects(dug), "seed " + seed + ": " + dug + " runs through " + room);
                }
            }
        }
        assertTrue(ways > 0);
    }

    @Test
    void theWorldPlansRoomsByTheSeedOfTheirChunkInAnyOrder() {
        StructureType type = enabled(rooms.start(RoomFiles.spec(RoomFiles.set()).chance(0.3).spacing(0)));
        Map<String, String> first = explore(type, new int[] {0, 1, 2, 3, 4, 5, 6, 7, 8, 9});
        Map<String, String> back = explore(type, new int[] {9, 8, 7, 6, 5, 4, 3, 2, 1, 0});
        int both = 0;
        for (Map.Entry<String, String> e : first.entrySet()) {
            if (back.containsKey(e.getKey())) {
                both++;
                assertEquals(e.getValue(), back.get(e.getKey()));
            }
        }
        assertTrue(both > 1, first + " and " + back);
        assertEquals(first.size(), new HashSet<>(first.values()).size(), "every place has rooms of its own");
    }

    /** The rooms of what is placed along a row of areas, by the anchor. */
    private static Map<String, String> explore(StructureType type, int[] order) {
        CandidatePlanner planner = new CandidatePlanner(new GenerationStats(), new PlannedPlacementTest().log, null, null, null, null, null, null, new ServerRunRules(null, null, null));
        PlacementLedger ledger = LedgerTestAccess.ledgerForRequests(0);
        Map<String, String> found = new HashMap<>();
        for (int x : order) {
            for (CandidatePlanner.Outcome o : planner.decideIn(new PlannedPlacementTest.World().terrain(), ledger, x, 0, Collections.singletonList(type))) {
                if (o.placement != null) {
                    found.put(o.placement.anchorX() + " " + o.placement.anchorZ(), o.placement.assembly().toString());
                }
            }
        }
        return found;
    }

    @Test
    void aSpotWithoutAnArrangementIsCountedOnceWithItsReason() {
        StructureType tight = enabled(rooms.start(RoomFiles.spec(RoomSet.builder(RoomFiles.id("start")).room(RoomFiles.id("corner"), 1, 4, 4)
                .room(RoomFiles.id("treasure"), 1, 3, 3).size(21, 5)).chance(1).spacing(0)));
        GenerationStats stats = new GenerationStats();
        CandidatePlanner planner = new CandidatePlanner(stats, new PlannedPlacementTest().log, null, null, null, null, null, null, new ServerRunRules(null, null, null));
        PlacementLedger ledger = LedgerTestAccess.ledgerForRequests(0);
        int none = 0;
        for (int round = 0; round < 2; round++) {
            for (int x = 0; x < 12; x++) {
                for (CandidatePlanner.Outcome o : planner.decideIn(new PlannedPlacementTest.World().terrain(), ledger, x, 0, Collections.singletonList(tight))) {
                    none += o.reason == RejectionReason.NO_LAYOUT ? 1 : 0;
                }
            }
        }
        // One answer for every chunk would count none of them, or each one that has no candidate.
        assertEquals(counted(tight), none);
        assertTrue(none > 3 && none < 12, "" + none);
        assertEquals((long) none, stats.rejections(RejectionReason.NO_LAYOUT));
    }

    /** What planning leaves out early is only what it would have left out later, and what stays is the same candidate. */
    @Test
    void candidatesThatAreFarOrRankLowerAreLeftOutAndTheOthersStayTheSame() {
        StructureType type = enabled(rooms.start(RoomFiles.spec(RoomFiles.set()).chance(0.7).spacing(0)));
        Terrain land = new PlannedPlacementTest.World().terrain();
        Box columns = Box.between(60, 0, 70, 75, 0, 85);
        CandidatePlanner.Drawn below = null;
        int[] seen = new int[4];
        Set<Boolean> turned = new HashSet<>();
        for (int x = 0; x < 9; x++) {
            for (int z = 0; z < 9; z++) {
                CandidatePlanner.Drawn all = CandidatePlanner.Drawn.of(land, type, x, z);
                CandidatePlanner.Drawn near = CandidatePlanner.Drawn.of(land, type, x, z, null, columns);
                CandidatePlanner.Drawn above = below == null ? all : CandidatePlanner.Drawn.of(land, type, x, z, below, null);
                boolean isNear = all != null && all.spot.extent.sharesColumnsWith(columns);
                boolean isAbove = all != null && (below == null || all.outranks(below));
                assertSameCandidate(isNear ? all : null, near);
                assertSameCandidate(isAbove ? all : null, above);
                if (all != null) {
                    seen[isNear ? 0 : 1]++;
                    seen[isAbove ? 2 : 3]++;
                    if (isNear) {
                        turned.add(all.choice.template.extent().sizeX() != all.spot.extent.sizeX());
                    }
                    below = below == null ? all : below;
                }
            }
        }
        assertTrue(seen[0] > 5 && seen[1] > 5 && seen[2] > 5 && seen[3] > 5 && turned.size() == 2, java.util.Arrays.toString(seen) + turned);
    }

    /** The columns that a way can lie in and the space to the next structure reach past the rooms, and count too. */
    @Test
    void whatLiesAroundTheRoomsIsNotForgotten() {
        everyCandidateIsDecidedWhereItsColumnsBegin(enabled(rooms.start(RoomFiles.spec(RoomFiles.set()).cavePath(32).chance(1).spacing(0))));

        StructureType apart = enabled(rooms.start(RoomFiles.spec(RoomFiles.set()).chance(0.3).spacing(40)));
        Set<String> found = explore(apart, new int[] {0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16, 17, 18, 19}).keySet();
        assertEquals(found, explore(apart, new int[] {19, 18, 17, 16, 15, 14, 13, 12, 11, 10, 9, 8, 7, 6, 5, 4, 3, 2, 1, 0}).keySet());
        assertTrue(found.size() > 1, found.toString());
    }

    /** A way begins at the edge of the file, also when the file has nothing there; that column lies outside the extent. */
    @Test
    void aWayFromAnEmptyEdgeOfTheStartRoomIsNotForgotten() {
        rooms.openWest = true;
        rooms.room("start", 8, 5, 7, "n 4 1", "e 3 1", "s 4 1", "w 3 1 way_in");
        rooms.openWest = false;
        // At 47 the farthest column of a way lies in a chunk of its own.
        for (int longest : new int[] {32, 47}) {
            StructureType type = enabled(rooms.start(RoomFiles.spec(RoomFiles.set().rooms(2, 2)).cavePath(longest).chance(1).spacing(0)));
            assertEquals(1, type.emptyEdge());
            everyCandidateIsDecidedWhereItsColumnsBegin(type);
            everyCandidateIsDecidedWhereItsColumnsBegin(enabled(rooms.start(StructureTypeSpec.builder().template(RoomFiles.id("start")).underground(10, 60)
                    .cavePath(longest).chance(1).spacing(0).onMarker("loot", loot -> { }))));
        }
    }

    private void everyCandidateIsDecidedWhereItsColumnsBegin(StructureType way) {
        Terrain land = new PlannedPlacementTest.World().terrain();
        PlacementLedger ledger = LedgerTestAccess.ledgerForRequests(0);
        int onlyAround = 0;
        for (int area : new int[] {4, 12, 8, 20, 28, 36, 44, 52, 60}) {
            planner.decideIn(new PlannedPlacementTest.World().terrain(), ledger, area, 4, Collections.singletonList(way));
            Box columns = Box.between(Box.populationAreaMin(area), 0, Box.populationAreaMin(4), Box.populationAreaMin(area) + 15, 0, Box.populationAreaMin(4) + 15);
            for (int x = area - 10; x <= area + 6; x++) {
                for (int z = -6; z <= 10; z++) {
                    CandidatePlanner.Drawn d = CandidatePlanner.Drawn.of(land, way, x, z);
                    if (d != null && d.decidingColumns.sharesColumnsWith(columns)) {
                        assertTrue(ledger.decided().decided(way.id(), x, z), "chunk " + x + " " + z + " at area " + area);
                        onlyAround += d.spot.extent.sharesColumnsWith(columns) ? 0 : 1;
                    }
                }
            }
        }
        assertTrue(onlyAround > 5, "" + onlyAround);
    }

    private static void assertSameCandidate(CandidatePlanner.Drawn expected, CandidatePlanner.Drawn found) {
        assertEquals(expected == null, found == null);
        if (expected != null) {
            assertEquals(expected.roll, found.roll);
            assertEquals(expected.choice.template.assembly().toString(), found.choice.template.assembly().toString());
            assertEquals(expected.choice.rotation, found.choice.rotation);
            assertEquals(expected.choice.heightStart, found.choice.heightStart);
            assertEquals(expected.spot.extent, found.spot.extent);
            assertEquals(expected.decidingColumns, found.decidingColumns);
        }
    }

    /** In how many of the 12 chunks the rooms have no arrangement, each asked alone. */
    private static int counted(StructureType type) {
        int none = 0;
        for (int x = 0; x < 12; x++) {
            Terrain land = new PlannedPlacementTest.World().terrain();
            boolean without = CandidatePlanner.Drawn.withoutLayout(land, type, x, 0);
            assertEquals(without, CandidatePlanner.Drawn.of(land, type, x, 0) == null, "chunk " + x);
            none += without ? 1 : 0;
        }
        return none;
    }

    /** A mod asks for random rooms at a spot: the rooms come from the world's seed and the spot, and all pieces count as the structure. */
    @Test
    void aRequestGetsRoomsOfItsOwnSpot() {
        StructureType type = enabled(rooms.start(RoomFiles.spec(RoomFiles.set())));
        Set<String> lists = new HashSet<>();
        for (int x = 100; x < 1300; x += 200) {
            PlacementLedger ledger = LedgerTestAccess.ledgerForRequests(0);
            RequestedLand unseen = CandidatePlannerTest.land(Collections.<Long>emptySet(), null);
            CandidatePlanner.Outcome o = planner.evaluateRequest(new WaySearchTest.Rock(), unseen, ledger, type, x, 100, Rotation.CLOCKWISE_90, "a" + x);
            assertNotNull(o.placement, o.reason + " " + o.detail);
            Placement p = o.placement;
            assertTrue(p.assembly().pieces().size() >= 6);
            Box all = p.structureSpace().bounds();
            assertEquals(new net.minecraft.util.math.BlockPos(all.maxX(), all.maxY(), all.maxZ()), p.request().highestCorner(), "over all pieces");
            assertEquals(x, all.minX());
            assertEquals(100, all.minZ());
            Template template = o.template;
            assertEquals(template.sizeZ(), all.sizeX(), "turned by a quarter");
            assertEquals(template.sizeX(), all.sizeZ());
            for (com.mahghuuuls.structureabstractions.definition.Assembly.Piece piece : p.assembly().pieces()) {
                assertTrue(piece.x() < template.sizeX() && piece.y() < template.sizeY() && piece.z() < template.sizeZ());
            }
            CandidatePlanner.Outcome again = planner.evaluateRequest(new WaySearchTest.Rock(), unseen, LedgerTestAccess.ledgerForRequests(0), type, x, 100, Rotation.CLOCKWISE_90, "b");
            assertEquals(p.assembly().toString(), again.placement.assembly().toString(), "the name of the request does not matter");
            lists.add(p.assembly().toString());
            // A player saw the chunk of its far corner only.
            Long corner = CandidatePlannerTest.FakeTerrain.key(all.maxX() >> 4, all.maxZ() >> 4);
            RequestedLand seen = CandidatePlannerTest.land(Collections.singleton(corner), null);
            assertEquals(RejectionReason.VISITED, planner.evaluateRequest(new WaySearchTest.Rock(), seen, LedgerTestAccess.ledgerForRequests(0), type, x, 100, Rotation.CLOCKWISE_90, "c").reason);
        }
        assertEquals(6, lists.size());
        StructureType tight = enabled(rooms.start(RoomFiles.spec(RoomSet.builder(RoomFiles.id("start")).room(RoomFiles.id("corner"), 1, 4, 4)
                .room(RoomFiles.id("treasure"), 1, 3, 3).size(21, 5))));
        int none = 0;
        for (int x = 100; x < 4100; x += 200) {
            CandidatePlanner.Outcome o = planner.evaluateRequest(new WaySearchTest.Rock(), CandidatePlannerTest.land(Collections.<Long>emptySet(), null),
                    LedgerTestAccess.ledgerForRequests(0), tight, x, 100, Rotation.NONE, "a");
            assertTrue(o.placement != null || o.reason == RejectionReason.NO_LAYOUT, o.detail);
            none += o.placement == null ? 1 : 0;
        }
        assertTrue(none > 0 && none < 20, "" + none);
    }

    /** Another mod's block fails now and then: it costs the spots of its own type only. */
    @Test
    void roomsThatFailCostNoOtherTypeItsPlace() {
        RoomFiles.Brittle block = new RoomFiles.Brittle();
        block.whole = true;
        rooms.walls = block.getDefaultState();
        StructureType brittle = enabled(rooms.start(RoomFiles.spec(RoomFiles.set()).chance(1).spacing(0)));
        rooms.walls = null;
        block.whole = false;
        StructureType sound = enabled(rooms.registry(RoomFiles.spec(RoomFiles.set()).chance(0.3).spacing(0), new net.minecraft.util.ResourceLocation("test:sound")).get(new net.minecraft.util.ResourceLocation("test:sound")));
        GenerationStats stats = new GenerationStats();
        CandidatePlanner planner = new CandidatePlanner(stats, new PlannedPlacementTest().log, null, null, null, null, null, null, new ServerRunRules(null, null, null));
        PlacementLedger ledger = LedgerTestAccess.ledgerForRequests(0);
        int placed = 0;
        long failed = 0;
        for (int round = 0; round < 2; round++) {
            for (int x = 0; x < 10; x++) {
                for (CandidatePlanner.Outcome o : planner.decideIn(new PlannedPlacementTest.World().terrain(), ledger, x, 0, java.util.Arrays.asList(brittle, sound))) {
                    placed += o.placement != null && o.placement.structureType().equals(sound.id()) ? 1 : 0;
                }
            }
            assertTrue(round == 0 || failed == stats.rejections(RejectionReason.INVALID), "each failed spot is decided once");
            failed = stats.rejections(RejectionReason.INVALID);
        }
        assertTrue(failed > 10, "" + failed);
        assertTrue(placed > 0);
    }

    /** The largest structure counts, since the rooms of a spot are not known before it is drawn. */
    @Test
    void theNeededChunksAreThoseOfTheLargestStructure() {
        StructureType type = enabled(rooms.start(RoomFiles.spec(RoomFiles.set().size(64, 0))));
        for (Rotation turn : Rotation.values()) {
            RequiredChunks needed = NeededChunks.of(type, 100, 100, turn);
            assertTrue(needed.minChunkX() <= 100 - 1 >> 4 && needed.maxChunkX() >= 100 + 64 >> 4 && needed.maxChunkZ() >= 100 + 64 >> 4, needed.toString());
        }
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
