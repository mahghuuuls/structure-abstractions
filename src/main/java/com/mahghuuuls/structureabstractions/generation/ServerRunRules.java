package com.mahghuuuls.structureabstractions.generation;

import com.mahghuuuls.structureabstractions.definition.DefinitionRegistry;
import com.mahghuuuls.structureabstractions.definition.LootRule;
import com.mahghuuuls.structureabstractions.definition.StructureType;
import net.minecraft.util.ResourceLocation;
import net.minecraft.world.World;

import javax.annotation.Nullable;
import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * Which structure types may be newly placed in this run of a server, and which loot rule each has.
 * What the registry says holds for the whole game; loot tables exist only with a world, so a type
 * of a structure file can be held back in one world and be placed in the next. A type of a mod is
 * never held back here. Going on with a structure that was begun asks the registry alone.
 * <p>
 * The game makes land already while it looks for the start point of a new world, before it posts
 * the load of that world. So whoever is about to place something calls {@link #check} first.
 */
public final class ServerRunRules {

    private final DefinitionRegistry definitions;
    private final OwnLootTables own;
    private final Consumer<String> warn;
    /** Why types are held back in this run; null before a world was there to look into. */
    @Nullable
    private volatile Map<ResourceLocation, String> held;
    /** What a file asks for that this world does not have, by the name of the file. */
    private volatile Map<String, String> files = Collections.emptyMap();

    public ServerRunRules(DefinitionRegistry definitions, OwnLootTables own, Consumer<String> warn) {
        this.own = own;
        this.definitions = definitions;
        this.warn = warn;
    }

    /** Looks once in a server run whether the loot tables exist that structure files name, and warns of those that do not. */
    public void check(World world) {
        if (held == null) {
            own.prepare(world);
            File tables = new File(new File(world.getSaveHandler().getWorldDirectory(), "data"), "loot_tables");
            check(table -> own.has(table) || LootTableFiles.owner(tables, table) != null);
        }
    }

    void check(Predicate<ResourceLocation> exists) {
        Map<ResourceLocation, String> found = new LinkedHashMap<>();
        Map<String, String> byFile = new HashMap<>();
        for (StructureType type : definitions.types()) {
            LootRule loot = type.loot();
            if (loot == null || !type.enabled()) {
                continue;
            }
            List<String> missing = new ArrayList<>();
            for (ResourceLocation table : loot.tables()) {
                if (!exists.test(table)) {
                    missing.add(table.toString());
                }
            }
            if (!missing.isEmpty()) {
                String why = "\"loot\" names " + String.join(", ", missing) + ", but this world, the mods, the loot files and the game have no loot table of "
                        + (missing.size() == 1 ? "this name" : "these names");
                if (loot.tables().stream().anyMatch(table -> definitions.isLootFile(table) && missing.contains(table.toString()))) {
                    why += " that the game can use; a loot file has the name, see the files command";
                }
                String file = definitions.fileOf(type.id());
                found.put(type.id(), why);
                byFile.put(file, why);
                warn.accept("Structure file " + file + ": " + why + "; no new " + type.id() + " is placed in this world; this is looked at again when the world is loaded the next time");
            }
        }
        files = byFile;
        held = Collections.unmodifiableMap(found);
    }

    /** Why no new structure of the type is placed; empty when it may be. Before a world is there, what the registry says. */
    public List<String> against(StructureType type) {
        Map<ResourceLocation, String> now = held;
        String why = now == null ? null : now.get(type.id());
        return why == null ? type.disabledReasons() : Collections.singletonList(why);
    }

    /** As {@link #against(StructureType)}, for a caller that is about to place something in the world: looks into the world first. */
    List<String> against(World world, StructureType type) {
        check(world);
        return against(type);
    }

    /**
     * Why the file of this name does nothing in this world although it is sound: it asks for what
     * the world does not have, or is a loot file that the game did not take. Null when neither, or
     * before a world is there.
     */
    @Nullable
    public String missingFor(String file) {
        String why = files.get(file);
        return why != null || own == null ? why : own.notUsed(file);
    }

    boolean mayPlace(StructureType type) {
        return against(type).isEmpty();
    }

    /** The loot rule of a type in this run; null when it has none, or one whose tables do not all exist: its chests keep what they have. */
    @Nullable
    LootRule loot(StructureType type) {
        return mayPlace(type) ? type.loot() : null;
    }

    /** A server starts or has stopped: the next world is looked into anew. */
    public void reset() {
        held = null;
        files = Collections.emptyMap();
    }
}
