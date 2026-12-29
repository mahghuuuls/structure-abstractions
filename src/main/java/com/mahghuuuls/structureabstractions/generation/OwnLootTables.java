package com.mahghuuuls.structureabstractions.generation;

import com.google.common.cache.LoadingCache;
import com.google.gson.Gson;
import net.minecraft.util.ResourceLocation;
import net.minecraft.world.World;
import net.minecraft.world.storage.loot.LootTable;
import net.minecraft.world.storage.loot.LootTableManager;
import net.minecraftforge.common.DimensionManager;
import net.minecraftforge.common.ForgeHooks;
import net.minecraftforge.event.LootTableLoadEvent;
import net.minecraftforge.fml.common.eventhandler.EventPriority;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;

import javax.annotation.Nullable;
import java.io.File;
import java.lang.reflect.Field;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.function.Consumer;

/**
 * Gives the loot tables of the pack template folder to the game, in every world, as if they lay in
 * the world's own folder for loot tables. This is the one class that reaches into the game's
 * manager of loot tables, whose store is closed to mods. When that fails, the game goes on without
 * these tables, and {@link #has} says so.
 */
public final class OwnLootTables {

    /** The most characters of the game's words about a mistake; it repeats a wrong name whole. */
    private static final int MOST_WORDS = 300;

    /** What one manager got from here. */
    private static final class Given {
        final Map<ResourceLocation, LootTable> tables = new HashMap<>();
        /** Why files are not used by this manager: the world or a mod has a table of the name, or the file can no longer be read. */
        final Map<ResourceLocation, String> notUsed = new HashMap<>();
        final Set<ResourceLocation> unreadable = new HashSet<>();
        /** Why this manager takes nothing; null while it does. */
        @Nullable
        String failed;
    }

    /** The closed fields of the game's class, found by their types, of which it has one each. */
    private static final class Reach {
        /** Null when it cannot be reached; then no file can be checked. */
        @Nullable
        static final Gson READER;
        static final Field STORE;
        static final Field FOLDER;
        /** Why nothing can be given to any manager; null when it can. */
        @Nullable
        static final String CLOSED;

        static {
            Gson reader = null;
            Field store = null;
            Field folder = null;
            String closed = null;
            try {
                reader = (Gson) field(Gson.class).get(null);
                store = field(LoadingCache.class);
                folder = field(File.class);
            } catch (IllegalAccessException | RuntimeException | LinkageError e) {
                closed = String.valueOf(e.getMessage());
            }
            READER = reader;
            STORE = store;
            FOLDER = folder;
            CLOSED = closed;
        }

        private static Field field(Class<?> type) {
            Field found = null;
            for (Field field : LootTableManager.class.getDeclaredFields()) {
                if (field.getType() == type) {
                    if (found != null) {
                        throw new IllegalStateException("the game's loot table manager has more than one " + type.getSimpleName());
                    }
                    found = field;
                }
            }
            if (found == null) {
                throw new IllegalStateException("the game's loot table manager has no " + type.getSimpleName());
            }
            found.setAccessible(true);
            return found;
        }
    }

    private final Map<ResourceLocation, String> files;
    private final Consumer<String> warn;
    /** Mods make managers of their own, some on the thread of the player's game; so every use is guarded. */
    private final Map<LootTableManager, Given> given = new WeakHashMap<>();
    private final Set<String> said = new HashSet<>();
    /** What the manager of the running server got; null before {@link #prepare}. */
    @Nullable
    private Given server;

    /** @param files the text of each own table, in the form of the game, already checked with {@link #problem} */
    public OwnLootTables(Map<ResourceLocation, String> files, Consumer<String> warn) {
        this.files = Collections.unmodifiableMap(new LinkedHashMap<>(files));
        this.warn = warn;
    }

    /** Why the game cannot read this text as a loot table, or null when it can, or when nobody can tell. */
    @Nullable
    public static String problem(ResourceLocation name, String json) {
        if (Reach.READER == null) {
            // The tables are missing for another reason, which is told once.
            return null;
        }
        try {
            read(name, json);
            return null;
        } catch (RuntimeException | LinkageError e) {
            return words(e);
        }
    }

    private static String words(Throwable e) {
        // Gson puts the name of its own error before the words that help.
        String words = String.valueOf(e instanceof LinkageError || e.getMessage() == null ? e : e.getMessage()).replaceFirst("^[\\w.]+Exception: ", "");
        return words.length() <= MOST_WORDS ? words : words.substring(0, MOST_WORDS) + "...";
    }

    /** Reads as a table of a world's folder: its parts need no names, and other mods are not asked to change it. */
    private static LootTable read(ResourceLocation name, String json) {
        LootTable table = ForgeHooks.loadLootTable(Reach.READER, name, json, true, null);
        if (table == null) {
            throw new IllegalArgumentException("it is empty");
        }
        return table;
    }

    /** Whether the game has this table from here. */
    synchronized boolean has(ResourceLocation table) {
        return files.containsKey(table) && Reach.CLOSED == null && (server == null || server.failed == null && !server.unreadable.contains(table));
    }

    /** Why the running server does not use the loot file of this name; null when it does, or when there is no such file. */
    @Nullable
    synchronized String notUsed(String file) {
        for (ResourceLocation name : files.keySet()) {
            if (nameOf(name).equals(file)) {
                return Reach.CLOSED != null ? "it cannot be given to the game: " + Reach.CLOSED : server == null ? null
                        : server.failed != null ? "it cannot be given to the game: " + server.failed : server.notUsed.get(name);
            }
        }
        return null;
    }

    private static String nameOf(ResourceLocation table) {
        return table.getNamespace() + "/" + table.getPath() + ".loot.json";
    }

    /** Gives the tables to the manager of a server's world, before anybody asks {@link #has} for it. */
    synchronized void prepare(World world) {
        if (files.isEmpty()) {
            return;
        }
        if (Reach.CLOSED != null) {
            say("The loot files of the pack template folder cannot be given to the game; no structure that needs one is placed: " + Reach.CLOSED);
            return;
        }
        LootTableManager manager = world.getLootTableManager();
        giveTo(manager, false);
        server = given.get(manager);
    }

    /** The game makes a manager for a world, or loads its tables again: it posts this for each table of its own and of mods. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onTableLoaded(LootTableLoadEvent event) {
        giveTo(event.getLootTableManager(), true);
    }

    /** For a world that replaces every table of the game: then nothing is posted when its tables are loaded again. */
    @SubscribeEvent
    public void onServerTick(TickEvent.ServerTickEvent event) {
        World world = event.phase == TickEvent.Phase.END && !files.isEmpty() ? DimensionManager.getWorld(0) : null;
        if (world != null) {
            giveTo(world.getLootTableManager(), false);
        }
    }

    /**
     * Never throws: that would stop a world from loading. A manager that fails is left alone from
     * then on; the others are not touched by that.
     *
     * @param manager null when another mod posts the game's event without one
     * @param again   whether to look again for tables of the same name that the world or a mod has
     */
    synchronized void giveTo(@Nullable LootTableManager manager, boolean again) {
        if (manager == null || files.isEmpty() || Reach.CLOSED != null) {
            return;
        }
        Given mine = given.computeIfAbsent(manager, m -> new Given());
        if (mine.failed != null) {
            return;
        }
        try {
            @SuppressWarnings("unchecked")
            LoadingCache<ResourceLocation, LootTable> store = (LoadingCache<ResourceLocation, LootTable>) Reach.STORE.get(manager);
            if (again) {
                mine.notUsed.keySet().retainAll(mine.unreadable);
            }
            for (ResourceLocation name : files.keySet()) {
                LootTable table = mine.tables.get(name);
                if (mine.notUsed.containsKey(name) || table != null && store.getIfPresent(name) == table) {
                    continue;
                }
                String other = LootTableFiles.owner((File) Reach.FOLDER.get(manager), name);
                if (other != null) {
                    notUsed(mine, name, other + " has a loot table " + name + ", and that one counts");
                    continue;
                }
                if (table == null) {
                    // It was read once when the game started; the code of another mod can still fail now.
                    try {
                        table = read(name, files.get(name));
                    } catch (RuntimeException | LinkageError e) {
                        mine.unreadable.add(name);
                        notUsed(mine, name, "the game cannot read it as a loot table: " + words(e));
                        continue;
                    }
                    mine.tables.put(name, table);
                }
                store.put(name, table);
            }
        } catch (IllegalAccessException | RuntimeException | LinkageError e) {
            mine.failed = String.valueOf(e);
            say("The loot files of the pack template folder cannot be given to one of the game's loot table managers: " + e);
        }
    }

    private void notUsed(Given mine, ResourceLocation name, String why) {
        mine.notUsed.put(name, why);
        say("Loot file " + nameOf(name) + " is not used: " + why);
    }

    private void say(String message) {
        if (said.add(message)) {
            warn.accept(message);
        }
    }

    /** A server starts or has stopped: the next one is looked at anew, and it says again what is worth knowing. */
    public synchronized void reset() {
        said.clear();
        server = null;
    }
}
