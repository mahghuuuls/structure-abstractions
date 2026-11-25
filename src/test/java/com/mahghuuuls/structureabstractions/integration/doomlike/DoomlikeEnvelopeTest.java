package com.mahghuuuls.structureabstractions.integration.doomlike;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import java.util.Arrays;
import org.junit.jupiter.api.Test;

import com.mahghuuuls.structureabstractions.geometry.Box;

/**
 * The expected boxes are worked out by hand from the verified 1.14.17 build: a grid of width
 * blocks from shiftX = centerChunk * 16 - width / 2 + 16, entrances placed from 8 blocks less, a
 * stair 1 block around its position and a room on the surface up to 6, 3 blocks sideways for
 * reacting neighbours and 8 for a liquid's spread, over the full height. The grid's shift is read
 * from Doomlike Dungeons' own plan; the tests compute it the same way.
 */
class DoomlikeEnvelopeTest {

    @Test
    void aSmallDungeonsGridWidenedForReactionsAndLiquid() {
        // Tiny: 5 chunks, width 80. Center chunk 10, 20: shift 160 - 40 + 16 = 136, 320 - 40 + 16 = 296.
        int[] grid = DoomlikeEnvelope.grid(10 * 16 - 80 / 2 + 16, 20 * 16 - 80 / 2 + 16, 80);
        assertEquals(Arrays.toString(new int[] {136, 296, 215, 375}), Arrays.toString(grid));
        assertEquals(Box.between(125, 0, 285, 226, 255, 386), DoomlikeEnvelope.of(Arrays.asList(grid)));
    }

    @Test
    void anEntranceAtTheGridsEdgeReachesBeyondIt() {
        // Huge: 13 chunks, width 208, center chunk 0, 0: grid from 0 - 104 + 16 = -88 to 119.
        // An entrance at grid 0, 0 is placed at 0 + 0 - 104 + 8 = -96, 8 blocks west and north of the grid.
        int[] grid = DoomlikeEnvelope.grid(-88, -88, 208);
        int wx = DoomlikeEnvelope.entranceWorld(0, 0, 208);
        assertEquals(-96, wx);
        int[] stair = DoomlikeEnvelope.entrance(wx, wx, false);
        assertEquals(Box.between(-108, 0, -108, 130, 255, 130), DoomlikeEnvelope.of(Arrays.asList(grid, stair)));
        int[] room = DoomlikeEnvelope.entrance(wx, wx, true);
        assertEquals(Box.between(-113, 0, -113, 130, 255, 130), DoomlikeEnvelope.of(Arrays.asList(grid, room)));
    }

    @Test
    void entranceBoxesCoverTheirAreaOverTheFullHeight() {
        assertEquals(Box.between(9, 0, 19, 11, 255, 21), DoomlikeEnvelope.entranceBox(DoomlikeEnvelope.entrance(10, 20, false)));
        assertEquals(Box.between(4, 0, 14, 16, 255, 26), DoomlikeEnvelope.entranceBox(DoomlikeEnvelope.entrance(10, 20, true)));
    }

    @Test
    void keysNameTheCenterChunkAndThePlan() {
        assertEquals("dungeon@-3,12;size@9;theme@crypt", DoomlikeEnvelope.key(-3, 12, 9, "crypt"));
        assertEquals("dungeon@-3,12;size@9;theme@dark_crypt", DoomlikeEnvelope.key(-3, 12, 9, "dark crypt"));
        assertNotEquals(DoomlikeEnvelope.key(3, 12, 9, "crypt"), DoomlikeEnvelope.key(12, 3, 9, "crypt"));
        assertNotEquals(DoomlikeEnvelope.key(3, 12, 9, "crypt"), DoomlikeEnvelope.key(3, 12, 13, "crypt"));
        assertNotEquals(DoomlikeEnvelope.key(3, 12, 9, "crypt"), DoomlikeEnvelope.key(3, 12, 9, "ruins"));
    }
}
