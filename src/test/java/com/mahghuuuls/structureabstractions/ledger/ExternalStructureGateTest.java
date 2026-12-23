package com.mahghuuuls.structureabstractions.ledger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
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
import com.mahghuuuls.structureabstractions.ledger.ExternalStructureGate.Decision;
import com.mahghuuuls.structureabstractions.ledger.ExternalStructureGate.Result;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.ResourceLocation;

class ExternalStructureGateTest {

    private static final ResourceLocation RUIN = new ResourceLocation("test:ruin");
    private static final SpacingRule NO_SPACING = SpacingRule.of(0, null, Collections.<String>emptySet());
    private static final List<Box> NO_ENTRANCES = Collections.emptyList();

    private int changes;

    private PlacementLedger ledger() {
        return new PlacementLedger(0, new PlacementLedger.IdSource() {
            long next = 1;

            @Override
            public long next() {
                return next++;
            }

            @Override
            public void keepAbove(long usedId) {
                next = Math.max(next, usedId + 1);
            }
        }, () -> changes++);
    }

    /** A 9 by 9 library body at the given corner, 4 high. */
    private static Candidate body(int x, int z, boolean test) {
        return new Candidate(RUIN, RUIN, 0, x, 60, z, Rotation.NONE, VolumeSet.of(Box.ofSize(x, 60, z, 9, 4, 9)), VolumeSet.empty(),
                new ArrayList<Box>(), VolumeSet.empty(), NO_SPACING, test);
    }

    /** A 5 by 5 external envelope at the given corner, from y 50 to 69. */
    private static Box envelope(int x, int z) {
        return Box.ofSize(x, 50, z, 5, 20, 5);
    }

    @Test
    void externalFirstIsRecordedAndKeepsLibraryCandidatesAtTheMargin() {
        PlacementLedger ledger = ledger();
        Result r = ledger.decideExternal("rexs", "camp@0,60,0", envelope(0, 0), NO_ENTRANCES);
        assertEquals(Decision.PROCEED, r.decision);
        assertTrue(r.first);
        assertEquals(1, changes, "a new decision marks the records changed");
        // Envelope x 0..4. A body starting at x 8 leaves columns 5, 6, 7 empty: 3, below the margin of 4.
        assertEquals(RejectionReason.EXTERNAL, ledger.reserve(body(8, 0, false)).reason());
        // Starting at x 9 leaves 4 empty columns: allowed.
        assertTrue(ledger.reserve(body(9, 0, false)).reserved());
        // Height plays no part: a body far below the envelope's columns is still refused.
        Candidate deep = new Candidate(RUIN, RUIN, 0, 0, 5, 20, Rotation.NONE, VolumeSet.of(Box.ofSize(-2, 5, -2, 3, 3, 3)),
                VolumeSet.empty(), new ArrayList<Box>(), VolumeSet.empty(), NO_SPACING, false);
        assertEquals(RejectionReason.EXTERNAL, ledger.reserve(deep).reason());
    }

    @Test
    void libraryFirstCancelsWithinTheMarginOnly() {
        PlacementLedger ledger = ledger();
        assertTrue(ledger.reserve(body(0, 0, false)).reserved()); // x 0..8
        assertEquals(Decision.CANCEL, ledger.decideExternal("rexs", "a", envelope(12, 0), NO_ENTRANCES).decision, "3 empty columns");
        assertEquals(Decision.PROCEED, ledger.decideExternal("rexs", "b", envelope(13, 0), NO_ENTRANCES).decision, "4 empty columns");
        assertEquals(Decision.CANCEL, ledger.decideExternal("rexs", "c", Box.ofSize(2, 0, 2, 2, 2, 2), NO_ENTRANCES).decision,
                "below the placement, in its columns");
    }

    @Test
    void aRecordOnlyCallRecordsEvenOverALibraryPlacementAndKeepsEarlierDecisions() {
        PlacementLedger ledger = ledger();
        assertTrue(ledger.reserve(body(0, 0, false)).reserved()); // x 0..8
        Result r = ledger.recordExternal("rc", "child", envelope(2, 2), NO_ENTRANCES);
        assertEquals(Decision.PROCEED, r.decision, "it cannot be cancelled, so it is recorded");
        assertTrue(r.first);
        assertEquals(1, ledger.externalsAt(3, 55, 3).size(), "it holds its space");

        assertEquals(Decision.CANCEL, ledger.decideExternal("rc", "suggested", envelope(12, 0), NO_ENTRANCES).decision);
        Result again = ledger.recordExternal("rc", "suggested", envelope(12, 0), NO_ENTRANCES);
        assertEquals(Decision.CANCEL, again.decision, "a structure decided before keeps its answer");
        assertFalse(again.first);

        assertEquals(Decision.PROCEED, ledger.decideExternal("rc", "far", envelope(40, 0), NO_ENTRANCES).decision);
        int before = changes;
        assertFalse(ledger.recordExternal("rc", "far", envelope(40, 0), NO_ENTRANCES).first);
        assertEquals(before, changes, "a saved answer changes nothing");
    }

    @Test
    void aCheckCancelsOnAClashAndRecordsNothing() {
        PlacementLedger ledger = ledger();
        assertTrue(ledger.reserve(body(0, 0, false)).reserved()); // x 0..8
        int before = changes;
        Result clash = ledger.checkExternal("rc", "tree@12", envelope(12, 0), NO_ENTRANCES);
        assertEquals(Decision.CANCEL, clash.decision, "3 empty columns, as decide would cancel");
        assertTrue(clash.first, "a cancel is reported");
        Result free = ledger.checkExternal("rc", "tree@13", envelope(13, 0), NO_ENTRANCES);
        assertEquals(Decision.PROCEED, free.decision);
        assertFalse(free.first, "a proceed records nothing to report");
        assertEquals(before, changes, "nothing saved");
        assertTrue(ledger.externals().isEmpty());
        assertTrue(ledger.reserve(body(18, 0, false)).reserved(), "library candidates do not keep away from it");
    }

    @Test
    void aStructureDecidedOnItsLargestSizeHoldsItUntilWhatItBuiltReplacesIt() throws Exception {
        PlacementLedger ledger = ledger();
        // Its largest size reaches over three 512-block regions.
        Box largest = Box.between(-100, 0, -100, 700, 255, 100);
        assertEquals(Decision.PROCEED, ledger.decideExternal("iaf", "hive", largest, NO_ENTRANCES).decision);
        assertEquals(RejectionReason.EXTERNAL, ledger.reserve(body(600, 0, false)).reason(), "held while it builds");
        int before = changes;
        assertTrue(ledger.replaceExternal("iaf", "hive", envelope(0, 0), NO_ENTRANCES));
        assertEquals(before + 1, changes, "a replaced envelope marks the records changed");
        assertTrue(ledger.reserve(body(600, 0, false)).reserved(), "then only what it built holds space");
        assertEquals(RejectionReason.EXTERNAL, ledger.reserve(body(8, 0, false)).reason(), "at the margin, as any record");
        assertEquals(1, ledger.externals().size());
        assertEquals(envelope(0, 0), ledger.externals().iterator().next().envelope());
        assertFalse(ledger.decideExternal("iaf", "hive", largest, NO_ENTRANCES).first, "the decision itself is kept");

        PlacementLedger loaded = ledger();
        LedgerCodec.read(LedgerCodec.write(ledger), loaded);
        assertEquals(envelope(0, 0), loaded.externals().iterator().next().envelope(), "the replaced envelope is saved");

        assertFalse(ledger.replaceExternal("iaf", "unknown", envelope(40, 0), NO_ENTRANCES), "no saved decision: nothing changes");
        assertTrue(ledger.reserve(body(1000, 0, false)).reserved()); // x 1000..1008
        assertEquals(Decision.CANCEL, ledger.decideExternal("iaf", "near", envelope(1012, 0), NO_ENTRANCES).decision);
        before = changes;
        assertFalse(ledger.replaceExternal("iaf", "near", envelope(2000, 0), NO_ENTRANCES), "a cancelled structure is not replaced");
        assertEquals(before, changes);
        assertEquals(Decision.CANCEL, ledger.decideExternal("iaf", "near", envelope(1012, 0), NO_ENTRANCES).decision);
    }

    @Test
    void aTestPlacementIsALibraryReservationToo() {
        PlacementLedger ledger = ledger();
        assertTrue(ledger.reserve(body(0, 0, true)).reserved());
        assertEquals(Decision.CANCEL, ledger.decideExternal("rexs", "a", envelope(2, 2), NO_ENTRANCES).decision);
    }

    @Test
    void theFirstDecisionForAKeyIsKept() {
        PlacementLedger ledger = ledger();
        assertEquals(Decision.PROCEED, ledger.decideExternal("rexs", "k", envelope(0, 0), NO_ENTRANCES).decision);
        assertTrue(ledger.reserve(body(30, 30, false)).reserved());
        // The same key again, now with an envelope that would meet the placement: the saved answer stands.
        Result again = ledger.decideExternal("rexs", "k", envelope(30, 30), NO_ENTRANCES);
        assertEquals(Decision.PROCEED, again.decision);
        assertFalse(again.first);
        assertEquals(1, ledger.externals().size());

        assertEquals(Decision.CANCEL, ledger.decideExternal("rexs", "c", envelope(31, 31), NO_ENTRANCES).decision);
        Result cancelledAgain = ledger.decideExternal("rexs", "c", envelope(500, 500), NO_ENTRANCES);
        assertEquals(Decision.CANCEL, cancelledAgain.decision);
        assertFalse(cancelledAgain.first);
        // The same key under another adapter is another structure.
        assertTrue(ledger.decideExternal("castle", "k", envelope(200, 200), NO_ENTRANCES).first);
    }

    @Test
    void otherExternalStructuresPlayNoPart() {
        PlacementLedger ledger = ledger();
        assertEquals(Decision.PROCEED, ledger.decideExternal("rexs", "a", envelope(0, 0), NO_ENTRANCES).decision);
        assertEquals(Decision.PROCEED, ledger.decideExternal("rexs", "b", envelope(1, 1), NO_ENTRANCES).decision);
        assertEquals(Decision.PROCEED, ledger.decideExternal("castle", "c", envelope(2, 2), NO_ENTRANCES).decision);
    }

    @Test
    void aCancelledStructureHoldsNoSpace() {
        PlacementLedger ledger = ledger();
        Placement p = ledger.reserve(body(0, 0, false)).placement();
        assertEquals(Decision.CANCEL, ledger.decideExternal("rexs", "a", envelope(2, 2), NO_ENTRANCES).decision);
        assertTrue(ledger.externalsAt(3, 60, 3).isEmpty());
        ledger.setState(p, PlacementState.SUSPENDED, "test");
        ledger.release(p);
        assertTrue(ledger.reserve(body(0, 0, false)).reserved(), "nothing external keeps the spot");
    }

    @Test
    void entranceApproachesAreKeptFree() {
        PlacementLedger ledger = ledger();
        Box approach = Box.ofSize(40, 60, 0, 3, 3, 3);
        ledger.decideExternal("castle", "gate", envelope(0, 0), Collections.singletonList(approach));
        assertEquals(RejectionReason.EXTERNAL, ledger.reserve(body(38, -2, false)).reason(), "meets the approach, far from the envelope");
        assertEquals(1, ledger.externalsAt(41, 61, 1).size());

        PlacementLedger libraryFirst = ledger();
        libraryFirst.reserve(body(100, 0, false));
        assertEquals(Decision.CANCEL, libraryFirst.decideExternal("castle", "gate", envelope(0, 0),
                Collections.singletonList(Box.ofSize(101, 61, 1, 2, 2, 2))).decision, "an approach through a placement");
    }

    @Test
    void externalReasonComesBeforeTheLedgersOtherReasons() {
        PlacementLedger ledger = ledger();
        assertTrue(ledger.reserve(body(0, 0, false)).reserved());
        ledger.decideExternal("rexs", "near", envelope(30, 0), NO_ENTRANCES);
        // Overlaps the library body (reserved) and is near the external envelope: external wins.
        Candidate both = new Candidate(RUIN, RUIN, 0, 0, 60, 0, Rotation.NONE, VolumeSet.of(Box.ofSize(0, 60, 0, 28, 4, 4)),
                VolumeSet.empty(), new ArrayList<Box>(), VolumeSet.empty(), NO_SPACING, false);
        assertEquals(RejectionReason.EXTERNAL, ledger.reserve(both).reason());
    }

    @Test
    void theMarginReachesAcrossARegionBorder() {
        // Regions are 512 blocks wide; x 511 and x 512 lie in different regions.
        PlacementLedger externalFirst = ledger();
        externalFirst.decideExternal("rexs", "west", Box.between(507, 60, 0, 511, 70, 4), NO_ENTRANCES);
        assertEquals(RejectionReason.EXTERNAL, externalFirst.reserve(body(514, 0, false)).reason(), "2 empty columns, across the border");

        PlacementLedger libraryFirst = ledger();
        assertTrue(libraryFirst.reserve(body(514, 0, false)).reserved());
        assertEquals(Decision.CANCEL, libraryFirst.decideExternal("rexs", "west", Box.between(507, 60, 0, 511, 70, 4), NO_ENTRANCES).decision,
                "2 empty columns, across the border");
    }

    @Test
    void decisionsAreSavedAndOldRecordsHaveNone() throws Exception {
        PlacementLedger ledger = ledger();
        ledger.reserve(body(0, 0, false));
        ledger.decideExternal("rexs", "proceed", envelope(100, 100), Collections.singletonList(Box.ofSize(110, 60, 100, 2, 2, 2)));
        ledger.decideExternal("rexs", "cancel", envelope(2, 2), NO_ENTRANCES);
        NBTTagCompound saved = LedgerCodec.write(ledger);
        assertEquals(LedgerCodec.FORMAT_WITHOUT_SKY, saved.getInteger("format"), "external decisions came with format 2 and stay in every later format");

        PlacementLedger loaded = ledger();
        LedgerCodec.read(saved, loaded);
        assertEquals(2, loaded.externals().size());
        Result proceed = loaded.decideExternal("rexs", "proceed", envelope(0, 0), NO_ENTRANCES);
        assertEquals(Decision.PROCEED, proceed.decision);
        assertFalse(proceed.first, "the saved answer survives a restart");
        assertEquals(Decision.CANCEL, loaded.decideExternal("rexs", "cancel", envelope(900, 900), NO_ENTRANCES).decision);
        assertEquals(RejectionReason.EXTERNAL, loaded.reserve(body(102, 102, false)).reason(), "the saved envelope still holds space");
        // 5 empty columns from the envelope, but over the saved approach.
        assertEquals(RejectionReason.EXTERNAL, loaded.reserve(body(110, 98, false)).reason(), "the saved approach too");

        saved.removeTag("externals");
        saved.setInteger("format", 1);
        PlacementLedger old = ledger();
        LedgerCodec.read(saved, old);
        assertTrue(old.externals().isEmpty(), "format 1 records have no external decisions");

        NBTTagCompound newer = LedgerCodec.write(ledger);
        newer.getTagList("externals", 10).getCompoundTagAt(0).setString("decision", "MAYBE");
        assertThrows(LedgerCodec.UnreadableLedgerException.class, () -> LedgerCodec.read(newer, ledger()));
    }

    @Test
    void aReservationBuiltInPartsCancelsAtItsUnbuiltFarCornerAndTheResultNamesIt() {
        PlacementLedger ledger = ledger();
        ledger.reserve(body(500, 500, false)); // a placement far away, with a lower id
        Candidate hall = new Candidate(RUIN, RUIN, 0, 0, 60, 0, Rotation.NONE, VolumeSet.of(Box.ofSize(0, 60, 0, 48, 4, 48)), VolumeSet.empty(),
                new ArrayList<Box>(), VolumeSet.empty(), NO_SPACING, false).inParts();
        Placement p = ledger.reserve(hall).placement();
        // Only the part of the first corner is built; the far corner's parts are pending.
        ledger.setState(p, PlacementState.UNDER_CONSTRUCTION, "");
        ledger.setPartState(p, p.part(-1, -1), PartState.BUILT);
        Result far = ledger.decideExternal("castle", "castle@3,3", envelope(50, 50), NO_ENTRANCES);
        assertEquals(Decision.CANCEL, far.decision, "x and z 47 to 50: within the margin of the unbuilt far corner");
        assertEquals("placement #2 of test:ruin (1 of 16 parts built; it reaches 1 part, 1 of them pending)", far.met,
                "only the far corner's area (x and z 40 to 55) lies within the margin of the envelope");
        ledger.setPartState(p, p.part(2, 2), PartState.BUILT);
        assertEquals("placement #2 of test:ruin (2 of 16 parts built; it reaches 1 part, 0 of them pending)",
                ledger.checkExternal("iaf", "tree2", envelope(50, 50), NO_ENTRANCES).met);
        assertEquals("placement #2 of test:ruin (2 of 16 parts built; it reaches 4 parts, 3 of them pending)",
                ledger.checkExternal("iaf", "tree3", envelope(37, 37), NO_ENTRANCES).met, "x and z 37 to 41 with the margin meet four areas");
        Result check = ledger.checkExternal("iaf", "tree", envelope(44, 44), NO_ENTRANCES);
        assertEquals(Decision.CANCEL, check.decision);
        assertEquals("placement #2 of test:ruin (2 of 16 parts built; it reaches 1 part, 0 of them pending)", check.met, "4 empty columns from area 1");
        Result free = ledger.decideExternal("castle", "castle@9,9", envelope(200, 200), NO_ENTRANCES);
        assertEquals(Decision.PROCEED, free.decision);
        assertEquals(null, free.met, "only a cancel names a placement");
        assertEquals(null, ledger.decideExternal("castle", "castle@3,3", envelope(50, 50), NO_ENTRANCES).met, "nor does a saved answer");
    }

    @Test
    void externalInFindsRecordedEnvelopesAndApproachesWithoutTheMargin() {
        PlacementLedger ledger = ledger();
        ledger.recordExternal("rc", "tower", envelope(0, 0), Collections.singletonList(Box.ofSize(20, 60, 0, 2, 2, 2)));
        ledger.decideExternal("castle", "kept", envelope(40, 0), NO_ENTRANCES);
        ledger.reserve(body(60, 0, false));
        ledger.decideExternal("castle", "cancelled", envelope(62, 2), NO_ENTRANCES);
        assertEquals("the external structure rc tower", ledger.externalIn(VolumeSet.of(Box.ofSize(4, 69, 4, 3, 3, 3))), "meets the envelope's corner");
        assertEquals(null, ledger.externalIn(VolumeSet.of(Box.ofSize(5, 50, 0, 3, 3, 3))), "the column next to it: no margin");
        assertEquals(null, ledger.externalIn(VolumeSet.of(Box.ofSize(0, 70, 0, 3, 3, 3))), "above it");
        assertEquals("the external structure rc tower", ledger.externalIn(VolumeSet.of(Box.ofSize(21, 61, 1, 1, 1, 1))), "its entrance approach");
        assertEquals("the external structure castle kept", ledger.externalIn(VolumeSet.of(Box.ofSize(42, 55, 2, 1, 1, 1))));
        assertEquals(null, ledger.externalIn(VolumeSet.of(Box.ofSize(63, 55, 3, 1, 1, 1))), "a cancelled structure holds nothing");
        assertEquals(null, ledger.externalIn(VolumeSet.empty()));
    }

    @Test
    void theEnvelopeRuleHoldsAtAnyHeightButApproachesWaitForTheHeight() {
        PlacementLedger ledger = ledger();
        ledger.decideExternal("rexs", "camp", envelope(0, 0), Collections.singletonList(Box.ofSize(0, 60, 30, 2, 2, 2)));
        assertEquals(RejectionReason.EXTERNAL, ledger.refusalAtAnyHeight(body(8, 0, false)), "3 empty columns from the envelope");
        assertEquals(RejectionReason.EXTERNAL, ledger.refusalAtAnyHeight(body(8, 0, true)), "for a test candidate too");
        assertEquals(null, ledger.refusalAtAnyHeight(body(9, 0, false)), "4 empty columns");
        assertEquals(null, ledger.refusalAtAnyHeight(body(0, 26, false)), "over the entrance approach: that depends on the height");
        assertEquals(RejectionReason.EXTERNAL, ledger.reserve(body(0, 26, false)).reason(), "and the full rules still see it");
        ledger.reserve(body(500, 500, false));
        ledger.decideExternal("rexs", "cancelled", envelope(505, 505), NO_ENTRANCES);
        assertEquals(null, ledger.refusalAtAnyHeight(body(520, 505, false)), "a cancelled structure holds nothing");
    }

    @Test
    void ofTwoPlacementsInReachTheCancelNamesTheLowerId() {
        PlacementLedger ledger = ledger();
        ledger.reserve(body(512, 0, false)); // #1, x 512 to 520, in the second 512-block region
        ledger.reserve(body(497, 0, false)); // #2, x 497 to 505, in the first region, so the search meets it first
        Result between = ledger.decideExternal("castle", "between", Box.ofSize(507, 50, 0, 2, 20, 5), NO_ENTRANCES);
        assertEquals(Decision.CANCEL, between.decision, "1 empty column from #2 and 3 from #1");
        assertEquals("placement #1 of test:ruin", between.met, "the lowest id, not the first found; a placement built in one step has no part count");
    }

    @Test
    void thePartCountLooksOnlyAtTheSpaceInsideEachPart() {
        PlacementLedger ledger = ledger();
        // The hall's floor and, below its far corner, a foundation column: a box that lies in one part only.
        Candidate hall = new Candidate(RUIN, RUIN, 0, 0, 60, 0, Rotation.NONE,
                VolumeSet.of(Box.ofSize(0, 60, 0, 48, 4, 48), Box.ofSize(47, 50, 47, 1, 10, 1)), VolumeSet.empty(),
                new ArrayList<Box>(), VolumeSet.empty(), NO_SPACING, false).inParts();
        Placement p = ledger.reserve(hall).placement();
        ledger.setState(p, PlacementState.UNDER_CONSTRUCTION, "");
        assertEquals("placement #1 of test:ruin (0 of 16 parts built; it reaches 1 part, 1 of them pending)",
                ledger.checkExternal("iaf", "tree", envelope(50, 50), NO_ENTRANCES).met, "only the far corner's part, x and z 40 to 55");
        assertEquals("placement #1 of test:ruin (0 of 16 parts built; it reaches 4 parts, 4 of them pending)",
                ledger.checkExternal("iaf", "tree2", envelope(37, 37), NO_ENTRANCES).met, "x and z 33 to 45 with the margin");
    }
}
