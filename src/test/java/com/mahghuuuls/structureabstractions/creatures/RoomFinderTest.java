package com.mahghuuuls.structureabstractions.creatures;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashSet;
import java.util.List;

import org.junit.jupiter.api.Test;

import net.minecraft.util.math.BlockPos;

public class RoomFinderTest {

    private static int ring(BlockPos step) {
        return Math.max(Math.abs(step.getX()), Math.abs(step.getZ()));
    }

    @Test
    void looksAtThePlaceFirstThenAboveThenBelow() {
        List<BlockPos> steps = RoomFinder.steps(0, 8, 8);
        assertEquals(3, steps.size());
        assertEquals(new BlockPos(0, 0, 0), steps.get(0));
        assertEquals(new BlockPos(0, 1, 0), steps.get(1));
        assertEquals(new BlockPos(0, -1, 0), steps.get(2));
    }

    @Test
    void goesOutwardsAndLooksAtEachSpotOnce() {
        for (int spread : new int[] { 1, 2, 16 }) {
            List<BlockPos> steps = RoomFinder.steps(spread, 8, 8);
            int wide = 2 * spread + 1;
            assertEquals(3 * wide * wide, steps.size());
            assertEquals(steps.size(), new HashSet<>(steps).size());
            for (int i = 1; i < steps.size(); i++) {
                assertTrue(ring(steps.get(i - 1)) <= ring(steps.get(i)), "ring at " + i);
            }
            assertEquals(spread, ring(steps.get(steps.size() - 1)));
            assertTrue(steps.stream().allMatch(s -> Math.abs(s.getY()) <= 1));
        }
    }

    @Test
    void takesTheChunkOfThePlaceFirstAmongEqualSpots() {
        List<BlockPos> steps = RoomFinder.steps(1, 15, 0);
        List<BlockPos> ring = steps.stream().filter(s -> ring(s) == 1 && s.getY() == 0).collect(java.util.stream.Collectors.toList());
        assertEquals(8, ring.size());
        for (int i = 0; i < 8; i++) {
            BlockPos s = ring.get(i);
            assertEquals(i < 3, s.getX() <= 0 && s.getZ() >= 0, "spot " + i);
        }
        assertEquals(1, ring(steps.get(4)));
        assertEquals(0, steps.get(4).getY());
    }

    @Test
    void takesTheHeightOfThePlaceFirstInEachRing() {
        List<BlockPos> steps = RoomFinder.steps(2, 8, 8);
        for (int ring = 0; ring <= 2; ring++) {
            int wanted = ring;
            int[] heights = steps.stream().filter(s -> ring(s) == wanted).mapToInt(BlockPos::getY).distinct().toArray();
            assertEquals("[0, 1, -1]", java.util.Arrays.toString(heights));
        }
    }
}
