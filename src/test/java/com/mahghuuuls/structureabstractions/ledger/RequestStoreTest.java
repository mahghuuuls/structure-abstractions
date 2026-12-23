package com.mahghuuuls.structureabstractions.ledger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.mahghuuuls.structureabstractions.api.RejectionReason;
import com.mahghuuuls.structureabstractions.api.StructureTypeSpec;
import com.mahghuuuls.structureabstractions.definition.Marker;
import com.mahghuuuls.structureabstractions.geometry.Box;
import com.mahghuuuls.structureabstractions.geometry.Rotation;
import com.mahghuuuls.structureabstractions.geometry.VolumeSet;

import net.minecraft.nbt.CompressedStreamTools;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.MinecraftException;

/**
 * The request file on a real disk, with the ledgers and the counts of one save. Each "server run"
 * reads what the one before left in the folder.
 */
class RequestStoreTest {

    private static final ResourceLocation HOUSE = new ResourceLocation("test:house");
    private static final BlockPos HIGHEST = new BlockPos(9, 67, 8);
    private static final List<Marker> MARKERS = Arrays.asList(new Marker("spawn", 3, 61, 4, 0), new Marker("loot", 5, 61, 6, 2));

    @TempDir
    Path folder;

    private File file;
    private boolean sessionLost;

    /** The saved chunks of dimension 0, and whether they can be read. */
    private final Map<ChunkPos, NBTTagCompound> region = new HashMap<>();
    private boolean regionBroken;
    private int chunksRead;
    private long now = 1000;

    /** What the game saves apart from the request file: the counts, and each dimension's ledger. */
    private final NBTTagCompound counts = new NBTTagCompound();
    private final NBTTagCompound[] ledgers = {new NBTTagCompound(), new NBTTagCompound()};

    @BeforeEach
    void namesTheFile() {
        file = folder.resolve("data").resolve("structureabstractions_requests.dat").toFile();
    }

    /** One server run: the save opened from the disk. */
    private final class Run {
        final RequestStore store = new RequestStore(file, () -> {
            if (sessionLost) {
                throw new MinecraftException("another game has the save");
            }
        });
        final SaveLedger save = new SaveLedger(SaveLedger.NAME);
        final LedgerData[] data = {new LedgerData(LedgerData.NAME), new LedgerData(LedgerData.NAME)};
        final BuildStamps stamps = new BuildStamps(() -> now);
        final Map<ChunkPos, Object> chunks = new HashMap<>();

        Run() {
            save.readFromNBT(counts);
            save.setRequests(store);
            for (int i = 0; i < data.length; i++) {
                data[i].readFromNBT(ledgers[i]);
            }
        }

        PlacementLedger ledger(int dimension) {
            return data[dimension].ledger(dimension, save, save, store, p -> BuildStamps.saved(p, (x, z) -> {
                chunksRead++;
                if (regionBroken) {
                    throw new IOException("the disk does not answer");
                }
                return region.get(new ChunkPos(x, z));
            }));
        }

        /** Loads the chunk when it is not loaded: from the disk when it is saved. */
        Object chunk(ChunkPos at) {
            return chunks.computeIfAbsent(at, a -> {
                Object chunk = new Object();
                if (region.containsKey(at)) {
                    stamps.readFromDisk(chunk, region.get(at));
                }
                return chunk;
            });
        }

        /** Completes the placement and stamps its chunks, as a finished build does. */
        Placement build(Placement p) {
            PlacementLedger ledger = ledger(p.dimension());
            ledger.setState(p, PlacementState.UNDER_CONSTRUCTION, "");
            BuildStamps.complete(ledger, p, at -> stamps.stamp(chunk(at), p));
            return p;
        }

        void saveChunk(int chunkX, int chunkZ, boolean onServerThread) {
            NBTTagCompound data = new NBTTagCompound();
            stamps.save(chunk(new ChunkPos(chunkX, chunkZ)), data, onServerThread);
            region.put(new ChunkPos(chunkX, chunkZ), data);
        }

        /** A full save by the game; a killed server never gets here. */
        void save() throws IOException {
            store.saveIfChanged();
            NBTTagCompound c = save.writeToNBT(new NBTTagCompound());
            for (String key : c.getKeySet()) {
                counts.setTag(key, c.getTag(key));
            }
            for (int i = 0; i < data.length; i++) {
                ledgers[i] = data[i].writeToNBT(new NBTTagCompound());
            }
        }

        Placement complete(Placement p) {
            PlacementLedger ledger = ledger(p.dimension());
            ledger.setState(p, PlacementState.UNDER_CONSTRUCTION, "");
            ledger.setState(p, PlacementState.COMPLETED, "");
            return p;
        }
    }

    private static Candidate at(int dimension, int x, OccurrenceLimit limit) {
        return new Candidate(HOUSE, HOUSE, dimension, x, 60, 0, Rotation.CLOCKWISE_90, VolumeSet.of(Box.ofSize(x, 60, 0, 9, 8, 9)), VolumeSet.empty(),
                Collections.<Box>emptyList(), VolumeSet.empty(), SpacingRule.of(0, null, Collections.<String>emptySet()), false, limit);
    }

    private static Candidate at(int dimension, int x) {
        return at(dimension, x, OccurrenceLimit.UNLIMITED);
    }

    private NBTTagCompound content() throws IOException {
        try (InputStream in = new FileInputStream(file)) {
            return CompressedStreamTools.readCompressed(in);
        }
    }

    private void write(NBTTagCompound root) throws IOException {
        try (OutputStream out = new FileOutputStream(file)) {
            CompressedStreamTools.writeCompressed(root, out);
        }
    }

    @Test
    void aRequestedPlacementIsOnTheDiskAsSoonAsItIsReserved() throws IOException {
        Run run = new Run();
        Placement p = run.ledger(0).reserve(at(0, 0).requested("mod:first", MARKERS, HIGHEST)).placement();
        assertEquals("mod:first", p.request().key());
        assertEquals(1, content().getTagList("placements", 10).tagCount(), "written before anything is built");

        // Killed here: the game saved nothing.
        Run next = new Run();
        Placement kept = next.ledger(0).get(p.id());
        assertEquals(PlacementState.SUSPENDED, kept.state());
        assertTrue(kept.request().unresolved(), "nothing shows that the build finished");
        assertEquals(kept, next.store.get(0, "mod:first"));
        assertNull(next.store.get(1, "mod:first"), "keys belong to one dimension");
        assertEquals(RejectionReason.RESERVED, next.ledger(0).reserve(at(0, 2)).reason(), "its space stays taken");
    }

    @Test
    void aCompletedPlacementIsSureOnlyInTheRunThatFinishedIt() throws IOException {
        Run run = new Run();
        Placement p = run.complete(run.ledger(0).reserve(at(0, 0).requested("a", MARKERS, HIGHEST)).placement());
        assertTrue(p.request().sure());
        run.save();

        Placement kept = new Run().ledger(0).get(p.id());
        assertFalse(kept.request().sure());
        assertTrue(kept.request().unresolved());
        List<Marker> markers = kept.request().markers();
        assertEquals(2, markers.size());
        assertEquals("spawn", markers.get(0).name());
        assertEquals(3, markers.get(0).x());
        assertEquals(61, markers.get(0).y());
        assertEquals(4, markers.get(0).z());
        assertEquals(0, markers.get(0).facingIndex());
        assertEquals(2, markers.get(1).facingIndex());
        assertEquals(HIGHEST, kept.request().highestCorner());
    }

    @Test
    void aDimensionThatLoadsAgainInTheSameRunKeepsItsCompletedPlacements() throws IOException {
        Run run = new Run();
        Placement p = run.complete(run.ledger(1).reserve(at(1, 0).requested("a", MARKERS, HIGHEST)).placement());
        Placement paused = run.ledger(1).reserve(at(1, 50).requested("b", MARKERS, HIGHEST)).placement();
        run.save();
        run.data[1] = new LedgerData(LedgerData.NAME);
        run.data[1].readFromNBT(ledgers[1]);
        assertEquals(PlacementState.COMPLETED, run.ledger(1).get(p.id()).state());
        assertTrue(run.ledger(1).get(p.id()).request().sure());
        assertEquals(PlacementState.SUSPENDED, run.ledger(1).get(paused.id()).state(), "a build that did not finish never goes on by itself");
    }

    @Test
    void theLedgerFileHoldsNoRequestedPlacementAndBothKindsComeBack() throws IOException {
        Run run = new Run();
        Placement natural = run.ledger(0).reserve(at(0, 0)).placement();
        Placement requested = run.ledger(0).reserve(at(0, 50).requested("a", MARKERS, HIGHEST)).placement();
        run.save();
        assertEquals(6, ledgers[0].getInteger("format"));
        assertEquals(1, ledgers[0].getTagList("placements", 10).tagCount());
        assertEquals(natural.id(), ledgers[0].getTagList("placements", 10).getCompoundTagAt(0).getLong("id"));

        PlacementLedger again = new Run().ledger(0);
        assertEquals(2, again.all().size());
        assertNull(again.get(natural.id()).request());
        assertEquals("a", again.get(requested.id()).request().key());
    }

    @Test
    void aRequestThatNeedsANewerFormatChangesTheFormatOfItsFile() throws IOException {
        Run run = new Run();
        run.ledger(0).reserve(at(0, 0).requested("ground", MARKERS, HIGHEST));
        assertEquals(6, content().getInteger("placementFormat"));
        run.ledger(1).reserve(at(1, 50).sky(new SkySettings(50, 70, 32)).requested("isle", MARKERS, HIGHEST));
        assertEquals(7, content().getInteger("placementFormat"));
        run.save();
        assertEquals(6, ledgers[1].getInteger("format"), "the ledger of the dimension holds no sky placement");
        Placement kept = new Run().ledger(1).all().iterator().next();
        assertEquals(StructureTypeSpec.PlacementMode.SKY, kept.mode());
        assertEquals(32, kept.sky().freeDistance());
        assertEquals("isle", kept.request().key());
        run.ledger(0).reserve(at(0, 200).withoutSkyLight().requested("deep", MARKERS, HIGHEST));
        assertEquals(8, content().getInteger("placementFormat"), "and one without sky light");
    }

    @Test
    void whenTheFileCannotBeWrittenNothingIsReservedAndTheKeyStaysFree() throws IOException {
        Run run = new Run();
        OccurrenceLimit unique = OccurrenceLimit.of(1, true);
        sessionLost = true;
        ReserveResult refused = run.ledger(0).reserve(at(0, 0, unique).requested("a", MARKERS, HIGHEST));
        assertFalse(refused.reserved());
        assertNull(refused.reason(), "no rule refused it");
        assertTrue(refused.notSaved().contains("another game"), refused.notSaved());
        assertTrue(run.ledger(0).all().isEmpty());
        assertNull(run.store.get(0, "a"));
        assertEquals(0, run.save.taken(HOUSE));
        assertFalse(file.exists());

        sessionLost = false;
        assertTrue(run.ledger(0).reserve(at(0, 0, unique).requested("a", MARKERS, HIGHEST)).reserved(), "the same key and spot work once the file can be written");

        // A disk that refuses the second file leaves the first as it was.
        File blocked = new File(file.getParentFile(), file.getName() + ".new");
        assertTrue(blocked.mkdir());
        byte[] before = Files.readAllBytes(file.toPath());
        ReserveResult second = run.ledger(0).reserve(at(0, 50).requested("b", MARKERS, HIGHEST));
        assertNotNull(second.notSaved());
        assertTrue(Arrays.equals(before, Files.readAllBytes(file.toPath())));
        assertNull(run.store.get(0, "b"));
        assertEquals(1, run.ledger(0).all().size());
        assertTrue(blocked.delete());

        // The last step, where the second file takes the place of the first, can fail too.
        assertTrue(file.delete() && new File(file, "held").mkdirs());
        assertNotNull(run.ledger(0).reserve(at(0, 50).requested("b", MARKERS, HIGHEST)).notSaved());
        assertNull(run.store.get(0, "b"));
        assertEquals(1, run.ledger(0).all().size());
    }

    @Test
    void aChangeThatCannotBeWrittenIsWrittenAtTheNextSave() throws IOException {
        Run run = new Run();
        Placement p = run.ledger(0).reserve(at(0, 0).requested("a", MARKERS, HIGHEST)).placement();
        run.complete(p);
        sessionLost = true;
        org.junit.jupiter.api.Assertions.assertThrows(IOException.class, run.store::saveIfChanged);
        assertEquals("APPROVED", content().getTagList("placements", 10).getCompoundTagAt(0).getString("state"));
        sessionLost = false;
        run.store.saveIfChanged();
        assertEquals("COMPLETED", content().getTagList("placements", 10).getCompoundTagAt(0).getString("state"));
        assertTrue(file.delete());
        run.store.saveIfChanged();
        assertFalse(file.exists(), "nothing changed since, so nothing is written");
    }

    @Test
    void aKillWhileTheFileIsWrittenLeavesTheOldContent() throws IOException {
        Run run = new Run();
        Placement p = run.ledger(0).reserve(at(0, 0).requested("a", MARKERS, HIGHEST)).placement();
        // The second file was begun and never took the first one's place.
        File next = new File(file.getParentFile(), file.getName() + ".new");
        Files.write(next.toPath(), new byte[] {31, -117, 8, 0, 1, 2});
        Run after = new Run();
        assertNull(after.store.unreadableReason());
        assertEquals(p.id(), after.store.get(0, "a").id());
        assertTrue(after.ledger(0).reserve(at(0, 50).requested("b", MARKERS, HIGHEST)).reserved(), "the half file is replaced");
        assertNotNull(new Run().store.get(0, "b"));
    }

    @Test
    void aFileThatCannotBeReadIsKeptAndNothingIsStarted() throws IOException {
        Run run = new Run();
        run.ledger(0).reserve(at(0, 0).requested("a", MARKERS, HIGHEST));
        NBTTagCompound good = content();

        NBTTagCompound newer = good.copy();
        newer.setInteger("format", RequestStore.FORMAT + 1);
        NBTTagCompound newerPlacement = good.copy();
        newerPlacement.setInteger("placementFormat", LedgerCodec.FORMAT + 1);
        NBTTagCompound noKey = good.copy();
        noKey.getTagList("placements", 10).getCompoundTagAt(0).getCompoundTag("request").removeTag("key");
        NBTTagCompound noCorner = good.copy();
        noCorner.getTagList("placements", 10).getCompoundTagAt(0).getCompoundTag("request").removeTag("highestCorner");
        NBTTagCompound twice = good.copy();
        NBTTagCompound copy = good.getTagList("placements", 10).getCompoundTagAt(0).copy();
        copy.setLong("id", 99);
        twice.getTagList("placements", 10).appendTag(copy);
        NBTTagCompound noFormat = good.copy();
        noFormat.removeTag("format");
        for (NBTTagCompound bad : Arrays.asList(newer, newerPlacement, noKey, noCorner, twice, noFormat)) {
            write(bad);
            refusesEverything();
        }
        byte[] whole = Files.readAllBytes(file.toPath());
        Files.write(file.toPath(), Arrays.copyOf(whole, whole.length / 2));
        refusesEverything();
        Files.write(file.toPath(), new byte[0]);
        refusesEverything();
        write(good);
        assertNull(new Run().store.unreadableReason(), "the file works again once it is put right");
    }

    private void refusesEverything() throws IOException {
        byte[] before = Files.readAllBytes(file.toPath());
        RequestStore store = new RequestStore(file, () -> { });
        assertNotNull(store.unreadableReason());
        assertTrue(store.unreadableReason().contains(".unreadable"), "a copy is kept: " + store.unreadableReason());
        assertNull(store.get(0, "a"));
        PlacementLedger ledger = new PlacementLedger(0, new SaveLedger(SaveLedger.NAME), new SaveLedger(SaveLedger.NAME), store, () -> { });
        assertNotNull(ledger.reserve(at(0, 0).requested("z", MARKERS, HIGHEST)).notSaved());
        store.saveIfChanged();
        assertTrue(Arrays.equals(before, Files.readAllBytes(file.toPath())), "never written while it cannot be read");
    }

    @Test
    void slotsOfRequestedPlacementsCountAcrossTheSaveAndAreSavedOnce() throws IOException {
        OccurrenceLimit unique = OccurrenceLimit.of(1, true);
        OccurrenceLimit onePerDimension = OccurrenceLimit.of(1, false);
        Run run = new Run();
        Placement p = run.ledger(1).reserve(at(1, 0, unique).requested("a", MARKERS, HIGHEST)).placement();
        assertEquals(RejectionReason.LIMIT, run.ledger(0).reserve(at(0, 0, unique).requested("b", MARKERS, HIGHEST)).reason(), "taken in the other dimension");
        assertEquals(RejectionReason.LIMIT, run.ledger(0).reserve(at(0, 0, unique)).reason(), "for world generation too");
        assertNull(run.store.get(0, "b"), "a refused request leaves its key free");
        assertTrue(run.ledger(0).reserve(at(0, 0, onePerDimension)).reserved());
        assertEquals(2, run.save.taken(HOUSE));
        run.save();
        assertEquals(1, counts.getCompoundTag("counts").getCompoundTag("test:house").getInteger("0"));
        assertFalse(counts.getCompoundTag("counts").getCompoundTag("test:house").hasKey("1"), "only the natural placement is in the counts file");

        // Killed and started again twice, with the other dimension never loaded.
        new Run().ledger(0);
        Run next = new Run();
        assertEquals(RejectionReason.LIMIT, next.ledger(0).reserve(at(0, 200, unique).requested("c", MARKERS, HIGHEST)).reason());
        assertEquals(2, next.save.taken(HOUSE));

        Placement again = next.ledger(1).get(p.id());
        next.ledger(1).release(again);
        assertEquals(0, next.save.taken(1, HOUSE));
        assertEquals(1, next.save.taken(HOUSE));
        assertEquals(again, next.store.get(1, "a"), "the key is never free again");
        assertTrue(next.ledger(1).reserve(at(1, 0, onePerDimension).requested("d", MARKERS, HIGHEST)).reserved(), "its space and slot are");
        next.save();
        assertEquals(PlacementState.RELEASED, new Run().ledger(1).get(p.id()).state());
    }

    @Test
    void aReleasedPlacementKeepsWhyItWasSuspended() throws IOException {
        Run run = new Run();
        Placement p = run.ledger(0).reserve(at(0, 0).requested("a", MARKERS, HIGHEST)).placement();
        run.ledger(0).setState(p, PlacementState.SUSPENDED, "access obstructed");
        run.ledger(0).release(p);
        run.save();
        RequestRecord kept = new Run().ledger(0).get(p.id()).request();
        assertEquals("access obstructed", kept.reasonBeforeRelease());
        assertFalse(kept.unresolved());
    }

    @Test
    void idsStayUniqueWhenOnlyTheRequestFileWasSaved() {
        Run run = new Run();
        Placement p = run.ledger(0).reserve(at(0, 0).requested("a", MARKERS, HIGHEST)).placement();
        // Killed: the counter in the counts file knows nothing of that id.
        Run next = new Run();
        Placement natural = next.ledger(1).reserve(at(1, 0)).placement();
        assertTrue(natural.id() > p.id(), natural.id() + " after " + p.id());
    }

    /** A house over the two chunks 0, 0 and 1, 0. */
    private static Candidate overTwoChunks(String key) {
        return at(0, 12).requested(key, MARKERS, HIGHEST);
    }

    private static void assertUnresolved(Placement p) {
        assertEquals(PlacementState.SUSPENDED, p.state());
        assertTrue(p.request().unresolved());
        assertFalse(p.request().sure());
    }

    private static void assertFoundFinished(Placement p) {
        assertEquals(PlacementState.COMPLETED, p.state());
        assertEquals("", p.stateReason());
        assertTrue(p.request().sure());
        assertFalse(p.request().unresolved());
        assertEquals(1, p.partsBuilt());
    }

    @Test
    void afterARestartABuildIsCompleteOnlyWhenEachOfItsChunksWasSavedWithIt() {
        Run run = new Run();
        Placement p = run.ledger(0).reserve(overTwoChunks("a")).placement();
        // Saved before the build finished: the chunk is there, its stamp is not.
        run.saveChunk(0, 0, true);
        run.saveChunk(1, 0, true);
        run.build(p);
        assertUnresolved(new Run().ledger(0).get(p.id()));
        run.saveChunk(0, 0, true);
        assertUnresolved(new Run().ledger(0).get(p.id()));
        NBTTagCompound first = region.remove(new ChunkPos(0, 0));
        run.saveChunk(1, 0, true);
        assertUnresolved(new Run().ledger(0).get(p.id()));
        region.put(new ChunkPos(0, 0), first);

        Run next = new Run();
        Placement kept = next.ledger(0).get(p.id());
        assertFoundFinished(kept);
        for (Marker m : MARKERS) {
            assertFalse(next.ledger(0).claimMarker(kept, m.name()), "handed off in the run that built it, though its record was never saved");
        }
    }

    @Test
    void theProofIsKeptSoTheChunksAreReadOnce() throws IOException {
        Run run = new Run();
        Placement p = run.build(run.ledger(0).reserve(overTwoChunks("a")).placement());
        run.saveChunk(0, 0, true);
        run.saveChunk(1, 0, true);
        Run next = new Run();
        assertFoundFinished(next.ledger(0).get(p.id()));
        next.save();
        chunksRead = 0;
        assertFoundFinished(new Run().ledger(0).get(p.id()));
        assertEquals(0, chunksRead);
    }

    @Test
    void anUnresolvedPlacementStaysSoUntilItsChunksAreSeenToHoldIt() throws IOException {
        Run run = new Run();
        Placement p = run.build(run.ledger(0).reserve(overTwoChunks("a")).placement());
        run.saveChunk(0, 0, true);
        run.saveChunk(1, 0, true);
        run.save();
        regionBroken = true;
        for (int start = 0; start < 2; start++) {
            Run later = new Run();
            assertUnresolved(later.ledger(0).get(p.id()));
            later.save();
        }
        regionBroken = false;
        assertFoundFinished(new Run().ledger(0).get(p.id()));
    }

    @Test
    void aStopAndASaveOfTheChunksByALaterRunProveNothing() throws IOException {
        Run run = new Run();
        Placement p = run.build(run.ledger(0).reserve(overTwoChunks("a")).placement());
        run.saveChunk(0, 0, true);
        for (int start = 0; start < 2; start++) {
            Run later = new Run();
            assertUnresolved(later.ledger(0).get(p.id()));
            later.saveChunk(0, 0, true);
            later.saveChunk(1, 0, true);
            later.save();
        }
        assertUnresolved(new Run().ledger(0).get(p.id()));
    }

    @Test
    void aStampStaysWithItsChunkWhenALaterRunSavesTheChunk() {
        Run run = new Run();
        Placement p = run.build(run.ledger(0).reserve(overTwoChunks("a")).placement());
        Placement other = run.build(run.ledger(0).reserve(at(0, 0).requested("b", MARKERS, HIGHEST)).placement());
        run.saveChunk(0, 0, true);
        run.saveChunk(1, 0, true);
        Run later = new Run();
        later.saveChunk(0, 0, false);
        later.saveChunk(1, 0, true);
        Run last = new Run();
        assertFoundFinished(last.ledger(0).get(p.id()));
        assertFoundFinished(last.ledger(0).get(other.id()));
    }

    @Test
    void anotherThreadSavesAStampOnlyTenSecondsAfterTheBuild() {
        Run run = new Run();
        Placement p = run.build(run.ledger(0).reserve(overTwoChunks("a")).placement());
        now += 9_999_999_999L;
        run.saveChunk(0, 0, false);
        run.saveChunk(1, 0, false);
        assertUnresolved(new Run().ledger(0).get(p.id()));
        now += 1;
        run.saveChunk(0, 0, false);
        run.saveChunk(1, 0, false);
        assertFoundFinished(new Run().ledger(0).get(p.id()));
    }

    @Test
    void aRetryThatFinishesIsProvenByItsOwnStampsOnly() throws IOException {
        Run run = new Run();
        Placement p = run.build(run.ledger(0).reserve(overTwoChunks("a")).placement());
        run.saveChunk(0, 0, true);
        Run later = new Run();
        Placement retried = later.ledger(0).get(p.id());
        assertUnresolved(retried);
        later.build(retried);
        assertTrue(retried.request().sure());
        later.save();
        // Killed after one of the two chunks: the other still has the stamp of the first build.
        later.saveChunk(1, 0, true);
        assertUnresolved(new Run().ledger(0).get(p.id()));
        later.saveChunk(0, 0, true);
        assertFoundFinished(new Run().ledger(0).get(p.id()));
    }

    @Test
    void aRecordOlderThanItsChunksIsPutRightAndAReleasedOneIsLeftAlone() throws IOException {
        Run run = new Run();
        Placement p = run.ledger(0).reserve(overTwoChunks("a")).placement();
        run.ledger(0).setState(p, PlacementState.SUSPENDED, "access obstructed");
        run.save();
        run.build(p);
        run.saveChunk(0, 0, true);
        run.saveChunk(1, 0, true);
        // Killed before the request file was written again.
        Run next = new Run();
        assertFoundFinished(next.ledger(0).get(p.id()));

        regionBroken = true;
        Run released = new Run();
        released.ledger(0).release(released.ledger(0).get(p.id()));
        released.save();
        regionBroken = false;
        assertEquals(PlacementState.RELEASED, new Run().ledger(0).get(p.id()).state(), "its space may hold something else by now");
    }
}
