package com.mahghuuuls.structureabstractions.ledger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.mahghuuuls.structureabstractions.api.RejectionReason;
import com.mahghuuuls.structureabstractions.api.StructureTypeSpec;
import com.mahghuuuls.structureabstractions.definition.Assembly;
import com.mahghuuuls.structureabstractions.definition.Marker;
import com.mahghuuuls.structureabstractions.geometry.Box;
import com.mahghuuuls.structureabstractions.geometry.Rotation;
import com.mahghuuuls.structureabstractions.geometry.VolumeSet;

import net.minecraft.init.Blocks;
import net.minecraft.init.Bootstrap;
import net.minecraft.nbt.CompressedStreamTools;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.util.ResourceLocation;

/** The saved form with parts, and how saves of release 1.0.0 load. */
class LedgerFormatTest {

    private static final ResourceLocation HALL = new ResourceLocation("test:hall");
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

    /**
     * Saved ledger tags from a game run: {@code release-1.0.0-generated.dat} was written by the
     * published 1.0.0 jar, {@code format5-test-placement.dat} by a development build that writes
     * the same format 5.
     */
    private static NBTTagCompound saved(String name) throws IOException {
        try (InputStream in = LedgerFormatTest.class.getResourceAsStream("/ledger/" + name)) {
            assertNotNull(in, name);
            return CompressedStreamTools.readCompressed(in).getCompoundTag("data");
        }
    }

    /** A body of the given size at y 60 with its minimum corner at x, z, limited as given. */
    private static Candidate body(ResourceLocation type, int x, int z, int sizeX, int sizeZ, OccurrenceLimit limit) {
        return new Candidate(type, type, 0, x, 60, z, Rotation.NONE, VolumeSet.of(Box.ofSize(x, 60, z, sizeX, 6, sizeZ)), VolumeSet.empty(),
                new ArrayList<Box>(), VolumeSet.empty(), NO_SPACING, false, limit);
    }

    @Test
    void partsCoverEveryPopulationAreaTheWrittenSpaceMeets() {
        // The population area of chunk 0, 0 is x and z 8 to 23.
        assertEquals(1, Part.covering(VolumeSet.of(Box.ofSize(8, 60, 8, 16, 4, 16))).size(), "aligned with one population area");
        assertEquals(4, Part.covering(VolumeSet.of(Box.ofSize(9, 60, 9, 16, 4, 16))).size(), "one block off in both directions");
        assertEquals(16, Part.covering(VolumeSet.of(Box.ofSize(8, 60, 8, 64, 4, 64))).size(), "64 by 64 aligned");
        assertEquals(25, Part.covering(VolumeSet.of(Box.ofSize(0, 60, 0, 64, 4, 64))).size(), "64 by 64 not aligned");
        List<Part> negative = Part.covering(VolumeSet.of(Box.ofSize(-10, 60, -30, 2, 4, 2)));
        assertEquals(1, negative.size());
        assertEquals(-2, negative.get(0).chunkX(), "x -10 lies in the area of chunk -2, x -24 to -9");
        assertEquals(-3, negative.get(0).chunkZ(), "z -30 lies in the area of chunk -3, z -40 to -25");
        assertEquals(Box.between(-24, 0, -40, -9, 255, -25), negative.get(0).area());
        // Two boxes in opposite corners of a 3 by 3 area grid meet only those two areas.
        VolumeSet corners = VolumeSet.of(Arrays.asList(Box.ofSize(8, 60, 8, 2, 2, 2), Box.ofSize(54, 60, 54, 2, 2, 2)));
        assertEquals(2, Part.covering(corners).size());
        assertTrue(Part.covering(VolumeSet.empty()).isEmpty());
        Part whole = Part.whole(VolumeSet.of(Box.ofSize(9, 60, 9, 16, 4, 16)), PartState.PENDING);
        assertEquals(0, whole.chunkX(), "a placement built in one step is one part, named by its lowest corner");
        assertEquals(0, whole.chunkZ());
    }

    @Test
    void aReservedPlacementHasItsPartsAndAOneStepPlacementsPartFollowsItsState() {
        PlacementLedger ledger = ledger();
        Placement hall = ledger.reserve(body(HALL, 0, 0, 48, 48, OccurrenceLimit.UNLIMITED).inParts()).placement();
        assertEquals(16, hall.parts().size(), "48 by 48 from x 0 meets four population areas each way");
        assertEquals(16, hall.partsPending());
        assertEquals(0, hall.partsBuilt());
        assertEquals(StructureTypeSpec.PlacementMode.SURFACE, hall.mode());

        Placement small = ledger.reserve(body(new ResourceLocation("test:ruin"), 200, 200, 9, 9, OccurrenceLimit.UNLIMITED)).placement();
        assertEquals(1, small.parts().size());
        Placement test = ledger.reserve(new Candidate(HALL, HALL, 0, 1000, 60, 1000, Rotation.NONE, VolumeSet.of(Box.ofSize(1000, 60, 1000, 16, 4, 16)),
                VolumeSet.empty(), new ArrayList<Box>(), VolumeSet.empty(), NO_SPACING, true)).placement();
        assertEquals(1, test.parts().size(), "a test placement across population areas is still built in one step, as one part");
        ledger.setState(small, PlacementState.UNDER_CONSTRUCTION, "");
        assertEquals(PartState.PENDING, small.parts().get(0).state());
        ledger.setState(small, PlacementState.COMPLETED, "");
        assertEquals(PartState.BUILT, small.parts().get(0).state(), "the part of a placement built in one step follows its state");
        assertEquals(1, small.partsBuilt());
        assertFalse(small.builtInParts());
        assertThrows(IllegalStateException.class, () -> ledger.setPartState(small, small.parts().get(0), PartState.PENDING),
                "the part of a placement built in one step is not set on its own");

        ledger.setState(hall, PlacementState.UNDER_CONSTRUCTION, "");
        assertEquals(16, hall.partsPending(), "the parts of a placement of many parts change only one by one");
        int before = changes;
        ledger.setPartState(hall, hall.parts().get(0), PartState.BUILT);
        assertEquals(before + 1, changes, "a part's change is saved");
        assertEquals(1, hall.partsBuilt());
        assertThrows(IllegalArgumentException.class, () -> ledger.setPartState(hall, small.parts().get(0), PartState.BUILT), "a part of another placement");

        Placement underground = ledger.reserve(body(new ResourceLocation("test:crypt"), 400, 400, 16, 16, OccurrenceLimit.UNLIMITED)
                .underground(StructureTypeSpec.DEFAULT_SHELL, StructureTypeSpec.DEFAULT_COVER).inParts()).placement();
        assertEquals(StructureTypeSpec.PlacementMode.UNDERGROUND, underground.mode());
        assertEquals(4, underground.parts().size());

        // An underground placement inside one population area with its shell has one part, and is still built in parts.
        Placement single = ledger.reserve(body(new ResourceLocation("test:crypt"), 601, 601, 8, 8, OccurrenceLimit.UNLIMITED)
                .underground(StructureTypeSpec.DEFAULT_SHELL, StructureTypeSpec.DEFAULT_COVER)).placement();
        assertTrue(single.builtInParts(), "every underground placement is built in parts");
        assertEquals(1, single.parts().size());
        // At 600, 600 its shell reaches x and z 599, in the population areas west and north: a part checks each of them.
        Placement edge = ledger.reserve(body(new ResourceLocation("test:crypt"), 600, 700, 8, 8, OccurrenceLimit.UNLIMITED)
                .underground(StructureTypeSpec.DEFAULT_SHELL, StructureTypeSpec.DEFAULT_COVER)).placement();
        assertEquals(2, edge.parts().size(), "the area of its space and the area of its shell's west column");
        ledger.setPartState(single, single.parts().get(0), PartState.BUILT);
        ledger.setState(single, PlacementState.UNDER_CONSTRUCTION, "");
        assertEquals(PartState.BUILT, single.parts().get(0).state(), "a change of the placement's state leaves its built part as it is");
        ledger.setState(single, PlacementState.SUSPENDED, "world changed");
        assertEquals(PartState.BUILT, single.parts().get(0).state());
    }

    @Test
    void anUnfinishedPlacementKeepsItsSlot() {
        PlacementLedger ledger = ledger();
        OccurrenceLimit unique = OccurrenceLimit.of(1, true);
        Placement first = ledger.reserve(body(HALL, 0, 0, 48, 48, unique).inParts()).placement();
        ledger.setState(first, PlacementState.UNDER_CONSTRUCTION, "");
        ledger.setPartState(first, first.parts().get(0), PartState.BUILT);
        ledger.setPartState(first, first.parts().get(1), PartState.BUILT);
        assertEquals(14, first.partsPending());
        assertEquals(RejectionReason.LIMIT, ledger.reserve(body(HALL, 1000, 1000, 48, 48, unique)).reason(),
                "no second placement of a unique type while the first has pending parts");
        ledger.setPartState(first, first.parts().get(2), PartState.FAILED);
        ledger.setState(first, PlacementState.SUSPENDED, "world changed");
        assertEquals(RejectionReason.LIMIT, ledger.reserve(body(HALL, 1000, 1000, 48, 48, unique)).reason(), "nor while it is suspended");
        ledger.release(first);
        assertTrue(ledger.reserve(body(HALL, 1000, 1000, 48, 48, unique)).reserved(), "an operator's release frees the slot");
    }

    @Test
    void eachCandidateIsDecidedOnce() {
        PlacementLedger ledger = ledger();
        ResourceLocation crypt = new ResourceLocation("test:crypt");
        assertFalse(ledger.decided().decided(HALL, 5, -7));
        assertTrue(ledger.markDecided(HALL, 5, -7));
        assertEquals(1, changes);
        assertFalse(ledger.markDecided(HALL, 5, -7), "a candidate is decided once");
        assertEquals(1, changes, "a second mark changes nothing");
        assertTrue(ledger.decided().decided(HALL, 5, -7));
        assertFalse(ledger.decided().decided(crypt, 5, -7), "each type has its own candidates");
        assertFalse(ledger.decided().decided(HALL, 5, -6));
        // Region borders, both signs.
        int[][] chunks = {{31, 31}, {32, 32}, {-1, -1}, {-32, -32}, {-33, 0}, {1000, -1000}};
        for (int[] c : chunks) {
            assertTrue(ledger.markDecided(crypt, c[0], c[1]), Arrays.toString(c));
        }
        for (int[] c : chunks) {
            assertTrue(ledger.decided().decided(crypt, c[0], c[1]), Arrays.toString(c));
            assertFalse(ledger.decided().decided(crypt, c[0] + 1, c[1]), Arrays.toString(c));
        }
        assertEquals(1 + chunks.length, ledger.decided().count());
    }

    @Test
    void queuedHandoffsWaitAndAreHandedOffOnce() {
        PlacementLedger ledger = ledger();
        Placement hall = ledger.reserve(body(HALL, 0, 0, 48, 48, OccurrenceLimit.UNLIMITED)).placement();
        assertThrows(IllegalStateException.class, () -> ledger.queueHandoff(hall, "loot", 1, 2), "only a completed placement hands off");
        ledger.setState(hall, PlacementState.COMPLETED, "");
        ledger.queueHandoff(hall, "loot", 1, 2);
        ledger.queueHandoff(hall, "loot", 1, 2);
        ledger.queueHandoff(hall, "spawner", 2, 2);
        assertEquals(2, hall.pendingHandoffs().size(), "a marker is queued once");
        assertTrue(ledger.claimQueuedMarker(hall, "loot"));
        assertFalse(ledger.claimQueuedMarker(hall, "loot"), "and handed off once");
        assertEquals(1, hall.pendingHandoffs().size());
        assertEquals("spawner", hall.pendingHandoffs().get(0).marker());
        ledger.queueHandoff(hall, "loot", 1, 2);
        assertEquals(1, hall.pendingHandoffs().size(), "a marker already handed off is not queued again");
        ledger.setState(hall, PlacementState.SUSPENDED, "broken");
        assertThrows(IllegalStateException.class, () -> ledger.claimQueuedMarker(hall, "spawner"));
        assertEquals(1, hall.pendingHandoffs().size(), "a refused claim keeps the queued marker");
    }

    @Test
    void unbuiltPartsAndQueuedMarkersAreFoundByArea() throws Exception {
        PlacementLedger ledger = ledger();
        Placement hall = ledger.reserve(body(HALL, 8, 8, 32, 32, OccurrenceLimit.UNLIMITED).inParts()).placement();
        assertEquals(4, hall.parts().size(), "32 by 32 aligned with population areas meets 2 by 2");
        assertEquals(Collections.singletonList(hall), ledger.unbuiltPartsIn(0, 0));
        assertEquals(Collections.singletonList(hall), ledger.unbuiltPartsIn(1, 1));
        assertTrue(ledger.unbuiltPartsIn(2, 2).isEmpty());
        Placement small = ledger.reserve(body(new ResourceLocation("test:ruin"), 200, 200, 9, 9, OccurrenceLimit.UNLIMITED)).placement();
        assertTrue(ledger.unbuiltPartsIn(Box.populationAreaChunk(200), Box.populationAreaChunk(200)).isEmpty(),
                "a placement built in one step is never built by parts");
        ledger.setPartState(hall, hall.part(0, 0), PartState.BUILT);
        assertTrue(ledger.unbuiltPartsIn(0, 0).isEmpty(), "a written part leaves the index");
        ledger.setPartState(hall, hall.part(1, 1), PartState.FAILED);
        assertEquals(Collections.singletonList(hall), ledger.unbuiltPartsIn(1, 1), "a failed part stays in the index, so it stays watched");
        assertTrue(ledger.recordPartChange(hall, hall.part(1, 1), "a player placed minecraft:dirt at 31 62 31"), "a failed part takes a change");
        assertEquals(1, ledger.withPendingParts());

        assertTrue(ledger.recordPartChange(hall, hall.part(1, 0), "a player placed minecraft:chest at 30 61 10"));
        assertFalse(ledger.recordPartChange(hall, hall.part(0, 0), "a written part takes no change"));
        PlacementLedger loaded = new PlacementLedger(0, ids(), () -> { });
        LedgerCodec.read(LedgerCodec.write(ledger), loaded);
        Placement h = loaded.get(hall.id());
        assertEquals("a player placed minecraft:chest at 30 61 10", h.part(1, 0).change(), "a recorded change is saved");
        assertEquals(Collections.singletonList(h), loaded.unbuiltPartsIn(1, 0), "the index is rebuilt on load");
        assertTrue(loaded.unbuiltPartsIn(0, 0).isEmpty());
        assertEquals(Collections.singletonList(h), loaded.unbuiltPartsIn(1, 1), "a failed part is indexed on load");

        for (Part part : hall.parts()) {
            if (part.state() == PartState.PENDING) {
                ledger.setPartState(hall, part, PartState.BUILT);
            }
        }
        ledger.setState(hall, PlacementState.COMPLETED, "");
        assertEquals(0, ledger.withPendingParts());
        ledger.queueHandoff(hall, "loot", 3, 4);
        assertEquals(Collections.singletonList(hall), ledger.queuedHandoffsIn(3, 4));
        ledger.claimQueuedMarker(hall, "loot");
        assertTrue(ledger.queuedHandoffsIn(3, 4).isEmpty(), "a handed-off marker leaves the index");
        assertTrue(small.parts().size() == 1);
    }

    @Test
    void theRulesThatHoldAtAnyHeight() {
        PlacementLedger ledger = ledger();
        SpacingRule wide = SpacingRule.of(16, null, Collections.<String>emptySet());
        Candidate first = new Candidate(HALL, HALL, 0, 0, 60, 0, Rotation.NONE, VolumeSet.of(Box.ofSize(0, 60, 0, 32, 6, 32)), VolumeSet.empty(),
                new ArrayList<Box>(), VolumeSet.empty(), wide, false, OccurrenceLimit.of(2, true));
        ledger.reserve(first.inParts());
        Candidate near = new Candidate(HALL, HALL, 0, 40, 0, 0, Rotation.NONE, VolumeSet.of(Box.ofSize(40, 0, 0, 32, 6, 32)), VolumeSet.empty(),
                new ArrayList<Box>(), VolumeSet.empty(), wide, false, OccurrenceLimit.of(2, true));
        assertEquals(RejectionReason.SPACING, ledger.refusalAtAnyHeight(near), "7 empty columns at any height, under 16");
        Candidate above = new Candidate(HALL, HALL, 0, 10, 0, 10, Rotation.NONE, VolumeSet.of(Box.ofSize(10, 0, 10, 32, 6, 32)), VolumeSet.empty(),
                new ArrayList<Box>(), VolumeSet.empty(), wide, false, OccurrenceLimit.of(2, true));
        assertNull(ledger.refusalAtAnyHeight(above), "shared columns depend on the height; left to the full rules");
        Candidate far = new Candidate(HALL, HALL, 0, 400, 0, 400, Rotation.NONE, VolumeSet.of(Box.ofSize(400, 0, 400, 32, 6, 32)), VolumeSet.empty(),
                new ArrayList<Box>(), VolumeSet.empty(), wide, false, OccurrenceLimit.of(1, true));
        assertEquals(RejectionReason.LIMIT, ledger.refusalAtAnyHeight(far));
        assertEquals(1, ledger.all().size(), "nothing is recorded");
    }

    @Test
    void theFormatWithPartsRoundTrips() throws Exception {
        PlacementLedger ledger = ledger();
        Placement hall = ledger.reserve(body(HALL, -40, 100, 64, 64, OccurrenceLimit.UNLIMITED).inParts()).placement();
        ledger.setState(hall, PlacementState.UNDER_CONSTRUCTION, "");
        ledger.setPartState(hall, hall.parts().get(3), PartState.BUILT);
        ledger.setPartState(hall, hall.parts().get(7), PartState.FAILED);
        Placement crypt = ledger.reserve(body(new ResourceLocation("test:crypt"), 500, 500, 16, 16, OccurrenceLimit.UNLIMITED)
                .underground(2, 5).inParts()).placement();
        ledger.setState(crypt, PlacementState.COMPLETED, "");
        ledger.queueHandoff(crypt, "loot", 31, 31);
        ledger.queueHandoff(crypt, new Marker("chest", -3, 40, 500, 2));
        ledger.markDecided(HALL, -3, 6);
        ledger.markDecided(HALL, 40, 40);
        NBTTagCompound saved = LedgerCodec.write(ledger);
        assertEquals(6, saved.getInteger("format"));

        PlacementLedger loaded = new PlacementLedger(0, ids(), () -> { });
        LedgerCodec.read(saved, loaded);
        Placement h = loaded.get(hall.id());
        assertEquals(hall.parts().size(), h.parts().size());
        for (int i = 0; i < hall.parts().size(); i++) {
            assertEquals(hall.parts().get(i).chunkX(), h.parts().get(i).chunkX());
            assertEquals(hall.parts().get(i).chunkZ(), h.parts().get(i).chunkZ());
            assertEquals(hall.parts().get(i).state(), h.parts().get(i).state());
        }
        assertEquals(1, h.partsBuilt());
        assertEquals(1, h.countParts(PartState.FAILED));
        assertEquals(StructureTypeSpec.PlacementMode.SURFACE, h.mode());
        Placement c = loaded.get(crypt.id());
        assertEquals(StructureTypeSpec.PlacementMode.UNDERGROUND, c.mode());
        assertEquals(2, c.planShell(), "the shell it was approved with is kept");
        assertEquals(5, c.planCover(), "the cover it was approved with is kept");
        assertEquals(2, loaded.widestShell(), "the ledger knows the widest shell it holds");
        assertEquals(2, c.pendingHandoffs().size());
        assertNull(c.pendingHandoffs().get(0).placed(), "only its template knows where it lies");
        Marker chest = c.pendingHandoffs().get(1).placed();
        assertEquals("chest -3 40 500 2", chest.name() + " " + chest.x() + " " + chest.y() + " " + chest.z() + " " + chest.facingIndex());
        assertEquals("-1 31", c.pendingHandoffs().get(1).chunkX() + " " + c.pendingHandoffs().get(1).chunkZ());
        assertEquals("loot", c.pendingHandoffs().get(0).marker());
        assertEquals(31, c.pendingHandoffs().get(0).chunkX());
        assertTrue(loaded.decided().decided(HALL, -3, 6));
        assertTrue(loaded.decided().decided(HALL, 40, 40));
        assertEquals(2, loaded.decided().count());
        assertEquals(saved, LedgerCodec.write(loaded), "what is read is written back unchanged");
    }

    private static final ResourceLocation ISLE = new ResourceLocation("test:isle");

    @Test
    void onlyAFileWithASkyPlacementIsInTheNewFormat() throws Exception {
        PlacementLedger ledger = ledger();
        ledger.reserve(body(HALL, 0, 0, 48, 48, OccurrenceLimit.UNLIMITED).inParts());
        NBTTagCompound before = LedgerCodec.write(ledger);
        assertEquals(6, before.getInteger("format"));
        assertFalse(before.getTagList("placements", 10).getCompoundTagAt(0).hasKey("sky"));
        Placement isle = ledger.reserve(body(ISLE, 200, 200, 16, 16, OccurrenceLimit.UNLIMITED).sky(new AirSettings(120, 200, 40))).placement();
        assertTrue(isle.builtInParts());
        NBTTagCompound mixed = LedgerCodec.write(ledger);
        assertEquals(7, mixed.getInteger("format"));
        assertEquals(before.getTagList("placements", 10).getCompoundTagAt(0), mixed.getTagList("placements", 10).getCompoundTagAt(0),
                "the entry of another placement does not change");

        PlacementLedger loaded = new PlacementLedger(0, ids(), () -> { });
        LedgerCodec.read(mixed, loaded);
        Placement p = loaded.get(isle.id());
        assertEquals(StructureTypeSpec.PlacementMode.SKY, p.mode());
        assertEquals(120, p.air().minY());
        assertEquals(200, p.air().maxY());
        assertEquals(40, p.air().freeDistance());
        assertEquals(mixed, LedgerCodec.write(loaded), "what is read is written back unchanged");
        ledger.setState(isle, PlacementState.SUSPENDED, "test");
        ledger.release(isle);
        assertEquals(7, LedgerCodec.write(ledger).getInteger("format"), "a released one is still in the file");

        NBTTagCompound old = mixed.copy();
        old.setInteger("format", 6);
        assertRefused(old);
        NBTTagCompound unset = mixed.copy();
        unset.getTagList("placements", 10).getCompoundTagAt(1).removeTag("sky");
        assertRefused(unset);
        NBTTagCompound oneStep = mixed.copy();
        oneStep.getTagList("placements", 10).getCompoundTagAt(1).setBoolean("inParts", false);
        assertRefused(oneStep);
    }

    @Test
    void aFileWithAPlacementWithoutSkyLightIsInTheNewestFormat() throws Exception {
        PlacementLedger ledger = ledger();
        ledger.reserve(body(HALL, 0, 0, 48, 48, OccurrenceLimit.UNLIMITED).inParts());
        ledger.reserve(body(ISLE, 200, 200, 16, 16, OccurrenceLimit.UNLIMITED).sky(new AirSettings(120, 200, 40)));
        NBTTagCompound before = LedgerCodec.write(ledger);
        assertEquals(7, before.getInteger("format"));
        Placement deep = ledger.reserve(body(HALL, 400, 400, 16, 16, OccurrenceLimit.UNLIMITED).withoutSkyLight().underground(1, 4)).placement();
        assertTrue(deep.noSkyLight(), "every later form of the candidate keeps it");
        NBTTagCompound newest = LedgerCodec.write(ledger);
        assertEquals(8, newest.getInteger("format"));
        for (int i = 0; i < 2; i++) {
            assertEquals(before.getTagList("placements", 10).getCompoundTagAt(i), newest.getTagList("placements", 10).getCompoundTagAt(i),
                    "the entry of another placement does not change");
        }
        PlacementLedger loaded = new PlacementLedger(-1, ids(), () -> { });
        LedgerCodec.read(newest, loaded);
        assertTrue(loaded.get(deep.id()).noSkyLight());
        assertEquals(newest, LedgerCodec.write(loaded), "what is read is written back unchanged");
        NBTTagCompound old = newest.copy();
        old.setInteger("format", 7);
        assertRefused(old);
    }

    @Test
    void aCeilingIsReadBackWithItsRangeInTheNewestFormat() throws Exception {
        PlacementLedger ledger = ledger();
        ledger.reserve(body(HALL, 0, 0, 48, 48, OccurrenceLimit.UNLIMITED).inParts());
        Placement nest = ledger.reserve(body(ISLE, 200, 200, 16, 16, OccurrenceLimit.UNLIMITED).ceiling(new AirSettings(32, 120, 4))).placement();
        assertTrue(nest.builtInParts());
        NBTTagCompound saved = LedgerCodec.write(ledger);
        assertEquals(8, saved.getInteger("format"));
        PlacementLedger loaded = new PlacementLedger(0, ids(), () -> { });
        LedgerCodec.read(saved, loaded);
        Placement p = loaded.get(nest.id());
        assertEquals(StructureTypeSpec.PlacementMode.CEILING, p.mode());
        assertEquals("[32, 120, 4]", java.util.Arrays.asList(p.air().minY(), p.air().maxY(), p.air().freeDistance()).toString());
        assertEquals(saved, LedgerCodec.write(loaded), "what is read is written back unchanged");
        NBTTagCompound unset = saved.copy();
        unset.getTagList("placements", 10).getCompoundTagAt(1).removeTag("sky");
        assertRefused(unset);
    }

    @Test
    void whatABuildAddsBesideItsTemplateIsReadBack() throws Exception {
        Bootstrap.register();
        SiteWork work = new SiteWork();
        work.add(201, 203, 70, 73, Blocks.PLANKS.getStateFromMeta(4));
        work.add(202, 203, 70, 70, Blocks.STONEBRICK.getDefaultState());
        work.add(-3, -203, 255, 255, Blocks.PLANKS.getStateFromMeta(4));
        PlacementLedger ledger = ledger();
        // On the ground, so that only the added blocks ask for the newest format.
        Placement hall = ledger.reserve(body(HALL, 0, 0, 48, 48, OccurrenceLimit.UNLIMITED).withWork(work, null).inParts()).placement();
        work.add(0, 0, 1, 1, Blocks.STONE.getDefaultState());
        assertEquals(6, hall.work().size(), "the placement has a record of its own");
        NBTTagCompound saved = LedgerCodec.write(ledger);
        assertEquals(8, saved.getInteger("format"));
        PlacementLedger loaded = new PlacementLedger(0, ids(), () -> { });
        LedgerCodec.read(saved, loaded);
        List<String> read = new ArrayList<>();
        loaded.get(hall.id()).work().in(Box.between(0, 0, 0, 999, 0, 999), (box, state) -> read.add(box.minX() + " " + box.minY() + "-" + box.maxY() + " "
                + box.minZ() + " " + state.getBlock().getMetaFromState(state)));
        assertEquals("[201 70-73 203 4, 202 70-70 203 0]", read.toString());
        assertEquals(saved, LedgerCodec.write(loaded), "what is read is written back unchanged");
        NBTTagCompound older = saved.copy();
        older.setInteger("format", 7);
        assertRefused(older);
        for (int[] broken : new int[][] {{1, 1, 70, 73}, {1, 1, 73, 70, 0}, {1, 1, 70, 256, 0}, {1, 1, 70, 73, 2}, {1, 1, 70, 73, -1}}) {
            NBTTagCompound wrong = saved.copy();
            wrong.getTagList("placements", 10).getCompoundTagAt(0).getCompoundTag("work").setIntArray("added", broken);
            assertRefused(wrong);
        }
        for (int[] broken : new int[][] {{1, 2, 3, 1, 2}, {1, -1, 3, 1, 2, 3}, {1, 2, 3, 1, 256, 3}}) {
            NBTTagCompound wrong = saved.copy();
            wrong.getTagList("placements", 10).getCompoundTagAt(0).getCompoundTag("work").setIntArray("dug", broken);
            assertRefused(wrong);
        }
        NBTTagCompound unknown = saved.copy();
        NBTTagCompound way = new NBTTagCompound();
        way.setString("kind", "SEWER");
        unknown.getTagList("placements", 10).getCompoundTagAt(0).setTag("way", way);
        assertRefused(unknown);
    }

    @Test
    void whatATemplateWasMadeOfIsReadBack() throws Exception {
        Assembly made = Assembly.opened(new Assembly.Piece(HALL, Assembly.Source.PACK, -5L, Arrays.asList("front", "back")));
        PlacementLedger ledger = ledger();
        Placement hall = ledger.reserve(body(HALL, 0, 0, 9, 9, OccurrenceLimit.UNLIMITED).withAssembly(made)).placement();
        ledger.reserve(body(HALL, 200, 0, 9, 9, OccurrenceLimit.UNLIMITED));
        NBTTagCompound saved = LedgerCodec.write(ledger);
        assertEquals(8, saved.getInteger("format"), "an older release would build it with its doors closed");
        assertFalse(saved.getTagList("placements", 10).getCompoundTagAt(1).hasKey("pieces"));
        PlacementLedger loaded = new PlacementLedger(0, ids(), () -> { });
        LedgerCodec.read(saved, loaded);
        assertEquals(made, loaded.get(hall.id()).assembly());
        assertEquals(saved, LedgerCodec.write(loaded));
        for (String tag : new String[] {"source", "template"}) {
            NBTTagCompound wrong = saved.copy();
            wrong.getTagList("placements", 10).getCompoundTagAt(0).getTagList("pieces", 10).getCompoundTagAt(0).removeTag(tag);
            assertRefused(wrong);
        }
        NBTTagCompound none = saved.copy();
        none.getTagList("placements", 10).getCompoundTagAt(0).setTag("pieces", new NBTTagList());
        assertRefused(none);
        NBTTagCompound two = saved.copy();
        NBTTagList pieces = two.getTagList("placements", 10).getCompoundTagAt(0).getTagList("pieces", 10);
        pieces.appendTag(pieces.getCompoundTagAt(0).copy());
        assertRefused(two);
    }

    @Test
    void thePlaceAndTheTurnOfEveryPieceAreReadBack() throws Exception {
        List<String> shut = Arrays.asList();
        Assembly made = Assembly.of(Arrays.asList(new Assembly.Piece(HALL, Assembly.Source.JAR, 7L, shut, 1, 2, 3, Rotation.CLOCKWISE_90, true),
                new Assembly.Piece(HALL, Assembly.Source.JAR, 7L, Arrays.asList("front"), 40, 5, 60, Rotation.CLOCKWISE_180, false)));
        PlacementLedger ledger = ledger();
        Placement hall = ledger.reserve(body(HALL, 0, 0, 9, 9, OccurrenceLimit.UNLIMITED).withAssembly(made)).placement();
        PlacementLedger loaded = new PlacementLedger(0, ids(), () -> { });
        LedgerCodec.read(LedgerCodec.write(ledger), loaded);
        assertEquals(made, loaded.get(hall.id()).assembly());
    }

    @Test
    void aShipIsReadBackWithItsWaterDepthAndNeedsTheNewestFormat() throws Exception {
        PlacementLedger ledger = ledger();
        Placement ship = ledger.reserve(body(ISLE, 200, 300, 20, 9, OccurrenceLimit.UNLIMITED).ship(7)).placement();
        NBTTagCompound saved = LedgerCodec.write(ledger);
        assertEquals(8, saved.getInteger("format"));
        PlacementLedger later = new PlacementLedger(0, ids(), () -> { });
        LedgerCodec.read(saved, later);
        Placement p = later.get(ship.id());
        assertEquals(StructureTypeSpec.PlacementMode.SHIP, p.mode());
        assertEquals(7, p.planWaterDepth());
        assertTrue(p.builtInParts());
    }

    @Test
    void aCoastIsReadBackAndNeedsTheNewestFormat() throws Exception {
        PlacementLedger ledger = ledger();
        Placement coast = ledger.reserve(body(ISLE, 200, 300, 20, 9, OccurrenceLimit.UNLIMITED).withPlanSettings(5, 7, false, true).coast()).placement();
        NBTTagCompound saved = LedgerCodec.write(ledger);
        assertEquals(8, saved.getInteger("format"));
        PlacementLedger later = new PlacementLedger(0, ids(), () -> { });
        LedgerCodec.read(saved, later);
        Placement p = later.get(coast.id());
        assertEquals(StructureTypeSpec.PlacementMode.COAST, p.mode());
        assertEquals("5 7", p.planGroundVariation() + " " + p.planFoundationDepth());
        assertTrue(p.builtInParts());
        PlacementLedger hills = ledger();
        Placement gate = hills.reserve(body(ISLE, 200, 300, 20, 9, OccurrenceLimit.UNLIMITED).withPlanSettings(0, 6, false, false).mountainSide()).placement();
        saved = LedgerCodec.write(hills);
        assertEquals(8, saved.getInteger("format"));
        later = new PlacementLedger(0, ids(), () -> { });
        LedgerCodec.read(saved, later);
        assertEquals(StructureTypeSpec.PlacementMode.MOUNTAIN_SIDE, later.get(gate.id()).mode());
        assertEquals(6, later.get(gate.id()).planFoundationDepth());
        PlacementLedger gaps = ledger();
        Placement bridge = gaps.reserve(body(ISLE, 200, 300, 20, 9, OccurrenceLimit.UNLIMITED).withPlanSettings(3, 5, false, false).bridge()).placement();
        saved = LedgerCodec.write(gaps);
        assertEquals(8, saved.getInteger("format"));
        later = new PlacementLedger(0, ids(), () -> { });
        LedgerCodec.read(saved, later);
        assertEquals(StructureTypeSpec.PlacementMode.BRIDGE, later.get(bridge.id()).mode());
        assertTrue(later.get(bridge.id()).builtInParts());
    }

    @Test
    void aSlopeIsReadBackAndNeedsTheNewestFormat() throws Exception {
        PlacementLedger ledger = ledger();
        Placement inn = ledger.reserve(body(ISLE, 200, 300, 20, 9, OccurrenceLimit.UNLIMITED).withPlanSettings(5, 7, false, false).inParts().withSlope(4)).placement();
        Placement plain = ledger.reserve(body(ISLE, 600, 300, 20, 9, OccurrenceLimit.UNLIMITED).inParts()).placement();
        NBTTagCompound saved = LedgerCodec.write(ledger);
        assertEquals(8, saved.getInteger("format"), "also while nothing was added yet");
        PlacementLedger later = new PlacementLedger(0, ids(), () -> { });
        LedgerCodec.read(saved, later);
        assertEquals("4 0", later.get(inn.id()).slope() + " " + later.get(plain.id()).slope());
        for (int wrong : new int[] {-1, 33}) {
            NBTTagCompound broken = saved.copy();
            broken.getTagList("placements", 10).getCompoundTagAt(0).setInteger("slope", wrong);
            assertThrows(LedgerCodec.UnreadableLedgerException.class, () -> LedgerCodec.read(broken, new PlacementLedger(0, ids(), () -> { })));
        }
        NBTTagCompound old = saved.copy();
        old.setInteger("format", 7);
        assertThrows(LedgerCodec.UnreadableLedgerException.class, () -> LedgerCodec.read(old, new PlacementLedger(0, ids(), () -> { })));
    }

    @Test
    void anIslandIsReadBackWithItsSeaFloor() throws Exception {
        PlacementLedger ledger = ledger();
        IslandRecord record = new IslandRecord(5, 40, new ResourceLocation("minecraft:planks"), 4, Box.ofSize(200, 0, 300, 20, 1, 9));
        record.fillFrom(203, 301, 41);
        record.fillFrom(219, 308, 200);
        Placement isle = ledger.reserve(body(ISLE, 200, 300, 20, 9, OccurrenceLimit.UNLIMITED).island(record)).placement();
        record.fillFrom(203, 301, 7);
        assertEquals(41, isle.island().lowest(203, 301), "the placement has heights of its own");
        assertTrue(isle.builtInParts());
        NBTTagCompound saved = LedgerCodec.write(ledger);
        assertEquals(7, saved.getInteger("format"));
        PlacementLedger loaded = new PlacementLedger(0, ids(), () -> { });
        LedgerCodec.read(saved, loaded);
        Placement p = loaded.get(isle.id());
        assertEquals(StructureTypeSpec.PlacementMode.ISLAND, p.mode());
        assertEquals("water depth 5 to 40, fill minecraft:planks 4", p.island().toString());
        assertEquals(41, p.island().lowest(203, 301));
        assertEquals(200, p.island().lowest(219, 308));
        assertEquals(IslandRecord.NONE, p.island().lowest(204, 301));
        assertEquals(saved, LedgerCodec.write(loaded), "what is read is written back unchanged");
        IslandRecord floor = new IslandRecord(5, 40, new ResourceLocation("minecraft:planks"), 4, Box.ofSize(204, 0, 301, 1, 1, 1));
        floor.fillFrom(204, 301, 33);
        assertNull(loaded.recordSeaFloor(p, floor, VolumeSet.empty()));
        PlacementLedger later = new PlacementLedger(0, ids(), () -> { });
        LedgerCodec.read(LedgerCodec.write(loaded), later);
        assertEquals(33, later.get(isle.id()).island().lowest(204, 301), "a floor found after the last save is in the next one");
        assertEquals(41, later.get(isle.id()).island().lowest(203, 301));
        for (int[] columns : new int[][] {{200, 300, 20, 10}, {200, 300, 19, 9}, {200, 300, 1 << 20, 1 << 11}, {200, 300, -20, -9}}) {
            NBTTagCompound other = saved.copy();
            other.getTagList("placements", 10).getCompoundTagAt(0).getCompoundTag("island").setIntArray("columns", columns);
            assertRefused(other);
        }
        for (String tag : new String[] {"depth", "block", "columns", "lowest"}) {
            NBTTagCompound unset = saved.copy();
            unset.getTagList("placements", 10).getCompoundTagAt(0).getCompoundTag("island").removeTag(tag);
            assertRefused(unset);
        }
        NBTTagCompound old = saved.copy();
        old.setInteger("format", 6);
        assertRefused(old);
    }

    @Test
    void brokenPartsAreRefused() throws Exception {
        PlacementLedger source = ledger();
        source.reserve(body(HALL, 0, 0, 48, 48, OccurrenceLimit.UNLIMITED).inParts());
        source.markDecided(HALL, 1, 1);
        NBTTagCompound good = LedgerCodec.write(source);

        NBTTagCompound noParts = good.copy();
        noParts.getTagList("placements", 10).getCompoundTagAt(0).setTag("parts", new NBTTagList());
        assertRefused(noParts);
        NBTTagCompound twice = good.copy();
        NBTTagList parts = twice.getTagList("placements", 10).getCompoundTagAt(0).getTagList("parts", 10);
        parts.appendTag(parts.getCompoundTagAt(0).copy());
        assertRefused(twice);
        NBTTagCompound state = good.copy();
        state.getTagList("placements", 10).getCompoundTagAt(0).getTagList("parts", 10).getCompoundTagAt(0).setString("state", "HALF");
        assertRefused(state);
        NBTTagCompound mode = good.copy();
        mode.getTagList("placements", 10).getCompoundTagAt(0).setString("mode", "FLOATING");
        assertRefused(mode);
        NBTTagCompound bits = good.copy();
        bits.getTagList("decided", 10).getCompoundTagAt(0).setIntArray("bits", new int[3]);
        assertRefused(bits);
        NBTTagCompound newer = good.copy();
        newer.setInteger("format", LedgerCodec.FORMAT + 1);
        assertRefused(newer);
        NBTTagCompound repeated = good.copy();
        repeated.getTagList("decided", 10).appendTag(repeated.getTagList("decided", 10).getCompoundTagAt(0).copy());
        assertRefused(repeated);
        NBTTagCompound unsaid = good.copy();
        unsaid.getTagList("placements", 10).getCompoundTagAt(0).removeTag("inParts");
        assertRefused(unsaid);

        PlacementLedger oneStep = ledger();
        oneStep.reserve(body(new ResourceLocation("test:ruin"), 8, 8, 9, 9, OccurrenceLimit.UNLIMITED));
        oneStep.reserve(body(new ResourceLocation("test:crypt"), 200, 200, 8, 8, OccurrenceLimit.UNLIMITED)
                .underground(StructureTypeSpec.DEFAULT_SHELL, StructureTypeSpec.DEFAULT_COVER));
        NBTTagCompound small = LedgerCodec.write(oneStep);
        LedgerCodec.read(small, new PlacementLedger(0, ids(), () -> { }));
        NBTTagCompound drifted = small.copy();
        drifted.getTagList("placements", 10).getCompoundTagAt(0).getTagList("parts", 10).getCompoundTagAt(0).setString("state", "BUILT");
        PlacementLedger followed = new PlacementLedger(0, ids(), () -> { });
        LedgerCodec.read(drifted, followed);
        assertEquals(PartState.PENDING, followed.all().iterator().next().parts().get(0).state(),
                "the part of a placement built in one step is set from its state, whatever was saved");
        NBTTagCompound undergroundOneStep = small.copy();
        undergroundOneStep.getTagList("placements", 10).getCompoundTagAt(1).setBoolean("inParts", false);
        assertRefused(undergroundOneStep);
        NBTTagCompound twoParts = small.copy();
        NBTTagList smallParts = twoParts.getTagList("placements", 10).getCompoundTagAt(0).getTagList("parts", 10);
        NBTTagCompound other = smallParts.getCompoundTagAt(0).copy();
        other.setIntArray("chunk", new int[] {5, 5});
        smallParts.appendTag(other);
        assertRefused(twoParts);
    }

    private void assertRefused(NBTTagCompound saved) {
        assertThrows(LedgerCodec.UnreadableLedgerException.class, () -> LedgerCodec.read(saved, new PlacementLedger(0, ids(), () -> { })));
    }

    @Test
    void aSaveOfRelease100LoadsWithOnePartPerPlacement() throws Exception {
        NBTTagCompound saved = saved("release-1.0.0-generated.dat");
        assertEquals(5, saved.getInteger("format"), "release 1.0.0 writes format 5");
        PlacementLedger loaded = new PlacementLedger(0, ids(), () -> { });
        LedgerCodec.read(saved, loaded);
        assertEquals(42, loaded.all().size());
        for (Placement p : loaded.all()) {
            assertEquals(PlacementState.COMPLETED, p.state());
            assertEquals(1, p.parts().size(), "placement " + p.id() + " fits one population area");
            assertEquals(PartState.BUILT, p.parts().get(0).state());
            assertEquals(StructureTypeSpec.PlacementMode.SURFACE, p.mode());
            assertFalse(p.builtInParts());
            Box area = p.parts().get(0).area();
            Box occupied = p.occupied().bounds();
            assertTrue(area.minX() <= occupied.minX() && occupied.maxX() <= area.maxX() && area.minZ() <= occupied.minZ()
                    && occupied.maxZ() <= area.maxZ(), "placement " + p.id() + " lies in its part's population area");
            assertTrue(p.pendingHandoffs().isEmpty());
        }
        assertEquals(0, loaded.decided().count());

        NBTTagCompound written = LedgerCodec.write(loaded);
        assertEquals(6, written.getInteger("format"), "a save writes the format with parts");
        PlacementLedger again = new PlacementLedger(0, ids(), () -> { });
        LedgerCodec.read(written, again);
        assertEquals(42, again.all().size());
        // Every field of release 1.0.0 is kept as it was read.
        NBTTagList before = saved.getTagList("placements", 10);
        NBTTagList after = written.getTagList("placements", 10);
        for (int i = 0; i < before.tagCount(); i++) {
            NBTTagCompound b = before.getCompoundTagAt(i);
            NBTTagCompound a = after.getCompoundTagAt(i);
            for (String key : b.getKeySet()) {
                assertEquals(b.getTag(key), a.getTag(key), "placement " + b.getLong("id") + " key " + key);
            }
        }
    }

    @Test
    void aTestPlacementAndExternalsInFormat5LoadToo() throws Exception {
        NBTTagCompound saved = saved("format5-test-placement.dat");
        PlacementLedger loaded = new PlacementLedger(0, ids(), () -> { });
        LedgerCodec.read(saved, loaded);
        assertEquals(1, loaded.all().size());
        Placement p = loaded.all().iterator().next();
        assertTrue(p.test());
        assertNotNull(p.clash(), "the clash watch of release 1.0.0 is kept");
        assertEquals(1, p.parts().size());
        assertEquals(saved.getTagList("externals", 10).tagCount(), loaded.externals().size());
        assertEquals(saved.getTagList("externals", 10), LedgerCodec.write(loaded).getTagList("externals", 10));
    }

    @Test
    void anOlderPlacementIsOnePartInItsRecordedState() throws Exception {
        NBTTagCompound saved = saved("release-1.0.0-generated.dat");
        NBTTagList list = saved.getTagList("placements", 10);
        String[] states = {"APPROVED", "UNDER_CONSTRUCTION", "SUSPENDED", "RELEASED"};
        PartState[] parts = {PartState.PENDING, PartState.PENDING, PartState.FAILED, PartState.FAILED};
        for (int i = 0; i < states.length; i++) {
            list.getCompoundTagAt(i).setString("state", states[i]);
        }
        saved.setInteger("format", 1);
        PlacementLedger loaded = new PlacementLedger(0, ids(), () -> { });
        LedgerCodec.read(saved, loaded);
        for (int i = 0; i < states.length; i++) {
            Placement p = loaded.get(list.getCompoundTagAt(i).getLong("id"));
            assertEquals(states[i], p.state().name());
            assertEquals(1, p.parts().size());
            assertEquals(parts[i], p.parts().get(0).state(), states[i]);
        }
    }

    @Test
    void aStructureOnACaveFloorAsksForTheNewestFormatInEveryDimension() throws Exception {
        PlacementLedger ledger = ledger();
        Placement camp = ledger.reserve(body(HALL, 0, 0, 16, 16, OccurrenceLimit.UNLIMITED).caveFloor()).placement();
        assertFalse(camp.noSkyLight());
        NBTTagCompound saved = LedgerCodec.write(ledger);
        assertEquals(8, saved.getInteger("format"), "an older version would build it as if it stood on the surface");
        PlacementLedger loaded = new PlacementLedger(0, ids(), () -> { });
        LedgerCodec.read(saved, loaded);
        assertEquals(StructureTypeSpec.PlacementMode.CAVE_FLOOR, loaded.get(camp.id()).mode());
        saved.setInteger("format", 7);
        assertRefused(saved);
    }
}
