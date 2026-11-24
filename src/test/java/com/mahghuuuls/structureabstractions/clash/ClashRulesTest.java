package com.mahghuuuls.structureabstractions.clash;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import com.mahghuuuls.structureabstractions.clash.ClashRules.Kind;
import com.mahghuuuls.structureabstractions.geometry.Box;

class ClashRulesTest {

    @Test
    void naturalChangesAreFilteredAndOthersCount() {
        // The placed block falls, decays, melts or grows on its own, or is a fluid.
        for (Kind placed : new Kind[] {Kind.FALLING, Kind.LEAVES, Kind.SNOW_LAYER, Kind.PLANT, Kind.FLUID}) {
            for (Kind now : Kind.values()) {
                assertTrue(ClashRules.natural(placed, now), placed + " to " + now);
            }
        }
        // A fluid now is natural, whatever was placed.
        for (Kind placed : Kind.values()) {
            assertTrue(ClashRules.natural(placed, Kind.FLUID), placed + " to fluid");
        }
        // Soil turning into other soil is natural; into anything else it is not.
        assertTrue(ClashRules.natural(Kind.SOIL, Kind.SOIL));
        assertFalse(ClashRules.natural(Kind.SOIL, Kind.AIR));
        assertFalse(ClashRules.natural(Kind.SOIL, Kind.OTHER));
        // A placed block turned into air or into another block counts, a lake's air included.
        assertFalse(ClashRules.natural(Kind.OTHER, Kind.AIR));
        assertFalse(ClashRules.natural(Kind.OTHER, Kind.OTHER));
        assertFalse(ClashRules.natural(Kind.OTHER, Kind.LEAVES), "a tree growing into a wall");
        assertFalse(ClashRules.natural(Kind.OTHER, Kind.SOIL));
        assertFalse(ClashRules.natural(Kind.OTHER, Kind.FALLING));
    }

    @Test
    void aColumnHashFollowsEveryCell() {
        int a = ClashRules.mix(ClashRules.mix(ClashRules.EMPTY, 64, 98), 65, 98);
        assertEquals(a, ClashRules.mix(ClashRules.mix(ClashRules.EMPTY, 64, 98), 65, 98));
        assertNotEquals(a, ClashRules.mix(ClashRules.mix(ClashRules.EMPTY, 64, 98), 65, 41), "another block");
        assertNotEquals(a, ClashRules.mix(ClashRules.mix(ClashRules.EMPTY, 64, 98), 66, 98), "another height");
        assertNotEquals(a, ClashRules.mix(ClashRules.EMPTY, 64, 98), "a cell fewer");
    }

    @Test
    void theChunksThatCanWriteIntoAPlacement() {
        // Chunk k writes blocks 16k to 16k + 31 along each axis.
        assertArrayEquals(new int[] {1, 2}, ClashRules.writerChunkRange(40, 40), "chunk 0 stops at 31");
        assertArrayEquals(new int[] {0, 1}, ClashRules.writerChunkRange(24, 24));
        assertArrayEquals(new int[] {0, 1}, ClashRules.writerChunkRange(23, 23));
        assertArrayEquals(new int[] {0, 1}, ClashRules.writerChunkRange(16, 16), "chunk 1 starts at 16");
        assertArrayEquals(new int[] {-1, 0}, ClashRules.writerChunkRange(15, 15), "chunk -1 stops at 15");
        assertArrayEquals(new int[] {-1, 0}, ClashRules.writerChunkRange(7, 7));
        assertArrayEquals(new int[] {-2, -1}, ClashRules.writerChunkRange(-9, -9));
        assertArrayEquals(new int[] {-1, 1}, ClashRules.writerChunkRange(8, 23), "a placement over chunk 0's population area: the chunk before, itself and the one after");
        assertArrayEquals(new int[] {-1, 1, 2, 4}, ClashRules.writerChunks(Box.between(8, 0, 56, 23, 0, 71)));
        assertArrayEquals(new int[] {0, 1, 3, 4}, ClashRules.touchedChunks(Box.between(8, 0, 56, 23, 0, 71)));
        assertArrayEquals(new int[] {-1, 2, 2, 5}, ClashRules.contactChunks(Box.between(8, 0, 56, 23, 0, 71)), "and the chunks next to them");
    }
}
