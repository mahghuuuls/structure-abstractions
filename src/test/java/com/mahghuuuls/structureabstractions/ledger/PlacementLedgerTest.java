package com.mahghuuuls.structureabstractions.ledger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.mahghuuuls.structureabstractions.api.RejectionReason;
import com.mahghuuuls.structureabstractions.geometry.Box;
import com.mahghuuuls.structureabstractions.geometry.Rotation;
import com.mahghuuuls.structureabstractions.geometry.VolumeSet;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.ResourceLocation;

class PlacementLedgerTest {

    private static final ResourceLocation RUIN = new ResourceLocation("test:ruin");
    /** No clearance and no group, for tests of rules other than spacing. */
    private static final SpacingRule NO_SPACING = SpacingRule.of(0, null, Collections.<String>emptySet());

    private long nextId = 1;
    private int changes;

    private PlacementLedger.IdSource ids() {
        return new PlacementLedger.IdSource() {
            @Override
            public long next() {
                return nextId++;
            }

            @Override
            public void keepAbove(long usedId) {
                nextId = Math.max(nextId, usedId + 1);
            }
        };
    }

    private PlacementLedger ledger() {
        return new PlacementLedger(0, ids(), () -> changes++);
    }

    private static Candidate ruinAt(int x, int z) {
        Box body = Box.ofSize(x, 60, z, 9, 8, 9);
        return new Candidate(RUIN, RUIN, 0, x, 60, z, Rotation.CLOCKWISE_90, VolumeSet.of(body),
                VolumeSet.of(Box.ofSize(x, 65, z, 9, 3, 9)), Collections.singletonList(Box.ofSize(x + 4, 65, z, 1, 2, 3)),
                VolumeSet.of(Box.ofSize(x + 4, 64, z, 1, 1, 3)), NO_SPACING, false);
    }

    @Test
    void reservesAndRecordsInOneStep() {
        PlacementLedger ledger = ledger();
        ReserveResult result = ledger.reserve(ruinAt(0, 0));
        assertTrue(result.reserved());
        Placement p = result.placement();
        assertEquals(1, p.id());
        assertEquals(PlacementState.APPROVED, p.state());
        assertEquals(p, ledger.get(1));
        assertEquals(1, changes);
        assertEquals(Collections.singletonList(p), ledger.ofType(RUIN));
    }

    @Test
    void testPlacementsHoldSpaceAndAreMarked() {
        PlacementLedger ledger = ledger();
        Candidate normal = ruinAt(0, 0);
        Candidate test = new Candidate(normal.type, normal.template, 0, 0, 60, 0, normal.rotation, normal.structureSpace,
                normal.terrainChangeSpace, normal.accessRoutes, normal.accessSupport, NO_SPACING, true);
        Placement t = ledger.reserve(test).placement();
        assertTrue(t.test());
        assertEquals(RejectionReason.RESERVED, ledger.reserve(ruinAt(2, 2)).reason(), "a test placement holds its space");
        assertEquals(1, ledger.all().size(), "the refused candidate is not recorded");
    }

    @Test
    void unfinishedAmongCountsOnlyApprovedAndUnderConstruction() {
        PlacementLedger ledger = ledger();
        Placement a = ledger.reserve(ruinAt(0, 0)).placement();
        Placement b = ledger.reserve(ruinAt(100, 0)).placement();
        Placement c = ledger.reserve(ruinAt(200, 0)).placement();
        Placement d = ledger.reserve(ruinAt(300, 0)).placement();
        ledger.setState(b, PlacementState.UNDER_CONSTRUCTION, "");
        ledger.setState(c, PlacementState.COMPLETED, "");
        ledger.setState(d, PlacementState.SUSPENDED, "test");
        assertEquals(2, ledger.unfinishedAmong(java.util.Arrays.asList(a.id(), b.id(), c.id(), d.id(), 999L)), "a and b; 999 is unknown");
        assertEquals(0, ledger.unfinishedAmong(java.util.Arrays.asList(c.id(), d.id())));
    }

    @Test
    void overlappingCandidatesAreRefusedAndNothingIsRecorded() {
        PlacementLedger ledger = ledger();
        ledger.reserve(ruinAt(0, 0));
        ReserveResult second = ledger.reserve(ruinAt(5, 5));
        assertFalse(second.reserved());
        assertEquals(RejectionReason.RESERVED, second.reason());
        assertEquals(1, ledger.all().size());
        assertTrue(ledger.reserve(ruinAt(9, 0)).reserved(), "touching but not overlapping is allowed here");
    }

    @Test
    void protectedEntranceSpaceCountsBothWays() {
        // A ruin whose entrance approach (x 4, y 65..66, z -3..-1) lies outside its body (z 0..8).
        Candidate withApproach = new Candidate(RUIN, RUIN, 0, 0, 60, 0, Rotation.NONE, VolumeSet.of(Box.ofSize(0, 60, 0, 9, 8, 9)),
                VolumeSet.empty(), Collections.singletonList(Box.between(4, 65, -3, 4, 66, -1)),
                VolumeSet.of(Box.between(4, 64, -3, 4, 64, -1)), NO_SPACING, false);
        Candidate inApproach = new Candidate(RUIN, RUIN, 0, 4, 66, -2, Rotation.NONE, VolumeSet.of(Box.between(4, 66, -2, 4, 66, -2)),
                VolumeSet.empty(), new ArrayList<Box>(), VolumeSet.empty(), NO_SPACING, false);

        PlacementLedger first = ledger();
        first.reserve(withApproach);
        assertEquals(RejectionReason.ACCESS, first.reserve(inApproach).reason(), "a structure may not stand in a recorded entrance route");

        PlacementLedger second = ledger();
        second.reserve(inApproach);
        assertEquals(RejectionReason.ACCESS, second.reserve(withApproach).reason(), "an entrance route may not run through a recorded structure");
    }

    @Test
    void releasedPlacementsFreeTheirSpace() {
        PlacementLedger ledger = ledger();
        Placement first = ledger.reserve(ruinAt(0, 0)).placement();
        ledger.setState(first, PlacementState.SUSPENDED, "world changed");
        ledger.release(first);
        assertTrue(ledger.reserve(ruinAt(2, 2)).reserved());
        assertEquals("released by an operator", first.stateReason());
    }

    @Test
    void lookupByPositionUsesEverySpace() {
        PlacementLedger ledger = ledger();
        Placement p = ledger.reserve(ruinAt(1000, -1000)).placement();
        assertEquals(Collections.singletonList(p), ledger.at(1004, 61, -996));
        assertEquals(Collections.singletonList(p), ledger.at(1004, 64, -1000));
        assertTrue(ledger.at(1020, 61, -996).isEmpty());
    }

    @Test
    void placementsAcrossRegionBordersAreFound() {
        PlacementLedger ledger = ledger();
        ledger.reserve(ruinAt(508, 508));
        assertEquals(RejectionReason.RESERVED, ledger.reserve(ruinAt(512, 512)).reason());
    }

    @Test
    void wrongDimensionIsAProgrammingError() {
        Candidate nether = new Candidate(RUIN, RUIN, -1, 0, 60, 0, Rotation.NONE, VolumeSet.of(Box.ofSize(0, 60, 0, 1, 1, 1)),
                VolumeSet.empty(), new ArrayList<Box>(), VolumeSet.empty(), NO_SPACING, false);
        assertThrows(IllegalArgumentException.class, () -> ledger().reserve(nether));
    }

    @Test
    void savedDataRoundTrips() throws Exception {
        PlacementLedger ledger = ledger();
        Placement p = ledger.reserve(ruinAt(16, 32)).placement();
        ledger.setState(p, PlacementState.SUSPENDED, "world changed");
        ledger.reserve(new Candidate(new ResourceLocation("test:shrine"), new ResourceLocation("test:shrine_variant"), 0, 100, 60, 100,
                Rotation.NONE, VolumeSet.of(Box.ofSize(100, 60, 100, 2, 2, 2)), VolumeSet.empty(), new ArrayList<Box>(), VolumeSet.empty(), NO_SPACING, true));
        NBTTagCompound saved = LedgerCodec.write(ledger);

        PlacementLedger loaded = new PlacementLedger(0, ids(), () -> { });
        LedgerCodec.read(saved, loaded);
        assertEquals(2, loaded.all().size());
        Placement q = loaded.get(p.id());
        assertEquals(PlacementState.SUSPENDED, q.state());
        assertEquals("world changed", q.stateReason());
        assertEquals(Rotation.CLOCKWISE_90, q.libraryRotation());
        assertEquals(p.anchor(), q.anchor());
        assertEquals(p.structureSpace(), q.structureSpace());
        assertEquals(p.terrainChangeSpace(), q.terrainChangeSpace());
        assertEquals(p.accessRoutes(), q.accessRoutes());
        assertEquals(p.accessSupport(), q.accessSupport());
        assertTrue(loaded.get(2).test());
        assertFalse(q.test());
        assertEquals(new ResourceLocation("test:shrine"), loaded.get(2).structureType());
        assertEquals(new ResourceLocation("test:shrine_variant"), loaded.get(2).template());
        assertEquals(RUIN, q.structureType());
        assertEquals(0, q.dimension());
        assertEquals(RejectionReason.RESERVED, loaded.reserve(ruinAt(18, 34)).reason(), "restored placements still hold their space");
    }

    /** A 9 by 9 body, 4 high, at (x, y, z) with the given spacing rule and nothing else. */
    private static Candidate body(int x, int y, int z, SpacingRule rule) {
        return new Candidate(RUIN, RUIN, 0, x, y, z, Rotation.NONE, VolumeSet.of(Box.ofSize(x, y, z, 9, 4, 9)), VolumeSet.empty(),
                new ArrayList<Box>(), VolumeSet.empty(), rule, false);
    }

    private static SpacingRule clearance(int columns) {
        return SpacingRule.of(columns, null, Collections.<String>emptySet());
    }

    private static SpacingRule group(String name, String... sharesWith) {
        return SpacingRule.of(32, name, new java.util.LinkedHashSet<>(java.util.Arrays.asList(sharesWith)));
    }

    @Test
    void spacingCountsEmptyColumnsAtAnyHeight() {
        PlacementLedger ledger = ledger();
        assertTrue(ledger.reserve(body(0, 60, 0, clearance(32))).reserved());
        // The first body covers x 0..8; a body starting at x 40 leaves columns 9..39 empty: 31.
        assertEquals(RejectionReason.SPACING, ledger.reserve(body(40, 60, 0, clearance(32))).reason(), "31 empty columns");
        assertEquals(RejectionReason.SPACING, ledger.reserve(body(40, 200, 0, clearance(32))).reason(), "height does not matter");
        assertEquals(RejectionReason.SPACING, ledger.reserve(body(0, 20, 0, clearance(32))).reason(), "stacked in the same columns");
        assertTrue(ledger.reserve(body(41, 60, 0, clearance(32))).reserved(), "32 empty columns");
        assertEquals(2, ledger.all().size());
    }

    @Test
    void theLargerClearanceAppliesInEitherOrder() {
        PlacementLedger small = ledger();
        small.reserve(body(0, 60, 0, clearance(10)));
        assertEquals(RejectionReason.SPACING, small.reserve(body(29, 60, 0, clearance(40))).reason(), "20 columns, the newcomer asks 40");
        PlacementLedger large = ledger();
        large.reserve(body(0, 60, 0, clearance(40)));
        assertEquals(RejectionReason.SPACING, large.reserve(body(29, 60, 0, clearance(10))).reason(), "20 columns, the recorded one asks 40");
        PlacementLedger both = ledger();
        both.reserve(body(0, 60, 0, clearance(10)));
        assertTrue(both.reserve(body(29, 60, 0, clearance(10))).reserved());
    }

    @Test
    void aLargeClearanceIsFoundBeyondTheNewcomersOwnReach() {
        // The recorded body (x 440..448) and the newcomer (x 520..528) lie in different 512-block
        // index regions, so the recorded one is found only if the search reaches its clearance.
        PlacementLedger ledger = ledger();
        ledger.reserve(body(440, 60, 0, clearance(100)));
        assertEquals(RejectionReason.SPACING, ledger.reserve(body(520, 60, 0, clearance(0))).reason(), "71 columns away, 100 required");
        assertTrue(ledger.reserve(body(549, 60, 0, clearance(0))).reserved(), "100 columns away");
    }

    @Test
    void aSmallRecordedClearanceDoesNotLetALargeNewcomerIn() {
        PlacementLedger ledger = ledger();
        ledger.reserve(body(440, 60, 0, clearance(0)));
        assertEquals(RejectionReason.SPACING, ledger.reserve(body(520, 60, 0, clearance(100))).reason(), "the newcomer's 100 reaches back");
    }

    @Test
    void columnSharingNeedsBothSidesAndStillForbidsOverlap() {
        Candidate shrine = new Candidate(RUIN, RUIN, 0, 0, 64, 0, Rotation.NONE, VolumeSet.of(Box.ofSize(0, 64, 0, 5, 4, 5)), VolumeSet.empty(),
                new ArrayList<Box>(), VolumeSet.empty(), group("layers", "layers"), false);
        Candidate dungeon = new Candidate(RUIN, RUIN, 0, 0, 40, 0, Rotation.NONE, VolumeSet.of(Box.ofSize(0, 40, 0, 9, 10, 9)), VolumeSet.empty(),
                new ArrayList<Box>(), VolumeSet.empty(), group("layers", "layers"), false);
        PlacementLedger a = ledger();
        assertTrue(a.reserve(shrine).reserved());
        assertTrue(a.reserve(dungeon).reserved(), "shrine first, then dungeon in the same columns");
        PlacementLedger b = ledger();
        assertTrue(b.reserve(dungeon).reserved());
        assertTrue(b.reserve(shrine).reserved(), "dungeon first, then shrine");

        SpacingRule plain = group("plain");
        PlacementLedger c = ledger();
        c.reserve(body(0, 64, 0, plain));
        assertEquals(RejectionReason.SPACING, c.reserve(body(0, 40, 0, plain)).reason(), "no exception by default");
        PlacementLedger d = ledger();
        d.reserve(body(0, 64, 0, group("one", "two")));
        assertEquals(RejectionReason.SPACING, d.reserve(body(0, 40, 0, group("two"))).reason(), "only the recorded side allows sharing");
        PlacementLedger d2 = ledger();
        d2.reserve(body(0, 64, 0, group("two")));
        assertEquals(RejectionReason.SPACING, d2.reserve(body(0, 40, 0, group("one", "two"))).reason(), "only the newcomer allows sharing");
        PlacementLedger side = ledger();
        side.reserve(body(0, 64, 0, group("layers", "layers")));
        assertEquals(RejectionReason.SPACING, side.reserve(body(14, 64, 0, group("layers", "layers"))).reason(),
                "side by side, 5 columns apart: the exception covers only common columns");
        PlacementLedger partly = ledger();
        partly.reserve(body(0, 64, 0, group("layers", "layers")));
        assertTrue(partly.reserve(body(5, 40, 5, group("layers", "layers"))).reserved(), "partly over common columns, one below the other");
        PlacementLedger e = ledger();
        e.reserve(body(0, 64, 0, group("layers", "layers")));
        assertEquals(RejectionReason.RESERVED, e.reserve(body(0, 62, 0, group("layers", "layers"))).reason(), "sharing columns never allows overlap");
    }

    /** Reserves the two in one order and answers for the second; {@code early} asks the rules that hold at any height. */
    private RejectionReason second(Candidate first, Candidate then, boolean early) {
        PlacementLedger ledger = ledger();
        assertTrue(ledger.reserve(first).reserved());
        return early ? ledger.refusalAtAnyHeight(then) : ledger.reserve(then).reason();
    }

    /** Every way to ask for the pair must give this answer: both orders, before and at the height, and between two candidates. */
    private void assertPair(RejectionReason expected, Candidate a, Candidate b, String why) {
        for (boolean early : new boolean[] {false, true}) {
            assertEquals(expected, second(a, b, early), why + ", in this order, early " + early);
            assertEquals(expected, second(b, a, early), why + ", in the other order, early " + early);
        }
        assertEquals(expected, PlacementLedger.between(a, b), why);
        assertEquals(expected, PlacementLedger.between(b, a), why);
    }

    @Test
    void nothingStandsUnderASkyStructure() {
        AirSettings settings = new AirSettings(100, 200, 32);
        SpacingRule open = SpacingRule.of(0, "g", Collections.singleton("g"));
        for (SpacingRule rule : new SpacingRule[] {clearance(0), clearance(10), open}) {
            Candidate sky = body(0, 150, 0, rule).sky(settings);
            assertPair(RejectionReason.SPACING, sky, body(0, 64, 0, rule), "a building right below, " + rule);
            assertPair(RejectionReason.SPACING, sky, body(8, 64, 8, rule), "one common column, " + rule);
            assertPair(RejectionReason.SPACING, sky, body(4, 200, 4, rule).sky(settings), "another sky structure, " + rule);
        }
        Candidate sky = body(0, 150, 0, clearance(0)).sky(settings);
        assertPair(null, sky, body(9, 64, 0, clearance(0)), "side by side with spacing 0");
        assertPair(null, body(0, 150, 0, open).sky(settings), body(0, 20, 0, open).underground(1, 4), "underground, both groups allow it");
        assertPair(RejectionReason.SPACING, sky, body(0, 20, 0, clearance(0)).underground(1, 4), "underground without the exception");
        assertPair(RejectionReason.SPACING, body(0, 150, 0, open).sky(settings), body(0, 20, 0, SpacingRule.of(0, "g", Collections.<String>emptySet()))
                .underground(1, 4), "underground, only one side allows it");
        // Without a sky structure the exception holds as before.
        assertPair(null, body(0, 150, 0, open), body(0, 64, 0, open), "two on the ground that may share columns");
    }

    @Test
    void anIslandAndASkyStructureNeverShareColumns() {
        SpacingRule open = SpacingRule.of(0, "g", Collections.singleton("g"));
        for (SpacingRule rule : new SpacingRule[] {clearance(0), clearance(10), open}) {
            Candidate sky = body(0, 150, 0, rule).sky(new AirSettings(100, 200, 32));
            Candidate isle = body(4, 58, 4, rule);
            isle = isle.island(new IslandRecord(1, 255, new ResourceLocation("minecraft:stone"), 0, Box.ofSize(4, 0, 4, 8, 1, 8)));
            assertPair(RejectionReason.SPACING, sky, isle, "an island under a sky structure, " + rule);
        }
    }

    @Test
    void nothingStandsInTheFreeDistanceBelowAStructureThatHangs() {
        SpacingRule open = SpacingRule.of(0, "g", Collections.singleton("g"));
        Candidate nest = body(0, 60, 0, open).ceiling(new AirSettings(6, 120, 5));
        // Bodies are 4 high: from y 51 they end at y 54, right below the free blocks y 55 to 59.
        assertPair(null, nest, body(0, 51, 0, open).caveFloor(), "it ends below the free distance");
        assertAtItsHeight(nest, body(0, 52, 0, open).caveFloor(), "one block in the free distance");
        assertAtItsHeight(nest, body(8, 52, 8, open).caveFloor(), "in one column");
        assertPair(null, nest, body(9, 52, 0, open).caveFloor(), "beside it");
        assertAtItsHeight(body(0, 60, 0, open).ceiling(new AirSettings(6, 120, 6)), body(0, 51, 0, open).caveFloor(), "its own distance counts");
    }

    /** Refused for its spacing at this height, in both orders; another height could do. */
    private void assertAtItsHeight(Candidate a, Candidate b, String why) {
        assertEquals(RejectionReason.SPACING, second(a, b, false), why);
        assertEquals(RejectionReason.SPACING, second(b, a, false), why);
        assertNull(second(a, b, true), why);
        assertNull(second(b, a, true), why);
        assertEquals(RejectionReason.SPACING, PlacementLedger.between(a, b), why);
        assertEquals(RejectionReason.SPACING, PlacementLedger.between(b, a), why);
    }

    @Test
    void anExternalStructureAndASkyStructureNeverShareColumns() {
        Candidate sky = body(0, 150, 0, clearance(0)).sky(new AirSettings(100, 200, 32));
        Box town = Box.between(5, 60, 5, 30, 80, 30);
        PlacementLedger skyFirst = ledger();
        skyFirst.reserve(sky);
        assertEquals(ExternalStructureGate.Decision.CANCEL, skyFirst.decideExternal("aw2", "town", town, Collections.<Box>emptyList()).decision);
        PlacementLedger townFirst = ledger();
        assertEquals(ExternalStructureGate.Decision.PROCEED, townFirst.decideExternal("aw2", "town", town, Collections.<Box>emptyList()).decision);
        assertEquals(RejectionReason.EXTERNAL, townFirst.reserve(sky).reason());
        assertEquals(RejectionReason.EXTERNAL, townFirst.refusalAtAnyHeight(sky));
    }

    @Test
    void nothingStandsInTheRockAnUndergroundPlacementKeepsSolid() {
        // A crypt body at x 0..8, y 20..23, z 0..8, with a shell of 2 and a cover of 4: rock kept
        // solid at x and z -2..10, y 18..27.
        Candidate crypt = body(0, 20, 0, clearance(0)).inParts().underground(2, 4);
        PlacementLedger ledger = ledger();
        assertTrue(ledger.reserve(crypt).reserved());
        assertEquals(RejectionReason.RESERVED, ledger.reserve(body(10, 20, 0, clearance(0))).reason(), "in the shell beside it");
        assertEquals(RejectionReason.RESERVED, ledger.reserve(body(0, 26, 0, clearance(0))).reason(), "in the cover above it");
        assertEquals(RejectionReason.RESERVED, ledger.reserve(body(0, 15, 0, clearance(0))).reason(), "in the shell below it");
        assertEquals(RejectionReason.RESERVED, PlacementLedger.between(crypt, body(10, 20, 0, clearance(0))), "the same rule between two candidates");
        assertTrue(ledger.reserve(body(0, 28, 0, clearance(0))).reserved(), "just above the cover");
        assertTrue(ledger.reserve(body(11, 20, 0, clearance(0))).reserved(), "just past the shell");
        // An underground newcomer's shell may not take what is there either.
        PlacementLedger there = ledger();
        assertTrue(there.reserve(body(11, 20, 0, clearance(0))).reserved());
        assertEquals(RejectionReason.RESERVED, there.reserve(body(0, 20, 0, clearance(0)).inParts().underground(3, 4)).reason(),
                "a shell of 3 from x 0..8 reaches x 11");
        // The rock two underground placements keep solid may be the same rock.
        PlacementLedger two = ledger();
        assertTrue(two.reserve(crypt).reserved());
        assertTrue(two.reserve(body(11, 20, 0, clearance(0)).inParts().underground(2, 4)).reserved(), "shells over x 9 and 10 both");
        assertNull(PlacementLedger.between(crypt, body(11, 20, 0, clearance(0)).inParts().underground(2, 4)));
        // The index holds placements by 512-block regions: the rock is found across a border both ways.
        PlacementLedger border = ledger();
        assertTrue(border.reserve(body(500, 20, 0, clearance(0)).inParts().underground(8, 4)).reserved());
        assertEquals(RejectionReason.RESERVED, border.reserve(body(513, 20, 0, clearance(0))).reason(), "in a shell that crosses the border");
        PlacementLedger across = ledger();
        assertTrue(across.reserve(body(500, 20, 0, clearance(0))).reserved());
        assertEquals(RejectionReason.RESERVED, across.reserve(body(513, 20, 0, clearance(0)).inParts().underground(8, 4)).reason(),
                "its own shell crosses the border");
    }

    @Test
    void aFoundationDoesNotGrowIntoTheRockAnUndergroundPlacementKeepsSolid() {
        // A crypt body at y 20..23 with a shell of 2 and a cover of 4 keeps rock up to y 27; a hall
        // in parts stands over it at y 40.
        PlacementLedger ledger = ledger();
        Placement crypt = ledger.reserve(body(0, 20, 0, clearance(0)).inParts().underground(2, 4)).placement();
        Placement hall = ledger.reserve(body(0, 40, 0, clearance(0)).inParts()).placement();
        assertEquals("placement #" + crypt.id(), ledger.extendFoundation(hall, VolumeSet.of(Box.between(0, 27, 0, 0, 39, 0))),
                "a foundation column down into the cover");
        assertNull(ledger.extendFoundation(hall, VolumeSet.of(Box.between(0, 28, 0, 0, 39, 0))), "down to just above the cover");
        // A shell of 8 reaches past the index's 512-block region border.
        PlacementLedger border = ledger();
        Placement deep = border.reserve(body(500, 20, 0, clearance(0)).inParts().underground(8, 4)).placement();
        Placement over = border.reserve(body(509, 40, 0, clearance(0)).inParts()).placement();
        assertEquals("placement #" + deep.id(), border.extendFoundation(over, VolumeSet.of(Box.between(513, 25, 0, 513, 39, 0))),
                "found across the border");
    }

    @Test
    void aFoundationDoesNotGrowIntoAnotherPlacementsSpaceOrEntranceRoute() {
        // A ruin body at y 20..23 under a hall in parts at y 40..43, over the same columns.
        PlacementLedger ledger = ledger();
        Placement low = ledger.reserve(body(0, 20, 0, clearance(0))).placement();
        Placement hall = ledger.reserve(body(0, 40, 0, clearance(0)).inParts()).placement();
        assertEquals("placement #" + low.id(), ledger.extendFoundation(hall, VolumeSet.of(Box.between(0, 23, 0, 0, 39, 0))),
                "a foundation column down into the ruin's space");
        assertNull(ledger.extendFoundation(hall, VolumeSet.of(Box.between(0, 24, 0, 0, 39, 0))), "down to just above it");
        // A ruin whose entrance route (x 24, y 25..30, z -2..-1) lies outside its body, under a hall in parts.
        Candidate withRoute = new Candidate(RUIN, RUIN, 0, 20, 20, 0, Rotation.NONE, VolumeSet.of(Box.ofSize(20, 20, 0, 9, 4, 9)),
                VolumeSet.empty(), Collections.singletonList(Box.between(24, 25, -2, 24, 30, -1)), VolumeSet.empty(), clearance(0), false);
        Placement ruin = ledger.reserve(withRoute).placement();
        Placement over = ledger.reserve(body(20, 40, -9, clearance(0)).inParts()).placement();
        assertEquals("placement #" + ruin.id(), ledger.extendFoundation(over, VolumeSet.of(Box.between(24, 30, -1, 24, 39, -1))),
                "a foundation column down into the entrance route");
        assertNull(ledger.extendFoundation(over, VolumeSet.of(Box.between(24, 31, -1, 24, 39, -1))), "down to just above the route");
    }

    @Test
    void reasonsComeInOrderReservedAccessSpacing() {
        // A recorded ruin with an entrance route outside its body (x 4, y 65..66, z -3..-1).
        Candidate withApproach = new Candidate(RUIN, RUIN, 0, 0, 60, 0, Rotation.NONE, VolumeSet.of(Box.ofSize(0, 60, 0, 9, 8, 9)),
                VolumeSet.empty(), Collections.singletonList(Box.between(4, 65, -3, 4, 66, -1)),
                VolumeSet.of(Box.between(4, 64, -3, 4, 64, -1)), clearance(32), false);
        PlacementLedger ledger = ledger();
        ledger.reserve(withApproach);
        Candidate inRoute = new Candidate(RUIN, RUIN, 0, 4, 66, -2, Rotation.NONE, VolumeSet.of(Box.between(4, 66, -2, 4, 66, -2)),
                VolumeSet.empty(), new ArrayList<Box>(), VolumeSet.empty(), clearance(32), false);
        assertEquals(RejectionReason.ACCESS, ledger.reserve(inRoute).reason(), "access is reported before spacing");
        Candidate inBody = new Candidate(RUIN, RUIN, 0, 4, 66, -2, Rotation.NONE, VolumeSet.of(Box.between(4, 61, -2, 4, 66, 2)),
                VolumeSet.empty(), new ArrayList<Box>(), VolumeSet.empty(), clearance(32), false);
        assertEquals(RejectionReason.RESERVED, ledger.reserve(inBody).reason(), "reserved is reported before access");
        Candidate changesRoute = new Candidate(RUIN, RUIN, 0, 4, 70, -2, Rotation.NONE, VolumeSet.of(Box.between(4, 70, -2, 4, 70, -2)),
                VolumeSet.of(Box.between(4, 64, -2, 4, 69, -2)), new ArrayList<Box>(), VolumeSet.empty(), clearance(0), false);
        assertEquals(RejectionReason.ACCESS, ledger.reserve(changesRoute).reason(), "terrain-change space may not touch an entrance either");
        assertEquals(1, ledger.all().size());
    }

    @Test
    void touchingOnlyAnEntranceSupportIsAnAccessConflict() {
        Candidate withApproach = new Candidate(RUIN, RUIN, 0, 0, 60, 0, Rotation.NONE, VolumeSet.of(Box.ofSize(0, 60, 0, 9, 8, 9)),
                VolumeSet.empty(), Collections.singletonList(Box.between(4, 65, -3, 4, 66, -1)),
                VolumeSet.of(Box.between(4, 64, -3, 4, 64, -1)), clearance(0), false);
        Candidate onSupport = new Candidate(RUIN, RUIN, 0, 4, 64, -3, Rotation.NONE, VolumeSet.of(Box.between(4, 63, -3, 4, 64, -3)),
                VolumeSet.empty(), new ArrayList<Box>(), VolumeSet.empty(), clearance(0), false);
        PlacementLedger first = ledger();
        first.reserve(withApproach);
        assertEquals(RejectionReason.ACCESS, first.reserve(onSupport).reason(), "the newcomer takes a support block, not a route cell");
        PlacementLedger second = ledger();
        second.reserve(onSupport);
        assertEquals(RejectionReason.ACCESS, second.reserve(withApproach).reason(), "the entrance would stand on a recorded structure");
    }

    @Test
    void theStrongestReasonWinsAcrossDifferentNeighbours() {
        // One recorded placement's entrance and another recorded placement's body: "reserved" wins
        // whichever is checked first.
        Candidate withApproach = new Candidate(RUIN, RUIN, 0, 0, 60, 0, Rotation.NONE, VolumeSet.of(Box.ofSize(0, 60, 0, 9, 8, 9)),
                VolumeSet.empty(), Collections.singletonList(Box.between(4, 65, -3, 4, 66, -1)),
                VolumeSet.of(Box.between(4, 64, -3, 4, 64, -1)), clearance(0), false);
        Candidate block = new Candidate(RUIN, RUIN, 0, 6, 65, -3, Rotation.NONE, VolumeSet.of(Box.between(6, 65, -3, 6, 65, -3)),
                VolumeSet.empty(), new ArrayList<Box>(), VolumeSet.empty(), clearance(0), false);
        Candidate across = new Candidate(RUIN, RUIN, 0, 4, 65, -3, Rotation.NONE, VolumeSet.of(Box.between(4, 65, -3, 6, 65, -3)),
                VolumeSet.empty(), new ArrayList<Box>(), VolumeSet.empty(), clearance(0), false);
        PlacementLedger a = ledger();
        a.reserve(withApproach);
        a.reserve(block);
        assertEquals(RejectionReason.RESERVED, a.reserve(across).reason());
        PlacementLedger b = ledger();
        b.reserve(block);
        b.reserve(withApproach);
        assertEquals(RejectionReason.RESERVED, b.reserve(across).reason());
    }

    @Test
    void entranceProtectionsMayMeet() {
        Candidate a = new Candidate(RUIN, RUIN, 0, 0, 60, 0, Rotation.NONE, VolumeSet.of(Box.ofSize(0, 60, 0, 3, 3, 3)), VolumeSet.empty(),
                Collections.singletonList(Box.between(1, 61, 3, 1, 62, 6)), VolumeSet.empty(), clearance(0), false);
        Candidate b = new Candidate(RUIN, RUIN, 0, 0, 60, 8, Rotation.NONE, VolumeSet.of(Box.ofSize(0, 60, 8, 3, 3, 3)), VolumeSet.empty(),
                Collections.singletonList(Box.between(1, 61, 5, 1, 62, 7)), VolumeSet.empty(), clearance(0), false);
        PlacementLedger ledger = ledger();
        assertTrue(ledger.reserve(a).reserved());
        assertTrue(ledger.reserve(b).reserved(), "two routes over the same cells both stay free");
    }

    @Test
    void handedOffMarkersAreSavedAndOlderEntriesHaveNone() throws Exception {
        PlacementLedger ledger = ledger();
        Placement p = ledger.reserve(ruinAt(16, 32)).placement();
        ledger.setState(p, PlacementState.COMPLETED, "");
        assertTrue(ledger.claimMarker(p, "loot"));
        assertTrue(ledger.claimMarker(p, "spawner"));
        assertFalse(ledger.claimMarker(p, "loot"), "a marker is handed off once");
        assertEquals(java.util.Arrays.asList("loot", "spawner"), new ArrayList<>(p.markersHandedOff()), "each marker once, in order");
        NBTTagCompound saved = LedgerCodec.write(ledger);
        assertTrue(saved.getInteger("format") >= 3, "markers came with format 3 and stay in every later format");
        PlacementLedger loaded = new PlacementLedger(0, ids(), () -> { });
        LedgerCodec.read(saved, loaded);
        assertEquals(java.util.Arrays.asList("loot", "spawner"), new ArrayList<>(loaded.get(p.id()).markersHandedOff()));

        NBTTagCompound entry = saved.getTagList("placements", 10).getCompoundTagAt(0);
        entry.removeTag("markers");
        saved.setInteger("format", 2);
        PlacementLedger old = new PlacementLedger(0, ids(), () -> { });
        LedgerCodec.read(saved, old);
        assertTrue(old.get(p.id()).markersHandedOff().isEmpty(), "entries saved before format 3 have no handed-off markers");

        int[] changes = {0};
        PlacementLedger counted = new PlacementLedger(0, ids(), () -> changes[0]++);
        Placement c = counted.reserve(ruinAt(16, 32)).placement();
        assertThrows(IllegalStateException.class, () -> counted.claimMarker(c, "loot"), "no handoff before completion");
        assertTrue(c.markersHandedOff().isEmpty());
        counted.setState(c, PlacementState.COMPLETED, "");
        int before = changes[0];
        assertTrue(counted.claimMarker(c, "loot"));
        assertEquals(before + 1, changes[0], "a handoff marks the ledger changed, so it is saved");
        assertFalse(counted.claimMarker(c, "loot"));
        assertEquals(before + 1, changes[0], "a refused claim changes nothing");
        assertThrows(IllegalArgumentException.class, () -> counted.claimMarker(p, "loot"), "a placement of another ledger");
    }

    @Test
    void spacingRulesAreSavedAndOldEntriesGetTheDefault() throws Exception {
        PlacementLedger ledger = ledger();
        ledger.reserve(body(0, 60, 0, SpacingRule.of(12, "layers", new java.util.LinkedHashSet<>(java.util.Arrays.asList("layers", "caves")))));
        NBTTagCompound saved = LedgerCodec.write(ledger);
        PlacementLedger loaded = new PlacementLedger(0, ids(), () -> { });
        LedgerCodec.read(saved, loaded);
        assertEquals(ledger.get(1).spacing(), loaded.get(1).spacing());

        NBTTagCompound entry = saved.getTagList("placements", 10).getCompoundTagAt(0);
        entry.removeTag("clearance");
        entry.removeTag("group");
        entry.removeTag("shares");
        PlacementLedger old = new PlacementLedger(0, ids(), () -> { });
        LedgerCodec.read(saved, old);
        assertEquals(clearance(32), old.get(1).spacing(), "entries saved before spacing get the library default");

        entry.setInteger("clearance", -5);
        assertThrows(LedgerCodec.UnreadableLedgerException.class, () -> LedgerCodec.read(saved, new PlacementLedger(0, ids(), () -> { })),
                "a negative clearance is damaged data");
    }

    @Test
    void newerOrBrokenSavedDataIsRefused() {
        NBTTagCompound newer = new NBTTagCompound();
        newer.setInteger("format", LedgerCodec.FORMAT + 1);
        assertThrows(LedgerCodec.UnreadableLedgerException.class, () -> LedgerCodec.read(newer, ledger()));

        PlacementLedger source = ledger();
        source.reserve(ruinAt(0, 0));
        NBTTagCompound broken = LedgerCodec.write(source);
        broken.getTagList("placements", 10).getCompoundTagAt(0).setString("state", "FLYING");
        assertThrows(LedgerCodec.UnreadableLedgerException.class, () -> LedgerCodec.read(broken, ledger()));
    }

    @Test
    void ledgerDataKeepsUnreadTagsWhenSaving() {
        LedgerData data = new LedgerData(LedgerData.NAME);
        PlacementLedger source = ledger();
        source.reserve(ruinAt(0, 0));
        NBTTagCompound saved = LedgerCodec.write(source);
        data.readFromNBT(saved);
        NBTTagCompound out = data.writeToNBT(new NBTTagCompound());
        assertEquals(saved, out);
    }

    @Test
    void ledgerDataReportsDamagedDataAndKeepsIdsAboveLoadedOnes() {
        PlacementLedger source = ledger();
        source.reserve(ruinAt(0, 0));
        source.reserve(ruinAt(40, 0));
        NBTTagCompound saved = LedgerCodec.write(source);

        LedgerData good = new LedgerData(LedgerData.NAME);
        good.readFromNBT(saved);
        nextId = 1;
        PlacementLedger.IdSource counter = ids();
        SaveLedger save = new SaveLedger(SaveLedger.NAME);
        assertTrue(good.ledger(0, counter, save, LedgerTestAccess.noRequests(), p -> false) != null);
        assertNull(good.unreadableReason());
        assertEquals(2, save.taken(RUIN), "loading the records raises the save-wide counts to what they show");
        assertEquals(3L, counter.next(), "ids continue above the highest loaded id even when the counter was lost");

        NBTTagCompound duplicate = saved.copy();
        duplicate.getTagList("placements", 10).getCompoundTagAt(1).setLong("id", 1);
        LedgerData dup = new LedgerData(LedgerData.NAME);
        dup.readFromNBT(duplicate);
        assertNull(dup.ledger(0, ids(), new SaveLedger(SaveLedger.NAME), LedgerTestAccess.noRequests(), p -> false));
        assertTrue(dup.unreadableReason().contains("appears twice"), dup.unreadableReason());

        NBTTagCompound empty = saved.copy();
        empty.getTagList("placements", 10).getCompoundTagAt(0).setTag("structure", new net.minecraft.nbt.NBTTagList());
        LedgerData noSpace = new LedgerData(LedgerData.NAME);
        noSpace.readFromNBT(empty);
        assertNull(noSpace.ledger(0, ids(), new SaveLedger(SaveLedger.NAME), LedgerTestAccess.noRequests(), p -> false));
        assertTrue(noSpace.unreadableReason().contains("no structure space"), noSpace.unreadableReason());
        assertEquals(empty, noSpace.writeToNBT(new NBTTagCompound()), "unreadable data is saved back unchanged, never overwritten");
    }

    @Test
    void idsComeFromTheSaveWideCounter() {
        SaveLedger save = new SaveLedger(SaveLedger.NAME);
        List<Long> ids = new ArrayList<>();
        save.keepAbove(0);
        PlacementLedger overworld = new PlacementLedger(0, save, () -> { });
        PlacementLedger other = new PlacementLedger(7, save, () -> { });
        ids.add(overworld.reserve(ruinAt(0, 0)).placement().id());
        Candidate inOther = new Candidate(RUIN, RUIN, 7, 0, 60, 0, Rotation.NONE, VolumeSet.of(Box.ofSize(0, 60, 0, 1, 1, 1)),
                VolumeSet.empty(), new ArrayList<Box>(), VolumeSet.empty(), NO_SPACING, false);
        ids.add(other.reserve(inOther).placement().id());
        assertEquals(java.util.Arrays.asList(1L, 2L), ids);
        NBTTagCompound saved = save.writeToNBT(new NBTTagCompound());
        save.keepAbove(10);
        assertEquals(11L, save.next(), "keepAbove raises the next id past a used one");
        save.keepAbove(5);
        assertEquals(12L, save.next(), "keepAbove never lowers it");
        saved = save.writeToNBT(new NBTTagCompound());
        SaveLedger reloaded = new SaveLedger(SaveLedger.NAME);
        reloaded.readFromNBT(saved);
        assertEquals(13L, reloaded.next());
    }

    @Test
    void progressIsSavedAndOlderEntriesHaveNone() throws Exception {
        PlacementLedger ledger = ledger();
        Placement p = ledger.reserve(ruinAt(16, 32)).placement();
        assertEquals("", p.progress());
        int[] changes = {0};
        PlacementLedger counted = new PlacementLedger(0, ids(), () -> changes[0]++);
        Placement c = counted.reserve(ruinAt(16, 32)).placement();
        int before = changes[0];
        counted.setProgress(c, "HALFWAY", 77L);
        assertEquals(before + 1, changes[0], "progress marks the ledger changed");
        ledger.setProgress(p, "HALFWAY", -1234567890123L);
        NBTTagCompound saved = LedgerCodec.write(ledger);
        assertEquals(LedgerCodec.FORMAT_GROUND_ONLY, saved.getInteger("format"));
        PlacementLedger loaded = new PlacementLedger(0, ids(), () -> { });
        LedgerCodec.read(saved, loaded);
        assertEquals("HALFWAY", loaded.get(p.id()).progress());
        assertEquals(-1234567890123L, loaded.get(p.id()).fingerprint());

        NBTTagCompound entry = saved.getTagList("placements", 10).getCompoundTagAt(0);
        entry.removeTag("progress");
        saved.setInteger("format", 3);
        PlacementLedger old = new PlacementLedger(0, ids(), () -> { });
        LedgerCodec.read(saved, old);
        assertEquals("", old.get(p.id()).progress(), "entries saved before format 4 have no progress");
        assertEquals(0L, old.get(p.id()).fingerprint(), "and a fingerprint without its progress is not taken");
    }

    @Test
    void theClashWatchIsSavedAndOlderEntriesHaveNone() throws Exception {
        PlacementLedger ledger = ledger();
        Placement p = ledger.reserve(ruinAt(16, 32)).placement();
        assertNull(p.clash());
        int[] changes = {0};
        PlacementLedger counted = new PlacementLedger(0, ids(), () -> changes[0]++);
        Placement c = counted.reserve(ruinAt(16, 32)).placement();
        int before = changes[0];
        counted.setClash(c, ClashRecord.watching(new int[] {1, 2}, new int[] {9}, new int[0]));
        assertEquals(before + 1, changes[0], "a clash record marks the ledger changed");

        ClashRecord watching = ClashRecord.watching(new int[] {16, 32, 17, -5}, new int[] {123, -456}, new int[] {16, 70, 32});
        ledger.setClash(p, watching);
        NBTTagCompound saved = LedgerCodec.write(ledger);
        PlacementLedger loaded = new PlacementLedger(0, ids(), () -> { });
        LedgerCodec.read(saved, loaded);
        ClashRecord back = loaded.get(p.id()).clash();
        assertEquals(watching, back);
        assertEquals(17, back.columnX(1));
        assertEquals(-5, back.columnZ(1));
        assertEquals(-456, back.hash(1));
        assertEquals(1, back.excludedCount());
        assertEquals(70, back.excluded(0, 1));
        assertEquals(2, back.totalColumns());

        // An ended watch keeps only its outcome.
        ClashRecord changed = watching.changed(1, 17, -5);
        assertEquals(0, changed.columnCount());
        assertEquals(0, changed.excludedCount());
        assertEquals(2, changed.totalColumns());
        ledger.setClash(p, changed);
        saved = LedgerCodec.write(ledger);
        loaded = new PlacementLedger(0, ids(), () -> { });
        LedgerCodec.read(saved, loaded);
        assertEquals(changed, loaded.get(p.id()).clash());
        assertEquals(ClashRecord.State.CHANGED, loaded.get(p.id()).clash().state());
        assertEquals(1, loaded.get(p.id()).clash().changedColumns());
        assertEquals(17, loaded.get(p.id()).clash().firstX());
        ClashRecord clean = watching.clean();
        assertEquals(ClashRecord.State.CLEAN, clean.state());
        assertEquals(0, clean.columnCount());
        assertEquals(2, clean.totalColumns());

        NBTTagCompound entry = saved.getTagList("placements", 10).getCompoundTagAt(0);
        entry.removeTag("clash");
        saved.setInteger("format", 4);
        PlacementLedger old = new PlacementLedger(0, ids(), () -> { });
        LedgerCodec.read(saved, old);
        assertNull(old.get(p.id()).clash(), "entries saved before format 5 were never watched");

        NBTTagCompound broken = saved;
        entry.setTag("clash", new NBTTagCompound());
        entry.getCompoundTag("clash").setString("state", "LOOKING");
        assertThrows(LedgerCodec.UnreadableLedgerException.class, () -> LedgerCodec.read(broken, new PlacementLedger(0, ids(), () -> { })));
        entry.getCompoundTag("clash").setString("state", "WATCHING");
        assertThrows(LedgerCodec.UnreadableLedgerException.class, () -> LedgerCodec.read(broken, new PlacementLedger(0, ids(), () -> { })),
                "a watch without columns");
        entry.getCompoundTag("clash").setIntArray("columns", new int[] {1, 2, 3, 4});
        entry.getCompoundTag("clash").setIntArray("hashes", new int[] {5});
        assertThrows(LedgerCodec.UnreadableLedgerException.class, () -> LedgerCodec.read(broken, new PlacementLedger(0, ids(), () -> { })),
                "two columns need two hashes");
        entry.getCompoundTag("clash").setIntArray("hashes", new int[] {5, 6});
        entry.getCompoundTag("clash").setIntArray("excluded", new int[] {1, 2});
        assertThrows(LedgerCodec.UnreadableLedgerException.class, () -> LedgerCodec.read(broken, new PlacementLedger(0, ids(), () -> { })),
                "a left-out cell needs three coordinates");
    }

    @Test
    void theBuildRecordIsSaved() throws Exception {
        PlacementLedger ledger = ledger();
        VolumeSet foundation = VolumeSet.of(Box.between(3, 62, 4, 3, 63, 6));
        Placement p = ledger.reserve(ruinAt(0, 0).withBuildRecord(foundation, 987654321L)).placement();
        assertEquals(foundation, p.foundation());
        assertEquals(987654321L, p.templateIdentity());
        NBTTagCompound saved = LedgerCodec.write(ledger);
        PlacementLedger loaded = new PlacementLedger(0, ids(), () -> { });
        LedgerCodec.read(saved, loaded);
        assertEquals(foundation, loaded.get(p.id()).foundation());
        assertEquals(987654321L, loaded.get(p.id()).templateIdentity());
    }

    @Test
    void unreadableFilesAreToldApartFromEmptyOnes() throws Exception {
        java.io.File dir = java.nio.file.Files.createTempDirectory("sa-ledger").toFile();
        java.io.File missing = new java.io.File(dir, "none.dat");
        assertNull(Ledgers.unreadableFile(missing), "no file is not an unreadable file");
        java.io.File good = new java.io.File(dir, "good.dat");
        try (java.io.OutputStream out = new java.io.FileOutputStream(good)) {
            net.minecraft.nbt.CompressedStreamTools.writeCompressed(new NBTTagCompound(), out);
        }
        assertNull(Ledgers.unreadableFile(good));
        java.io.File bad = new java.io.File(dir, "bad.dat");
        java.nio.file.Files.write(bad.toPath(), "this is not a saved placement file".getBytes(java.nio.charset.StandardCharsets.US_ASCII));
        assertTrue(Ledgers.unreadableFile(bad).contains("cannot be read"));
        String copy = Ledgers.copyAside(bad);
        assertEquals("bad.dat.unreadable", copy);
        assertTrue(java.util.Arrays.equals(java.nio.file.Files.readAllBytes(bad.toPath()),
                java.nio.file.Files.readAllBytes(new java.io.File(dir, copy).toPath())), "the copy holds the same bytes; the file is kept");
        assertEquals("bad.dat.unreadable", Ledgers.copyAside(bad), "the same bytes are copied once");
        java.nio.file.Files.write(bad.toPath(), "other bytes".getBytes(java.nio.charset.StandardCharsets.US_ASCII));
        String second = Ledgers.copyAside(bad);
        assertTrue(second.startsWith("bad.dat.unreadable-"), "other bytes take another name");
        assertEquals(second, Ledgers.copyAside(bad), "and are copied once too");
        SaveLedger counts = new SaveLedger(SaveLedger.NAME);
        counts.take(0, RUIN);
        counts.unreadable = "test";
        assertFalse(counts.isDirty(), "an unreadable counts file is never saved");
    }

    @Test
    void unreadableSavedDataIsNeverWrittenOver() {
        // Data from a newer version of the library: readable as a file, not as records.
        LedgerData data = new LedgerData(LedgerData.NAME);
        NBTTagCompound broken = new NBTTagCompound();
        broken.setInteger("format", LedgerCodec.FORMAT + 1);
        data.readFromNBT(broken);
        data.markDirty();
        assertNull(data.ledger(0, ids(), new SaveLedger(SaveLedger.NAME), LedgerTestAccess.noRequests(), p -> false));
        assertFalse(data.isDirty(), "unreadable data is never saved");

        LedgerData empty = new LedgerData(LedgerData.NAME);
        empty.markUnreadable("the saved placement file cannot be read: test");
        assertNull(empty.ledger(0, ids(), new SaveLedger(SaveLedger.NAME), LedgerTestAccess.noRequests(), p -> false), "a file Minecraft could not read gives no ledger, not an empty one");
        empty.markDirty();
        assertFalse(empty.isDirty());
        assertTrue(empty.unreadableReason().contains("cannot be read"));
    }
}
