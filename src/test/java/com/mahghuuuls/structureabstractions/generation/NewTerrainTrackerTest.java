package com.mahghuuuls.structureabstractions.generation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import com.mahghuuuls.structureabstractions.diagnostics.GenerationStats;

class NewTerrainTrackerTest {

    @Test
    void previewsInsideAnotherPopulationAreCounted() {
        GenerationStats stats = new GenerationStats();
        NewTerrainTracker tracker = new NewTerrainTracker(stats);
        tracker.populationStarted(-1, 4, 7);
        tracker.populationStarted(0, 4, 7);
        tracker.populationDone(0, 4, 7);
        stats.previewed(10);
        tracker.populationDone(-1, 4, 7);
        stats.previewed(10);
        tracker.populationStarted(-1, 1, 1);
        tracker.forgetPopulations();
        stats.previewed(10);
        assertEquals(1, stats.nestedPreviews());
    }

    @Test
    void aPopulationThatStartedAnotherIsStillRunning() {
        NewTerrainTracker tracker = new NewTerrainTracker(new GenerationStats());
        assertTrue(tracker.populating(-1).isEmpty());
        tracker.populationStarted(-1, 4, 7);
        tracker.populationStarted(-1, 4, 6);
        tracker.populationDone(-1, 4, 6);
        assertEquals(java.util.Collections.singletonList(new net.minecraft.util.math.ChunkPos(4, 7)), tracker.populating(-1));
        assertTrue(tracker.populating(0).isEmpty(), "another dimension");
        tracker.populationDone(-1, 4, 7);
        assertTrue(tracker.populating(-1).isEmpty());
        tracker.populationStarted(-1, 1, 1);
        tracker.onServerTick(new net.minecraftforge.fml.common.gameevent.TickEvent.ServerTickEvent(
                net.minecraftforge.fml.common.gameevent.TickEvent.Phase.START));
        assertTrue(tracker.populating(-1).isEmpty(), "none lasts beyond its tick");
    }

    @Test
    void aFreshlyGeneratedChunkIsNew() {
        NewTerrainTracker tracker = new NewTerrainTracker(new GenerationStats());
        Object chunk = new Object();
        tracker.loaded(chunk);
        assertTrue(tracker.isNewKey(chunk));
    }

    @Test
    void aSavedChunkKeepsWhatItsTagSays() {
        NewTerrainTracker tracker = new NewTerrainTracker(new GenerationStats());
        Object old = new Object();
        Object tagged = new Object();
        tracker.readFromDisk(old, false);
        tracker.loaded(old);
        tracker.readFromDisk(tagged, true);
        tracker.loaded(tagged);
        assertFalse(tracker.isNewKey(old), "an untagged chunk from disk stays old after its load event");
        assertTrue(tracker.isNewKey(tagged));
    }

    @Test
    void anUnknownChunkIsNotNew() {
        assertFalse(new NewTerrainTracker(new GenerationStats()).isNewKey(new Object()));
    }
}
