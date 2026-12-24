package com.mahghuuuls.structureabstractions.generation;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.function.Function;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import net.minecraft.nbt.CompressedStreamTools;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.world.World;
import net.minecraft.world.gen.structure.MapGenStructureData;
import net.minecraft.world.storage.MapStorage;
import net.minecraft.world.storage.SaveDataMemoryStorage;
import net.minecraft.world.storage.WorldSavedData;

/** Names of the configuration: only structure records are read under them, and no data of another mod is touched. */
class AvoidedNamesTest {

    /** What another mod keeps under a name. */
    public static final class Coins extends WorldSavedData {
        public Coins(String name) {
            super(name);
        }

        @Override
        public void readFromNBT(NBTTagCompound nbt) {
        }

        @Override
        public NBTTagCompound writeToNBT(NBTTagCompound compound) {
            return compound;
        }
    }

    @TempDir
    Path folder;

    private final List<String> lines = new ArrayList<>();
    private final MapStorage storage = new SaveDataMemoryStorage();

    private AvoidedNames names(String... names) {
        return new AvoidedNames(Arrays.asList(names), Collections.singletonList("SilverDungeon"), lines::add);
    }

    private Function<String, File> files() {
        return name -> new File(folder.toFile(), name + ".dat");
    }

    private File save(String name, NBTTagCompound data) throws IOException {
        File file = files().apply(name);
        NBTTagCompound root = new NBTTagCompound();
        root.setTag("data", data);
        try (FileOutputStream out = new FileOutputStream(file)) {
            CompressedStreamTools.writeCompressed(root, out);
        }
        return file;
    }

    @Test
    void aRecordOfStructuresIsReadOnceItIsThere() {
        AvoidedNames avoided = names("Tower");
        assertNull(avoided.record(storage, files(), "Tower", 7), "nothing recorded yet");
        MapGenStructureData towers = new MapGenStructureData("Tower");
        storage.setData("Tower", towers);
        assertSame(towers, avoided.record(storage, files(), "Tower", 7));
        assertNull(avoided.neverFound(new World[0]));
        assertTrue(lines.isEmpty());
    }

    @Test
    void dataOfAnotherClassInMemoryIsLeftAlone() {
        AvoidedNames avoided = names("Coins");
        Coins coins = new Coins("Coins");
        storage.setData("Coins", coins);
        assertNull(avoided.record(storage, files(), "Coins", 7));
        assertNull(avoided.record(storage, files(), "Coins", 7));
        assertSame(coins, storage.getOrLoadData(Coins.class, "Coins"));
        assertEquals(1, lines.size(), "one line for the run");
        assertTrue(lines.get(0).contains("\"Coins\"") && lines.get(0).contains("dimension 7"), lines.get(0));
        assertNull(avoided.neverFound(new World[0]), "it was named already");
    }

    @Test
    void aFileOfOtherDataIsReadOnce() throws IOException {
        NBTTagCompound purse = new NBTTagCompound();
        purse.setInteger("coins", 12);
        save("Coins", purse);
        int[] asked = new int[1];
        Function<String, File> counted = name -> {
            asked[0]++;
            return files().apply(name);
        };
        AvoidedNames avoided = names("Coins");
        for (int i = 0; i < 3; i++) {
            assertNull(avoided.record(storage, counted, "Coins", 7));
        }
        assertEquals(1, asked[0], "each chunk that is decided asks, so the file is not opened again");
    }

    @Test
    void aFileThatHoldsNoStructuresIsNeverLoaded() throws IOException {
        NBTTagCompound purse = new NBTTagCompound();
        purse.setInteger("coins", 12);
        File file = save("Coins", purse);
        byte[] before = Files.readAllBytes(file.toPath());
        // Asked for a record, this storage would make one and keep it instead of the other mod's data.
        MapStorage loads = new SaveDataMemoryStorage() {
            @Override
            public WorldSavedData getOrLoadData(Class<? extends WorldSavedData> type, String name) {
                setData(name, new MapGenStructureData(name));
                return super.getOrLoadData(type, name);
            }
        };
        AvoidedNames avoided = names("Coins");
        assertNull(avoided.record(loads, files(), "Coins", 7));
        assertNull(avoided.record(loads, files(), "Coins", 7), "nor when it is asked for again");
        assertEquals(1, lines.size());
        assertArrayEquals(before, Files.readAllBytes(file.toPath()));

        NBTTagCompound towers = new NBTTagCompound();
        towers.setTag("Features", new NBTTagCompound());
        save("Tower", towers);
        assertNotNull(names("Tower").record(loads, files(), "Tower", 7));
        assertEquals(1, lines.size());
        Files.write(files().apply("Broken").toPath(), new byte[] {1, 2, 3});
        assertNull(names("Broken").record(loads, files(), "Broken", 7), "a file that cannot be read may be anything");
        assertEquals(2, lines.size());
    }

    /** Loads what lies in the folder as the class it is asked for, as the game does. */
    private MapStorage loading() {
        return new SaveDataMemoryStorage() {
            @Override
            public WorldSavedData getOrLoadData(Class<? extends WorldSavedData> type, String name) {
                if (super.getOrLoadData(type, name) == null && files().apply(name).exists()) {
                    setData(name, new MapGenStructureData(name));
                }
                return super.getOrLoadData(type, name);
            }
        };
    }

    @Test
    void aFileThatComesLaterIsLookedAtFirst() throws IOException {
        AvoidedNames avoided = names("Coins");
        MapStorage loads = loading();
        assertNull(avoided.record(loads, files(), "Coins", 7), "no file yet");
        NBTTagCompound purse = new NBTTagCompound();
        purse.setInteger("coins", 12);
        save("Coins", purse);
        assertNull(avoided.record(loads, files(), "Coins", 7));
        assertEquals(1, lines.size());
    }

    @Test
    void aNameInOtherLettersIsAnotherName() throws IOException {
        NBTTagCompound towers = new NBTTagCompound();
        towers.setTag("Features", new NBTTagCompound());
        save("Tower", towers);
        MapStorage loads = loading();
        AvoidedNames avoided = names("tower");
        assertNull(avoided.record(loads, files(), "tower", 7), "else the towers would be loaded a second time");
        assertTrue(avoided.neverFound(new World[0]).contains("tower"));
        assertNotNull(names("Tower").record(loads, files(), "Tower", 7));
    }

    @Test
    void aNameWithAColonIsReadAsAnyOther() throws IOException {
        // Mods use such names; Windows keeps that data in a hidden part of a file, which has no path of its own.
        NBTTagCompound clouds = new NBTTagCompound();
        clouds.setTag("Features", new NBTTagCompound());
        String name = "aether_legacy:cold_aercloud";
        assertTrue(save(name, clouds).exists());
        AvoidedNames avoided = names(name);
        assertNotNull(avoided.record(loading(), files(), name, 7));
        assertNull(avoided.neverFound(new World[0]));
        assertTrue(lines.isEmpty());
    }

    @Test
    void namesThatNobodyRecordedAreNamedAtTheEndButNotTheDefaults() {
        AvoidedNames avoided = names("SilverDungeon", "Towr", "Village");
        assertFalse(avoided.names().contains("Village"), "the game's own names are read already");
        String line = avoided.neverFound(new World[0]);
        assertTrue(line.contains("Towr") && !line.contains("SilverDungeon"), line);
    }
}
