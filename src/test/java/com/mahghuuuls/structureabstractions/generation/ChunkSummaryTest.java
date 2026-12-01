package com.mahghuuuls.structureabstractions.generation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.Collections;

import org.junit.jupiter.api.Test;

class ChunkSummaryTest {

    /** Stone up to {@code ground}, air above, with the given exceptions. */
    static ChunkSummary chunk(int cx, int cz, int ground, ChunkSummary.Reader exceptions) {
        ChunkSummary.Reader reader = (x, y, z) -> {
            ChunkSummary.Kind k = exceptions.at(x, y, z);
            if (k != null) {
                return k;
            }
            return y <= ground ? ChunkSummary.Kind.SOLID : ChunkSummary.Kind.OPEN;
        };
        // The height map: one above the highest block that is not open, as the game's for these kinds.
        return ChunkSummary.of(cx, cz, reader, (x, z) -> {
            for (int y = ChunkSummary.HEIGHT - 1; y >= 0; y--) {
                if (reader.at(x, y, z) != ChunkSummary.Kind.OPEN) {
                    return y + 1;
                }
            }
            return 0;
        });
    }

    static ChunkSummary flat(int cx, int cz, int ground) {
        return chunk(cx, cz, ground, (x, y, z) -> null);
    }

    @Test
    void groundHeightFollowsTheTerrainRule() {
        ChunkSummary s = chunk(0, 0, 64, (x, y, z) -> {
            if (x == 1 && z == 1 && y == 65) {
                return ChunkSummary.Kind.WATER;
            }
            if (x == 2 && z == 2 && y == 64) {
                return ChunkSummary.Kind.LAVA;
            }
            if (x == 3 && z == 3 && y >= 60) {
                return ChunkSummary.Kind.OPEN;
            }
            return null;
        });
        assertEquals(64, s.groundHeight(0, 0, false));
        assertEquals(Terrain.LIQUID, s.groundHeight(1, 1, false), "water on top is liquid unless allowed");
        assertEquals(64, s.groundHeight(1, 1, true));
        assertEquals(Terrain.LIQUID, s.groundHeight(2, 2, true), "lava is never allowed");
        assertEquals(59, s.groundHeight(3, 3, false));
    }

    @Test
    void eachColumnKeepsItsOwnHeight() {
        // One raised column off the diagonal, so swapped x and z read a different column.
        ChunkSummary s = chunk(0, 0, 64, (x, y, z) -> x == 1 && z == 0 && y <= 69 ? ChunkSummary.Kind.SOLID : null);
        assertEquals(69, s.groundHeight(1, 0, false));
        assertEquals(64, s.groundHeight(0, 1, false));
    }

    @Test
    void groundHeightStartsAtTheHeightMapLikeTheWorldReader() {
        // A block the height map does not count (a torch or glass pane, for example) stands at y 70 over ground at 64.
        ChunkSummary.Reader reader = (x, y, z) -> y <= 64 || (x == 0 && z == 0 && y == 70) ? ChunkSummary.Kind.SOLID : ChunkSummary.Kind.OPEN;
        ChunkSummary s = ChunkSummary.of(0, 0, reader, (x, z) -> 65);
        assertEquals(64, s.groundHeight(0, 0, false), "the search starts at the height map, as WorldTerrain does");
        assertEquals(ChunkSummary.Kind.SOLID, s.kind(0, 70, 0), "the block is still in the summary for the underground checks");
    }

    @Test
    void fallingBlocksHoldOnlyOnSolidGround() {
        ChunkSummary s = chunk(0, 0, 64, (x, y, z) -> {
            if (x == 0 && z == 0 && (y == 40 || y == 41)) {
                return ChunkSummary.Kind.FALLING;
            }
            if (x == 1 && z == 1 && y == 41) {
                return ChunkSummary.Kind.FALLING;
            }
            if (x == 1 && z == 1 && y == 40) {
                return ChunkSummary.Kind.OPEN;
            }
            return null;
        });
        assertTrue(s.holds(0, 41, 0), "gravel on gravel on stone holds");
        assertFalse(s.holds(1, 41, 1), "gravel over a cave does not hold");
        assertFalse(s.holds(1, 40, 1));
        assertTrue(s.holds(5, 10, 5));
        assertFalse(s.holds(5, 70, 5), "air never holds");
        assertEquals(ChunkSummary.Kind.OPEN, s.kind(0, -1, 0), "below the world is open");
    }

    @Test
    void theDifferenceCountsColumnsAndBlocks() {
        ChunkSummary a = flat(2, 3, 64);
        assertTrue(a.differenceFrom(flat(2, 3, 64)).none());
        ChunkSummary b = chunk(2, 3, 64, (x, y, z) -> x == 0 && z == 0 && y == 30 ? ChunkSummary.Kind.OPEN : null);
        ChunkSummary.Difference d = a.differenceFrom(b);
        assertEquals(0, d.columns, "a cave below the surface does not change the ground height");
        assertEquals(1, d.blocks);
        assertEquals("32 30 48: SOLID here, OPEN there", d.firstBlock);
        ChunkSummary.Difference h = a.differenceFrom(flat(2, 3, 65));
        assertEquals(256, h.columns);
    }

    // The probe over fake chunks.

    private static PassRateProbe.Area area(ChunkSummary... summaries) {
        return new PassRateProbe.Area((cx, cz) -> {
            for (ChunkSummary s : summaries) {
                if (s.chunkX() == cx && s.chunkZ() == cz) {
                    return new TerrainPreview.Result(TerrainPreview.Kind.PREVIEW, s);
                }
            }
            return new TerrainPreview.Result(TerrainPreview.Kind.UNKNOWN_AGE, null);
        });
    }

    private static ChunkSummary[] grid(int ground) {
        ChunkSummary[] all = new ChunkSummary[25];
        int i = 0;
        for (int x = 0; x < 5; x++) {
            for (int z = 0; z < 5; z++) {
                all[i++] = flat(x, z, ground);
            }
        }
        return all;
    }

    @Test
    void aFlatSquarePassesAndAStepFailsTheSurfaceCheck() {
        PassRateProbe.Setting s32 = PassRateProbe.Setting.surface(32, 4);
        assertNull(PassRateProbe.surface(area(grid(64)), s32, 8, 8));
        ChunkSummary[] stepped = grid(64);
        stepped[6] = flat(1, 1, 70);
        assertEquals("terrain", PassRateProbe.surface(area(stepped), s32, 8, 8));
        assertEquals("old terrain", PassRateProbe.surface(area(flat(0, 0, 64)), s32, 8, 8), "a chunk with no summary gives its reason");
    }

    @Test
    void undergroundTriesEveryHeightAndNeedsShellAndCover() {
        PassRateProbe.Setting crypt = PassRateProbe.Setting.underground(16, 8, 10, 40, 1, 4);
        assertNull(PassRateProbe.underground(area(grid(64)), crypt, 8, 8, 1L));
        // A cave filling y 10 to 30 everywhere: the crypt fits above it, from y 32.
        ChunkSummary[] caves = grid(64);
        for (int i = 0; i < caves.length; i++) {
            ChunkSummary c = caves[i];
            caves[i] = chunk(c.chunkX(), c.chunkZ(), 64, (x, y, z) -> y >= 10 && y <= 30 ? ChunkSummary.Kind.OPEN : null);
        }
        assertNull(PassRateProbe.underground(area(caves), crypt, 8, 8, 1L), "a higher height passes");
        // A cave through the whole band.
        ChunkSummary[] through = grid(64);
        for (int i = 0; i < through.length; i++) {
            ChunkSummary c = through[i];
            through[i] = chunk(c.chunkX(), c.chunkZ(), 64, (x, y, z) -> x == 9 && z == 9 ? ChunkSummary.Kind.OPEN : null);
        }
        assertEquals("cave", PassRateProbe.underground(area(through), crypt, 8, 8, 1L));
        ChunkSummary[] lake = grid(64);
        for (int i = 0; i < lake.length; i++) {
            ChunkSummary c = lake[i];
            lake[i] = chunk(c.chunkX(), c.chunkZ(), 64, (x, y, z) -> x == 9 && z == 9 ? ChunkSummary.Kind.LAVA : null);
        }
        assertEquals("liquid", PassRateProbe.underground(area(lake), crypt, 8, 8, 1L));
        assertEquals("invalid", PassRateProbe.underground(area(grid(64)), PassRateProbe.Setting.underground(16, 8, 4, 11, 1, 4), 8, 8, 0L),
                "the only height puts the shell below y 5");
    }

    @Test
    void theContactClassFindsTheSmallestContactOverTheBand() {
        PassRateProbe.Setting crypt = PassRateProbe.Setting.underground(16, 8, 10, 20, 1, 4);
        // One open column outside the structure, in the shell, at every height: 1 to 20 shell blocks at the best height.
        ChunkSummary[] shell = grid(64);
        for (int i = 0; i < shell.length; i++) {
            ChunkSummary c = shell[i];
            shell[i] = chunk(c.chunkX(), c.chunkZ(), 64, (x, y, z) -> c.chunkX() == 0 && c.chunkZ() == 0 && x == 7 && z == 8 && y >= 30 && y <= 36
                    ? ChunkSummary.Kind.OPEN : null);
        }
        assertEquals(null, PassRateProbe.underground(area(shell), crypt, 8, 8, 1L), "a lower height avoids it");
        PassRateProbe.Setting high = PassRateProbe.Setting.underground(16, 8, 25, 32, 1, 4);
        assertEquals("cave", PassRateProbe.underground(area(shell), high, 8, 8, 1L));
        assertEquals("shell 1-20", PassRateProbe.contactClass(area(shell), high, 8, 8));
        // A cave through the middle of the structure at every height of the band.
        ChunkSummary[] through = grid(64);
        for (int i = 0; i < through.length; i++) {
            ChunkSummary c = through[i];
            through[i] = chunk(c.chunkX(), c.chunkZ(), 64, (x, y, z) -> c.chunkX() == 1 && c.chunkZ() == 1 && x == 0 && z == 0
                    ? ChunkSummary.Kind.WATER : null);
        }
        assertEquals("inside 1-20 with liquid", PassRateProbe.contactClass(area(through), high, 8, 8));
    }

    @Test
    void theProbeCountsPassesAndReasons() {
        PassRateProbe probe = new PassRateProbe(Arrays.asList(PassRateProbe.Setting.surface(16, 2)));
        ChunkSummary[] g = grid(64);
        probe.measure(0L, 0, 0, (cx, cz) -> new TerrainPreview.Result(TerrainPreview.Kind.PREVIEW, g[cx * 5 + cz]));
        probe.measure(0L, 0, 0, (cx, cz) -> new TerrainPreview.Result(TerrainPreview.Kind.FAILED, null));
        PassRateProbe.Tally t = probe.tally("surface 16 (variation 2)");
        assertEquals(2, t.candidates);
        assertEquals(1, t.passes);
        assertEquals(Collections.singletonMap("terrain", 1L), t.reasons);
        assertTrue(probe.report().get(1).startsWith("surface 16 (variation 2): 1 of 2 passed (50.0%)"), probe.report().get(1));
        assertTrue(probe.report().get(0).startsWith("area reads (summaries and previews of each populated chunk's area, before the settings): 2,"),
                "the reads are counted apart from the settings");
    }
}
