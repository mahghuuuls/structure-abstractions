package com.mahghuuuls.structureabstractions.meter;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** The test meter's call-stack check and percentile method. */
class StackCheckTest {

    private static StackTraceElement frame(String type) {
        return new StackTraceElement(type, "run", null, -1);
    }

    @Test
    void aLibraryFrameAnywhereBelowTheTopIsFound() {
        StackTraceElement[] stack = {
                frame("java.lang.Thread"),
                frame("com.mahghuuuls.structureabstractions.meter.StructureAbstractionsMeterMod"),
                frame("net.minecraft.world.chunk.Chunk"),
                frame("com.mahghuuuls.structureabstractions.pilot.StructureAbstractionsPilotMod"),
                frame("com.mahghuuuls.structureabstractions.construction.ConstructionQueue"),
                frame("net.minecraftforge.fml.common.registry.GameRegistry")};
        assertEquals(4, StackCheck.libraryFrame(stack));
        assertTrue(StackCheck.pilotFrame(stack));
    }

    @Test
    void theMeterAndThePilotAreNotTheLibrary() {
        StackTraceElement[] pilotOnly = {
                frame("com.mahghuuuls.structureabstractions.meter.StructureAbstractionsMeterMod"),
                frame("com.mahghuuuls.structureabstractions.pilot.StructureAbstractionsPilotMod"),
                frame("net.minecraft.world.gen.ChunkProviderServer")};
        assertEquals(-1, StackCheck.libraryFrame(pilotOnly));
        assertTrue(StackCheck.pilotFrame(pilotOnly));
        StackTraceElement[] vanilla = {
                frame("com.mahghuuuls.structureabstractions.meter.StructureAbstractionsMeterMod"),
                frame("net.minecraft.world.gen.ChunkProviderServer")};
        assertEquals(-1, StackCheck.libraryFrame(vanilla));
        assertFalse(StackCheck.pilotFrame(vanilla));
        // A class whose name only starts like the library's package is not the library.
        assertEquals(-1, StackCheck.libraryFrame(new StackTraceElement[] {frame("com.mahghuuuls.structureabstractionsfoo.X")}));
    }

    @Test
    void percentilesTakeTheNearestRank() {
        long[] sorted = {1, 2, 3, 4, 5, 6, 7, 8, 9, 10};
        assertEquals(5, StackCheck.rank(sorted, 50));
        assertEquals(9, StackCheck.rank(sorted, 90));
        assertEquals(10, StackCheck.rank(sorted, 99));
        assertEquals(1, StackCheck.rank(new long[] {1}, 50));
    }
}
