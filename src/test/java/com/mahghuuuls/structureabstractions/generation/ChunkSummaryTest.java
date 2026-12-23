package com.mahghuuuls.structureabstractions.generation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;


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
        }, 62, (x, z) -> reader.at(x, 62, z) == ChunkSummary.Kind.WATER);
    }

    static ChunkSummary flat(int cx, int cz, int ground) {
        return chunk(cx, cz, ground, (x, y, z) -> null);
    }

    @Test
    void theHighestBlockOfAnOutlineMayBeTheFirstOneRead() {
        assertEquals(95, ChunkOutline.highest(y -> y <= 95 ? ChunkSummary.Kind.SOLID : ChunkSummary.Kind.OPEN, 95));
        assertEquals(ChunkOutline.EMPTY, ChunkOutline.highest(y -> ChunkSummary.Kind.OPEN, 95));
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
        ChunkSummary s = ChunkSummary.of(0, 0, reader, (x, z) -> 65, 62, (x, z) -> false);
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
        UndergroundFit.BlockSource b = s::kind;
        assertTrue(UndergroundFit.holds(b, 0, 41, 0), "gravel on gravel on stone holds");
        assertFalse(UndergroundFit.holds(b, 1, 41, 1), "gravel over a cave does not hold");
        assertFalse(UndergroundFit.holds(b, 1, 40, 1));
        assertTrue(UndergroundFit.holds(b, 5, 10, 5));
        assertFalse(UndergroundFit.holds(b, 5, 70, 5), "air never holds");
        assertFalse(UndergroundFit.holds(b, 5, -1, 5), "below the world holds nothing");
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
}
