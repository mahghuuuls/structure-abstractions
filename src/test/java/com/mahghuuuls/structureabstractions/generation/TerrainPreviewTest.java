package com.mahghuuuls.structureabstractions.generation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import javax.annotation.Nullable;

import org.junit.jupiter.api.Test;

import com.mahghuuuls.structureabstractions.diagnostics.DiagnosticLog;
import com.mahghuuuls.structureabstractions.diagnostics.GenerationStats;
import com.mahghuuuls.structureabstractions.geometry.Box;

class TerrainPreviewTest {

    private final GenerationStats stats = new GenerationStats();
    private final List<String> warnings = new ArrayList<>();
    private final DiagnosticLog log = new DiagnosticLog(new DiagnosticLog.Sink() {
        @Override
        public void info(String message) {
        }

        @Override
        public void warn(String message) {
            warnings.add(message);
        }

        @Override
        public void warn(String message, Throwable cause) {
            warnings.add(message);
        }

        @Override
        public void error(String message, Throwable cause) {
            warnings.add(message);
        }
    }, false);

    /** A world stand-in: which chunks are loaded or saved, and what the generator does. */
    private static final class FakeChunks implements TerrainPreview.Chunks {
        boolean serverThread = true;
        /** How often the blocks of a loaded chunk were read. */
        int read;
        final Set<Long> loaded = new HashSet<>();
        final Set<Long> saved = new HashSet<>();
        int generated;
        @Nullable
        Throwable failure;

        @Override
        public boolean onServerThread() {
            return serverThread;
        }

        @Nullable
        @Override
        public ChunkSummary loaded(int x, int z) {
            read += loaded.contains(key(x, z)) ? 1 : 0;
            return loaded.contains(key(x, z)) ? ChunkSummaryTest.flat(x, z, 70) : null;
        }

        @Override
        public boolean saved(int x, int z) {
            // As in the game, a loaded chunk also exists in the save.
            return saved.contains(key(x, z)) || loaded.contains(key(x, z));
        }

        @Override
        public ChunkSummary generate(int x, int z) {
            generated++;
            if (failure instanceof RuntimeException) {
                throw (RuntimeException) failure;
            }
            if (failure instanceof Error) {
                throw (Error) failure;
            }
            return ChunkSummaryTest.flat(x, z, 64);
        }

        /** When true, the outline can be made without a whole chunk. */
        boolean shapes;
        int shaped;

        @Nullable
        @Override
        public ChunkOutline shape(int x, int z) {
            if (!shapes) {
                return null;
            }
            shaped++;
            return ChunkSummaryTest.flat(x, z, 66).outline();
        }

        static long key(int x, int z) {
            return ((long) x << 32) ^ (z & 0xffffffffL);
        }
    }

    @Test
    void loadedChunksAreReadSavedOnesAreUnknownAndOthersArePreviewed() {
        TerrainPreview p = new TerrainPreview(stats, log, 64);
        FakeChunks w = new FakeChunks();
        w.loaded.add(FakeChunks.key(0, 0));
        w.saved.add(FakeChunks.key(1, 0));
        TerrainPreview.Result real = p.summary(w, w, 0, 0);
        assertEquals(TerrainPreview.Kind.REAL, real.kind);
        assertEquals(70, real.summary.groundHeight(0, 0, false));
        TerrainPreview.Result unknown = p.summary(w, w, 1, 0);
        assertEquals(TerrainPreview.Kind.UNKNOWN_AGE, unknown.kind);
        assertNull(unknown.summary);
        assertEquals("old terrain", unknown.kind.reason, "a chunk of unknown age is rejected as old terrain");
        TerrainPreview.Result previewed = p.summary(w, w, 2, 0);
        assertEquals(TerrainPreview.Kind.PREVIEW, previewed.kind);
        assertEquals(64, previewed.summary.groundHeight(0, 0, false));
        assertSame(previewed.summary, p.summary(w, w, 2, 0).summary, "a preview is cached");
        assertEquals(1, w.generated);
        assertEquals(1, stats.previews());
    }

    @Test
    void anOutlineIsMadeTheShortWayWhereTheGeneratorHasOne() {
        TerrainPreview p = new TerrainPreview(stats, log, 64);
        FakeChunks w = new FakeChunks();
        w.shapes = true;
        w.saved.add(FakeChunks.key(1, 0));
        assertEquals("old terrain", p.outline(w, w, 1, 0).kind.reason);
        TerrainPreview.Result r = p.outline(w, w, 2, 0);
        assertEquals(66, r.outline.highest(3, 3));
        assertSame(r.outline, p.outline(w, w, 2, 0).outline, "an outline is cached");
        assertEquals(1, w.shaped);
        assertEquals(0, w.generated);
        // A chunk that was made in full already is not made again.
        p.summary(w, w, 3, 0);
        assertEquals(64, p.outline(w, w, 3, 0).outline.highest(0, 0));
        assertEquals(1, w.shaped);
        p.forget(w);
        p.outline(w, w, 2, 0);
        assertEquals(2, w.shaped, "forgotten with the world");
        // Any other generator makes the whole chunk, once.
        w.shapes = false;
        w.generated = 0;
        assertEquals(64, p.outline(w, w, 4, 0).outline.highest(0, 0));
        p.outline(w, w, 4, 0);
        assertEquals(1, w.generated);
        w.failure = new IllegalStateException("broken generator");
        assertEquals("terrain", p.outline(w, w, 5, 0).kind.reason);
    }

    @Test
    void theCacheKeepsAtMostItsSizeAndForgetsOnUnloadAndReset() {
        cacheIsAtMost(256, 64);
        cacheIsAtMost(1024, 65);
    }

    private void cacheIsAtMost(int size, int largestSide) {
        TerrainPreview p = new TerrainPreview(stats, log, largestSide);
        FakeChunks w = new FakeChunks();
        for (int i = 0; i < size + 10; i++) {
            p.summary(w, w, i, 0);
        }
        assertEquals(size, p.cachedForTests(w));
        p.summary(w, w, 0, 0);
        assertEquals(size + 11, w.generated, "the eldest preview was dropped and is made again");
        p.forget(w);
        assertEquals(0, p.cachedForTests(w));
        p.summary(w, w, 5, 5);
        p.reset();
        assertEquals(0, p.cachedForTests(w));
    }

    @Test
    void aFailingGeneratorCostsOnlyThatPreview() {
        TerrainPreview p = new TerrainPreview(stats, log, 64);
        FakeChunks w = new FakeChunks();
        w.failure = new IllegalStateException("broken generator");
        TerrainPreview.Result r = p.summary(w, w, 3, 3);
        assertEquals(TerrainPreview.Kind.FAILED, r.kind);
        assertEquals("terrain", r.kind.reason, "a failed preview rejects the candidate for terrain");
        w.failure = new NoClassDefFoundError("missing class");
        assertEquals(TerrainPreview.Kind.FAILED, p.summary(w, w, 4, 4).kind, "an error other than a virtual machine error is contained too");
        assertEquals(2, stats.previewFailures());
        assertEquals(0, p.cachedForTests(w), "a failure is not cached");
        assertTrue(warnings.isEmpty(), "logged only while detailed logging is on");
        log.setDetailed(true);
        p.summary(w, w, 5, 5);
        assertEquals(1, warnings.size());
        w.failure = new OutOfMemoryError("full");
        assertThrows(OutOfMemoryError.class, () -> p.summary(w, w, 6, 6), "a virtual machine error is not swallowed");
        w.failure = null;
        assertNotNull(p.summary(w, w, 7, 7).summary);
    }

    @Test
    void previewsRunOnlyOnTheServerThread() {
        TerrainPreview p = new TerrainPreview(stats, log, 64);
        FakeChunks w = new FakeChunks();
        w.serverThread = false;
        assertEquals(TerrainPreview.Kind.FAILED, p.summary(w, w, 0, 0).kind);
        assertNull(p.previewNow(w, 0, 0));
        assertEquals(0, w.generated);
        w.serverThread = true;
        assertNotNull(p.previewNow(w, 0, 0));
        w.saved.add(FakeChunks.key(1, 1));
        assertNull(p.previewNow(w, 1, 1), "a chunk that exists is not previewed");
        assertNull(p.summary(w, (TerrainPreview.Chunks) null, 2, 2).summary, "a world that is not a server world gives no summary");
    }

    @Test
    void thePreviewCheckComparesEachPreviewOnceWithTheGeneratedChunk() {
        PreviewCheck check = new PreviewCheck(new TerrainPreview(stats, log, 64));
        check.expect(PreviewCheck.key(0, 1, 1), ChunkSummaryTest.flat(1, 1, 64), ChunkSummaryTest.flat(1, 1, 64).outline());
        ChunkSummary sea = ChunkSummaryTest.chunk(2, 2, 60, (x, y, z) -> y > 60 && y <= 62 ? ChunkSummary.Kind.WATER : null);
        check.expect(PreviewCheck.key(0, 2, 2), ChunkSummaryTest.flat(2, 2, 64), sea.outline());
        check.generated(PreviewCheck.key(0, 1, 1), ChunkSummaryTest.flat(1, 1, 64));
        check.generated(PreviewCheck.key(0, 2, 2), ChunkSummaryTest.flat(2, 2, 66));
        check.generated(PreviewCheck.key(0, 3, 3), ChunkSummaryTest.flat(3, 3, 64));
        List<String> report = check.report();
        assertTrue(report.get(0).startsWith("preview check: 2 chunk(s) compared, 1 exact, 256 ground column(s) and 512 block(s) differ"), report.get(0));
        assertTrue(report.get(0).contains("256 column(s) with another water depth"), report.get(0));
        assertEquals(2, report.size(), "one line names the differing chunk");
        assertEquals(0, check.pendingForTests());
        check.reset();
        assertTrue(check.report().get(0).startsWith("preview check: 0 chunk(s) compared"));
    }

    @Test
    void structureStartsAreMadeKnownByScratchChunksWhereNoChunkExists() {
        TerrainPreview p = new TerrainPreview(stats, log, 64);
        FakeChunks w = new FakeChunks();
        w.loaded.add(FakeChunks.key(-6, -6));
        w.saved.add(FakeChunks.key(6, -6));
        assertNull(p.knowStarts(w, w, Box.between(0, 0, 0, 15, 0, 15)));
        assertEquals(2, w.generated, "a chunk that exists recorded its starts when it was made");
        assertEquals(0, w.read, "and its blocks are not needed for them");
        w.serverThread = false;
        assertTrue(p.knowStarts(w, w, Box.between(0, 0, 0, 15, 0, 15)).contains("not known here"));
        w.serverThread = true;
        assertNull(p.knowStarts(w, w, Box.between(0, 0, 0, 15, 0, 15)));
        assertEquals(2, w.generated, "once is enough");
        w.failure = new IllegalStateException("no such land");
        assertTrue(p.knowStarts(w, w, Box.between(0, 0, 320, 15, 0, 335)).contains("not known"));
    }
}
