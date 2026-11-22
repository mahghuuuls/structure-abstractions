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
                VolumeSet.of(Box.ofSize(x + 4, 64, z, 1, 1, 3)), false);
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
                normal.terrainChangeSpace, normal.accessRoutes, normal.accessSupport, true);
        Placement t = ledger.reserve(test).placement();
        assertTrue(t.test());
        assertEquals(RejectionReason.RESERVED, ledger.reserve(ruinAt(2, 2)).reason(), "a test placement holds its space");
        assertEquals(1, ledger.all().size(), "the refused candidate is not recorded");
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
                VolumeSet.of(Box.between(4, 64, -3, 4, 64, -1)), false);
        Candidate inApproach = new Candidate(RUIN, RUIN, 0, 4, 66, -2, Rotation.NONE, VolumeSet.of(Box.between(4, 66, -2, 4, 66, -2)),
                VolumeSet.empty(), new ArrayList<Box>(), VolumeSet.empty(), false);

        PlacementLedger first = ledger();
        first.reserve(withApproach);
        assertEquals(RejectionReason.RESERVED, first.reserve(inApproach).reason(), "a structure may not stand in a recorded entrance route");

        PlacementLedger second = ledger();
        second.reserve(inApproach);
        assertEquals(RejectionReason.RESERVED, second.reserve(withApproach).reason(), "an entrance route may not run through a recorded structure");
    }

    @Test
    void releasedPlacementsFreeTheirSpace() {
        PlacementLedger ledger = ledger();
        Placement first = ledger.reserve(ruinAt(0, 0)).placement();
        ledger.setState(first, PlacementState.RELEASED, "released by test");
        assertTrue(ledger.reserve(ruinAt(2, 2)).reserved());
        assertEquals("released by test", first.stateReason());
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
                VolumeSet.empty(), new ArrayList<Box>(), VolumeSet.empty(), false);
        assertThrows(IllegalArgumentException.class, () -> ledger().reserve(nether));
    }

    @Test
    void savedDataRoundTrips() throws Exception {
        PlacementLedger ledger = ledger();
        Placement p = ledger.reserve(ruinAt(16, 32)).placement();
        ledger.setState(p, PlacementState.SUSPENDED, "world changed");
        ledger.reserve(new Candidate(new ResourceLocation("test:shrine"), new ResourceLocation("test:shrine_variant"), 0, 100, 60, 100,
                Rotation.NONE, VolumeSet.of(Box.ofSize(100, 60, 100, 2, 2, 2)), VolumeSet.empty(), new ArrayList<Box>(), VolumeSet.empty(), true));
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
        assertTrue(good.ledger(0, counter) != null);
        assertNull(good.unreadableReason());
        assertEquals(3L, counter.next(), "ids continue above the highest loaded id even when the counter was lost");

        NBTTagCompound duplicate = saved.copy();
        duplicate.getTagList("placements", 10).getCompoundTagAt(1).setLong("id", 1);
        LedgerData dup = new LedgerData(LedgerData.NAME);
        dup.readFromNBT(duplicate);
        assertNull(dup.ledger(0, ids()));
        assertTrue(dup.unreadableReason().contains("appears twice"), dup.unreadableReason());

        NBTTagCompound empty = saved.copy();
        empty.getTagList("placements", 10).getCompoundTagAt(0).setTag("structure", new net.minecraft.nbt.NBTTagList());
        LedgerData noSpace = new LedgerData(LedgerData.NAME);
        noSpace.readFromNBT(empty);
        assertNull(noSpace.ledger(0, ids()));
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
                VolumeSet.empty(), new ArrayList<Box>(), VolumeSet.empty(), false);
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
}
