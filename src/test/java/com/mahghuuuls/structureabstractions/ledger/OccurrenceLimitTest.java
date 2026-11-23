package com.mahghuuuls.structureabstractions.ledger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Collections;

import org.junit.jupiter.api.Test;

import com.mahghuuuls.structureabstractions.api.RejectionReason;
import com.mahghuuuls.structureabstractions.geometry.Box;
import com.mahghuuuls.structureabstractions.geometry.Rotation;
import com.mahghuuuls.structureabstractions.geometry.VolumeSet;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.ResourceLocation;

class OccurrenceLimitTest {

    private static final ResourceLocation RUIN = new ResourceLocation("test:ruin");
    private static final ResourceLocation TOWER = new ResourceLocation("test:tower");
    private static final SpacingRule NO_SPACING = SpacingRule.of(0, null, Collections.<String>emptySet());

    /** The save's counts file, shared by the ledgers of one test. */
    private static SaveLedger slots() {
        return new SaveLedger(SaveLedger.NAME);
    }

    private static PlacementLedger.IdSource ids() {
        return new PlacementLedger.IdSource() {
            long next = 1;

            @Override
            public long next() {
                return next++;
            }

            @Override
            public void keepAbove(long usedId) {
                next = Math.max(next, usedId + 1);
            }
        };
    }

    private static PlacementLedger ledger(int dimension, SaveLedger slots) {
        return new PlacementLedger(dimension, ids(), slots, () -> { });
    }

    private static Candidate at(ResourceLocation type, int dimension, int x, boolean test, OccurrenceLimit limit, SpacingRule spacing) {
        return new Candidate(type, type, dimension, x, 60, 0, Rotation.NONE, VolumeSet.of(Box.ofSize(x, 60, 0, 9, 4, 9)), VolumeSet.empty(),
                new ArrayList<Box>(), VolumeSet.empty(), spacing, test, limit);
    }

    private static Candidate at(ResourceLocation type, int dimension, int x, OccurrenceLimit limit) {
        return at(type, dimension, x, false, limit, NO_SPACING);
    }

    @Test
    void aLimitOfTwoRefusesTheThird() {
        PlacementLedger ledger = ledger(0, slots());
        OccurrenceLimit two = OccurrenceLimit.of(2, true);
        assertTrue(ledger.reserve(at(RUIN, 0, 0, two)).reserved());
        assertTrue(ledger.reserve(at(RUIN, 0, 100, two)).reserved());
        assertEquals(RejectionReason.LIMIT, ledger.reserve(at(RUIN, 0, 200, two)).reason());
        assertTrue(ledger.reserve(at(TOWER, 0, 300, two)).reserved(), "another type has its own count");
        assertEquals(2, ledger.ofType(RUIN).size(), "nothing recorded for the refused one");
    }

    @Test
    void saveWideCountsAcrossDimensionsAndPerDimensionDoesNot() {
        SaveLedger slots = slots();
        PlacementLedger overworld = ledger(0, slots);
        PlacementLedger nether = ledger(-1, slots);
        OccurrenceLimit unique = OccurrenceLimit.of(1, true);
        assertTrue(overworld.reserve(at(RUIN, 0, 0, unique)).reserved());
        assertEquals(RejectionReason.LIMIT, nether.reserve(at(RUIN, -1, 0, unique)).reason(), "save-wide: the overworld's counts");

        OccurrenceLimit uniquePerDimension = OccurrenceLimit.of(1, false);
        assertTrue(overworld.reserve(at(TOWER, 0, 100, uniquePerDimension)).reserved());
        assertTrue(nether.reserve(at(TOWER, -1, 100, uniquePerDimension)).reserved(), "per dimension: the nether has its own");
        assertEquals(RejectionReason.LIMIT, nether.reserve(at(TOWER, -1, 300, uniquePerDimension)).reason());
        assertEquals(2, slots.taken(TOWER), "the save-wide count still counts both");
    }

    @Test
    void testPlacementsNeitherCountNorAreLimited() {
        SaveLedger slots = slots();
        PlacementLedger ledger = ledger(0, slots);
        OccurrenceLimit unique = OccurrenceLimit.of(1, true);
        assertTrue(ledger.reserve(at(RUIN, 0, 0, true, unique, NO_SPACING)).reserved());
        assertTrue(ledger.reserve(at(RUIN, 0, 100, true, unique, NO_SPACING)).reserved(), "a test placement is never limited");
        assertEquals(0, slots.taken(RUIN));
        assertTrue(ledger.reserve(at(RUIN, 0, 200, unique)).reserved(), "a normal placement can still be approved");
        assertEquals(RejectionReason.LIMIT, ledger.reserve(at(RUIN, 0, 300, unique)).reason());
        assertTrue(ledger.reserve(at(RUIN, 0, 400, true, unique, NO_SPACING)).reserved(), "a test placement is allowed even at the limit");
    }

    @Test
    void aDemolishedPlacementKeepsItsSlot() {
        PlacementLedger ledger = ledger(0, slots());
        OccurrenceLimit unique = OccurrenceLimit.of(1, false);
        Placement p = ledger.reserve(at(RUIN, 0, 0, unique)).placement();
        // Its blocks broken: the record stays completed and keeps its slot; only a release frees it.
        ledger.setState(p, PlacementState.COMPLETED, "");
        org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class, () -> ledger.setState(p, PlacementState.RELEASED, "demolished"),
                "only an operator's release releases a placement");
        assertEquals(RejectionReason.LIMIT, ledger.reserve(at(RUIN, 0, 300, unique)).reason(), "per dimension");
        assertEquals(RejectionReason.LIMIT, ledger.reserve(at(RUIN, 0, 300, OccurrenceLimit.of(1, true))).reason(), "save-wide");
    }

    @Test
    void aLoweredLimitKeepsEveryPlacementAndApprovesNoMore() throws Exception {
        PlacementLedger before = ledger(0, slots());
        OccurrenceLimit three = OccurrenceLimit.of(3, true);
        for (int i = 0; i < 3; i++) {
            assertTrue(before.reserve(at(RUIN, 0, i * 100, three)).reserved());
        }
        NBTTagCompound saved = LedgerCodec.write(before);

        // A restart whose save-wide file has no counts yet: the records raise them when they load.
        SaveLedger fresh = slots();
        PlacementLedger after = ledger(0, fresh);
        LedgerCodec.read(saved, after);
        after.syncSlots();
        assertEquals(3, fresh.taken(RUIN));
        assertEquals(3, after.ofType(RUIN).size(), "all three stay");
        assertEquals(RejectionReason.LIMIT, after.reserve(at(RUIN, 0, 500, OccurrenceLimit.of(1, true))).reason());
        assertEquals(RejectionReason.LIMIT, after.reserve(at(RUIN, 0, 500, OccurrenceLimit.of(1, false))).reason());
    }

    @Test
    void syncRaisesButNeverLowersTheSaveWideCount() throws Exception {
        PlacementLedger before = ledger(0, slots());
        before.reserve(at(RUIN, 0, 0, OccurrenceLimit.UNLIMITED));
        before.reserve(at(RUIN, 0, 100, true, OccurrenceLimit.UNLIMITED, NO_SPACING));
        SaveLedger slots = slots();
        slots.atLeast(0, RUIN, 5);
        PlacementLedger after = ledger(0, slots);
        LedgerCodec.read(LedgerCodec.write(before), after);
        after.syncSlots();
        assertEquals(5, slots.taken(RUIN), "a higher count stays (records lost in a crash keep their slots)");
        assertEquals(RejectionReason.LIMIT, after.reserve(at(RUIN, 0, 300, OccurrenceLimit.of(5, false))).reason(), "in both scopes");
        SaveLedger low = slots();
        PlacementLedger again = ledger(0, low);
        LedgerCodec.read(LedgerCodec.write(before), again);
        again.syncSlots();
        assertEquals(1, low.taken(RUIN), "the test placement does not count");
    }

    @Test
    void spacingComesBeforeTheLimit() {
        PlacementLedger ledger = ledger(0, slots());
        OccurrenceLimit unique = OccurrenceLimit.of(1, true);
        SpacingRule wide = SpacingRule.of(32, null, Collections.<String>emptySet());
        assertTrue(ledger.reserve(at(RUIN, 0, 0, false, unique, wide)).reserved());
        assertEquals(RejectionReason.SPACING, ledger.reserve(at(RUIN, 0, 20, false, unique, wide)).reason());
        assertEquals(RejectionReason.LIMIT, ledger.reserve(at(RUIN, 0, 200, false, unique, wide)).reason());
    }

    @Test
    void anOccurrenceLimitOfZeroIsUnlimited() {
        assertTrue(OccurrenceLimit.of(0, false) == OccurrenceLimit.UNLIMITED);
        assertThrows(IllegalArgumentException.class, () -> OccurrenceLimit.of(-1, true));
    }

    @Test
    void theSaveFileKeepsCountsPerDimension() {
        SaveLedger save = new SaveLedger(SaveLedger.NAME);
        save.next();
        save.take(0, RUIN);
        save.take(-1, RUIN);
        save.take(-1, RUIN);
        save.atLeast(0, TOWER, 4);
        save.atLeast(0, TOWER, 2);
        NBTTagCompound nbt = save.writeToNBT(new NBTTagCompound());
        nbt.getCompoundTag("counts").getCompoundTag(RUIN.toString()).setInteger("not-a-dimension", 9);
        SaveLedger loaded = new SaveLedger(SaveLedger.NAME);
        loaded.readFromNBT(nbt);
        assertEquals(3, loaded.taken(RUIN), "a damaged entry is skipped");
        assertEquals(4, loaded.taken(TOWER), "atLeast never lowers");
        assertEquals(2, loaded.next(), "the next id survives too");
    }

    @Test
    void anOperatorsReleaseFreesTheSlotAndTheSpaceAndNothingElseDoes() {
        SaveLedger slots = slots();
        PlacementLedger ledger = ledger(0, slots);
        OccurrenceLimit unique = OccurrenceLimit.of(1, true);
        Placement first = ledger.reserve(at(RUIN, 0, 0, unique)).placement();
        assertEquals(RejectionReason.LIMIT, ledger.reserve(at(RUIN, 0, 200, unique)).reason());
        org.junit.jupiter.api.Assertions.assertThrows(IllegalStateException.class, () -> ledger.release(first), "only a suspended placement");
        ledger.setState(first, PlacementState.COMPLETED, "");
        org.junit.jupiter.api.Assertions.assertThrows(IllegalStateException.class, () -> ledger.release(first), "a completed one keeps its slot");
        ledger.setState(first, PlacementState.SUSPENDED, "world changed");
        ledger.release(first);
        assertEquals(PlacementState.RELEASED, first.state());
        assertEquals(0, slots.taken(RUIN));
        assertEquals(0, slots.taken(0, RUIN));
        assertTrue(ledger.reserve(at(RUIN, 0, 0, unique)).reserved(), "both the slot and the space are free again");

        // A released record does not raise the count again when the records load.
        NBTTagCompound saved = LedgerCodec.write(ledger);
        SaveLedger fresh = slots();
        LedgerData data = new LedgerData(LedgerData.NAME);
        data.readFromNBT(saved);
        data.ledger(0, ids(), fresh);
        assertEquals(1, fresh.taken(0, RUIN), "the new placement only");

        // A test placement takes no slot, so its release lowers nothing.
        SaveLedger other = slots();
        PlacementLedger tests = ledger(0, other);
        tests.reserve(at(RUIN, 0, 0, unique));
        Placement test = tests.reserve(at(RUIN, 0, 300, true, unique, NO_SPACING)).placement();
        tests.setState(test, PlacementState.SUSPENDED, "world changed");
        tests.release(test);
        assertEquals(1, other.taken(RUIN));
        other.release(0, RUIN);
        other.release(0, RUIN);
        assertEquals(0, other.taken(0, RUIN), "a count never goes below zero");
    }
}
