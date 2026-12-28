package com.mahghuuuls.structureabstractions.creatures;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;

import org.junit.jupiter.api.Test;

class ChunkPlacesTest {

    private static SavedPlace place(String name, long placement, String type, int anchorX, int made, int... rest) {
        NBTTagCompound t = new NBTTagCompound();
        t.setString("name", name);
        t.setIntArray("pos", new int[] { 5, 60, -3 });
        t.setByte("facing", (byte) 2);
        t.setLong("placement", placement);
        t.setString("type", type);
        t.setIntArray("anchor", new int[] { anchorX, 60, -10 });
        t.setInteger("made", made);
        t.setInteger("group", 1);
        t.setIntArray("rest", rest);
        return SavedPlace.read(t);
    }

    private static List<SavedPlace> of(ChunkPlaces places, Object chunk) {
        List<SavedPlace> out = new ArrayList<>();
        places.each((c, here) -> {
            if (c == chunk) {
                out.addAll(here);
            }
        });
        return out;
    }

    @Test
    void aSavedPlaceComesBackAsItWas() {
        ChunkPlaces places = new ChunkPlaces();
        Object chunk = new Object();
        places.add(chunk, place("2/guard", 7, "mod:fort", 1, 3, 0, 4));
        places.add(chunk, place("boss", 7, "mod:fort", 1, 0));
        NBTTagCompound data = new NBTTagCompound();
        places.save(chunk, data);
        NBTTagCompound first = data.copy();

        ChunkPlaces later = new ChunkPlaces();
        Object loaded = new Object();
        later.read(loaded, data);
        SavedPlace p = of(later, loaded).get(0);
        assertEquals("2/guard", p.name);
        assertArrayEquals(new int[] { 5, 60, -3, 2 }, new int[] { p.x, p.y, p.z, p.facing });
        assertEquals(7, p.placement);
        assertEquals("mod:fort", p.type.toString());
        assertEquals(3, p.state.made());
        assertEquals(1, p.state.group());
        assertArrayEquals(new int[] { 0, 4 }, p.state.rest());
        NBTTagCompound again = new NBTTagCompound();
        later.save(loaded, again);
        assertEquals(first, again);
    }

    @Test
    void allNumbersOfAPlaceAreSaved() {
        NBTTagCompound t = place("guard", 7, "mod:fort", 1, 4, 0, 2).write();
        t.setInteger("next", 9);
        t.setIntArray("living", new int[] { 1, -2, 3, -4, 5, 6, 7, 8 });
        t.setIntArray("owed", new int[] { 6, 3 });
        t.setInteger("wait", 777);
        SavedPlace p = SavedPlace.read(SavedPlace.read(t).write());
        assertEquals(4, p.state.made());
        assertEquals(9, p.state.nextNumber());
        assertEquals(1, p.state.group());
        assertArrayEquals(new int[] { 0, 2 }, p.state.rest());
        assertArrayEquals(new int[] { 1, -2, 3, -4, 5, 6, 7, 8 }, p.state.living());
        assertArrayEquals(new int[] { 6, 3 }, p.state.owed());
        assertEquals(777, p.state.waits());
    }

    @Test
    void aSavedCopyDoesNotChangeWithThePlace() {
        ChunkPlaces places = new ChunkPlaces();
        Object chunk = new Object();
        SavedPlace p = place("boss", 7, "mod:fort", 1, 0, 2);
        places.add(chunk, p);
        NBTTagCompound data = new NBTTagCompound();
        places.save(chunk, data);
        NBTTagCompound before = data.copy();
        p.state.count(0, java.util.UUID.randomUUID());
        assertEquals(before, data);
    }

    @Test
    void aPartWrittenAgainKeepsWhatItsPlacesDid() {
        ChunkPlaces places = new ChunkPlaces();
        Object chunk = new Object();
        assertTrue(places.add(chunk, place("boss", 7, "mod:fort", 1, 1, 0)));
        assertFalse(places.add(chunk, place("boss", 7, "mod:fort", 1, 0)));
        assertEquals(1, of(places, chunk).size());
        assertEquals(1, of(places, chunk).get(0).state.made());
        assertTrue(places.add(chunk, place("guard", 7, "mod:fort", 1, 0)));
        assertTrue(places.add(chunk, place("boss", 8, "mod:fort", 1, 0)));
        assertEquals(3, of(places, chunk).size());
    }

    @Test
    void anotherStructureWithTheSameNumberReplacesTheOldPlaces() {
        for (SavedPlace other : new SavedPlace[] { place("boss", 7, "mod:tower", 1, 0), place("boss", 7, "mod:fort", 2, 0) }) {
            ChunkPlaces places = new ChunkPlaces();
            Object chunk = new Object();
            places.add(chunk, place("boss", 7, "mod:fort", 1, 1, 0));
            places.add(chunk, place("guard", 7, "mod:fort", 1, 1, 0));
            places.add(chunk, place("boss", 6, "mod:fort", 1, 1, 0));
            assertTrue(places.add(chunk, other));
            List<SavedPlace> here = of(places, chunk);
            assertEquals(2, here.size());
            assertEquals(6, here.get(0).placement);
            assertEquals(0, here.get(1).state.made());
        }
    }

    @Test
    void chunksWithoutPlacesGetNoData() {
        ChunkPlaces places = new ChunkPlaces();
        Object chunk = new Object();
        places.read(chunk, new NBTTagCompound());
        NBTTagCompound data = new NBTTagCompound();
        places.save(chunk, data);
        assertTrue(data.isEmpty());
        assertTrue(of(places, chunk).isEmpty());
    }

    @Test
    void damagedPlacesAreLeftOut() {
        NBTTagList list = new NBTTagList();
        list.appendTag(new NBTTagCompound());
        for (String key : new String[] { "pos", "anchor", "type" }) {
            NBTTagCompound broken = place("boss", 7, "mod:fort", 1, 0).write();
            broken.removeTag(key);
            list.appendTag(broken);
        }
        list.appendTag(place("boss", 7, "mod:fort", 1, 0).write());
        NBTTagCompound data = new NBTTagCompound();
        data.setTag(ChunkPlaces.TAG, list);
        ChunkPlaces places = new ChunkPlaces();
        Object chunk = new Object();
        places.read(chunk, data);
        assertEquals(1, of(places, chunk).size());
        assertNull(SavedPlace.read(new NBTTagCompound()));
    }
}
