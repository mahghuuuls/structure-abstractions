package com.mahghuuuls.structureabstractions.generation;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import net.minecraft.nbt.NBTTagCompound;

class VisitedLandTest {

    @Test
    void landIsVisitedByAMarkOrByTheGamesOwnCountOrByAPlayerNearNow() {
        VisitedLand land = new VisitedLand();
        Object chunk = new Object();
        assertFalse(land.visited(chunk, 0, false), "land made with no player near");
        assertTrue(land.visited(chunk, 1, false), "visited before the library had the mark");
        assertTrue(land.visited(chunk, 0, true), "not sent to the player yet");
        assertFalse(land.visited(chunk, 0, false), "asking marks nothing");
        land.mark(chunk);
        assertTrue(land.visited(chunk, 0, false), "the player left and the game has not counted yet");
        assertFalse(land.visited(new Object(), 0, false), "only that chunk");
    }

    @Test
    void onlyTheFirstMarkChangesAChunk() {
        VisitedLand land = new VisitedLand();
        Object chunk = new Object();
        assertTrue(land.mark(chunk));
        assertFalse(land.mark(chunk), "a chunk seen again needs no save");
    }

    @Test
    void theMarkGoesWithTheChunkToTheDiskAndBack() {
        VisitedLand land = new VisitedLand();
        Object seen = new Object();
        land.mark(seen);
        NBTTagCompound seenOnDisk = new NBTTagCompound();
        land.save(seen, seenOnDisk, false);
        NBTTagCompound unseenOnDisk = new NBTTagCompound();
        land.save(new Object(), unseenOnDisk, false);

        VisitedLand afterRestart = new VisitedLand();
        Object seenAgain = new Object();
        afterRestart.readFromDisk(seenAgain, seenOnDisk);
        Object unseen = new Object();
        afterRestart.readFromDisk(unseen, unseenOnDisk);
        assertTrue(afterRestart.visited(seenAgain, 0, false));
        assertFalse(afterRestart.visited(unseen, 0, false));
    }

    @Test
    void aChunkSavedInAPlayersViewDistanceIsMarkedEvenIfItWasNeverSent() {
        VisitedLand land = new VisitedLand();
        Object edge = new Object();
        NBTTagCompound onDisk = new NBTTagCompound();
        land.save(edge, onDisk, true);
        assertTrue(land.visited(edge, 0, false));
        VisitedLand afterKill = new VisitedLand();
        Object again = new Object();
        afterKill.readFromDisk(again, onDisk);
        assertTrue(afterKill.visited(again, 0, false));
    }
}
