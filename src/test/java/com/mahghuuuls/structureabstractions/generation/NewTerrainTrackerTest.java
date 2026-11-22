package com.mahghuuuls.structureabstractions.generation;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class NewTerrainTrackerTest {

    @Test
    void aFreshlyGeneratedChunkIsNew() {
        NewTerrainTracker tracker = new NewTerrainTracker();
        Object chunk = new Object();
        tracker.loaded(chunk);
        assertTrue(tracker.isNewKey(chunk));
    }

    @Test
    void aSavedChunkKeepsWhatItsTagSays() {
        NewTerrainTracker tracker = new NewTerrainTracker();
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
        assertFalse(new NewTerrainTracker().isNewKey(new Object()));
    }
}
