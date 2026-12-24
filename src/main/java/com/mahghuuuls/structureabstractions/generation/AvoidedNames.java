package com.mahghuuuls.structureabstractions.generation;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.nio.file.InvalidPathException;
import java.nio.file.LinkOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.function.Consumer;
import java.util.function.Function;

import javax.annotation.Nullable;

import net.minecraft.nbt.CompressedStreamTools;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.world.World;
import net.minecraft.world.WorldServer;
import net.minecraft.world.gen.structure.MapGenStructureData;
import net.minecraft.world.storage.MapStorage;
import net.minecraft.world.storage.WorldSavedData;
import net.minecraftforge.common.WorldSpecificSaveHandler;

/**
 * The names from the configuration under which generators of other mods record their structures.
 * The game keeps every kind of saved data of a world under one list of names, and data that is
 * asked for with the wrong class is lost for the mod that owns it. So a name is only asked for
 * when its data cannot be something else.
 * <p>
 * Server thread only.
 */
public final class AvoidedNames {

    private final Set<String> names;
    /** Names that need no line when nothing was recorded under them. */
    private final Set<String> quiet;
    private final Consumer<String> warn;
    /** Names that hold other saved data, by the world storage in which they do. */
    private final Map<MapStorage, Set<String>> other = new WeakHashMap<>();
    /** Names whose file was read, or whose data is in memory, by the world storage; from then on the data can only come from memory. */
    private final Map<MapStorage, Set<String>> looked = new WeakHashMap<>();
    private final Set<String> found = new HashSet<>();
    private final Set<String> warned = new HashSet<>();

    /**
     * @param names the names from the configuration
     * @param quiet those of them that are there by default, for mods a pack may not have
     * @param warn  receives one line for a name that belongs to other data
     */
    public AvoidedNames(Collection<String> names, Collection<String> quiet, Consumer<String> warn) {
        this.names = new LinkedHashSet<>(names);
        this.names.removeAll(Arrays.asList(VanillaStructureIndex.NAMES));
        this.quiet = new HashSet<>(quiet);
        this.warn = warn;
    }

    /** No name but those of the game. */
    static AvoidedNames none() {
        return new AvoidedNames(new ArrayList<>(), new ArrayList<>(), line -> { });
    }

    Set<String> names() {
        return names;
    }

    /** The structures recorded under the name in the world, or null when there are none. */
    @Nullable
    MapGenStructureData record(World world, String name) {
        return record(world.getPerWorldStorage(), n -> new WorldSpecificSaveHandler((WorldServer) world, world.getSaveHandler()).getMapFileFromName(n), name,
                world.provider.getDimension());
    }

    @Nullable
    MapGenStructureData record(MapStorage storage, Function<String, File> files, String name, int dimension) {
        if (other.computeIfAbsent(storage, s -> new HashSet<>()).contains(name)) {
            return null;
        }
        Set<String> known = looked.computeIfAbsent(storage, s -> new HashSet<>());
        if (!known.contains(name)) {
            // The file can also come later, when the mod that owns it saves for the first time.
            File file = files.apply(name);
            if (file != null && file.exists()) {
                if (!named(file, name)) {
                    return null;
                }
                if (!holdsStructures(file)) {
                    return notStructures(storage, name, dimension);
                }
                known.add(name);
            }
        }
        // Data in memory comes back as it is, whatever class is asked for.
        WorldSavedData data = storage.getOrLoadData(MapGenStructureData.class, name);
        if (data == null) {
            return null;
        }
        if (!(data instanceof MapGenStructureData)) {
            return notStructures(storage, name, dimension);
        }
        found.add(name);
        known.add(name);
        return (MapGenStructureData) data;
    }

    /** Where letter case does not tell files apart, a name in other letters would open the file of another name, and its data would exist twice. */
    private static boolean named(File file, String name) {
        try {
            return file.toPath().toRealPath(LinkOption.NOFOLLOW_LINKS).getFileName().toString().equals(name + ".dat");
        } catch (InvalidPathException e) {
            // On Windows a name with a colon opens a file but is no path, so its letters cannot be compared.
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    private static boolean holdsStructures(File file) {
        try (FileInputStream in = new FileInputStream(file)) {
            NBTTagCompound saved = CompressedStreamTools.readCompressed(in);
            return saved.getCompoundTag("data").hasKey("Features", 10);
        } catch (IOException | RuntimeException e) {
            return false;
        }
    }

    @Nullable
    private MapGenStructureData notStructures(MapStorage storage, String name, int dimension) {
        other.get(storage).add(name);
        if (warned.add(name)) {
            warn.accept("The name \"" + name + "\" in the setting avoidStructures belongs to other saved data in dimension " + dimension
                    + ", not to structures. The library does not read it there.");
        }
        return null;
    }

    /**
     * One line that names what no generator recorded a structure under in this run, or null.
     *
     * @param worlds the worlds that are still loaded, asked once more for names that were never found
     */
    @Nullable
    public String neverFound(World[] worlds) {
        List<String> missing = new ArrayList<>();
        for (String name : names) {
            for (int i = 0; i < worlds.length && !found.contains(name); i++) {
                record(worlds[i], name);
            }
            if (!found.contains(name) && !warned.contains(name) && !quiet.contains(name)) {
                missing.add(name);
            }
        }
        return missing.isEmpty() ? null : "In this run no dimension recorded a structure under these names of the setting avoidStructures: "
                + String.join(", ", missing) + ". Such a name is wrong, or nobody was in its dimension.";
    }

    /** A new server run starts. */
    public void reset() {
        other.clear();
        looked.clear();
        found.clear();
        warned.clear();
    }
}
