package com.mahghuuuls.structureabstractions.generation;

import com.mahghuuuls.structureabstractions.definition.DefinitionRegistry;
import com.mahghuuuls.structureabstractions.definition.FileState;
import com.mahghuuuls.structureabstractions.definition.LootChange;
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
 * never held back here: a loot change without its table is dropped instead. Going on with a structure that was begun asks the registry alone.
 * <p>
 * The game makes land already while it looks for the start point of a new world, before it posts
 * the load of that world. So whoever is about to place something calls {@link #check} first.
 */
public final class ServerRunRules {

    private final DefinitionRegistry definitions;
    private final OwnLootTables own;
    private final Consumer<String> warn;
    /** Whether the world, the game or a mod has a loot table; null before a world was there. */
    @Nullable
    private volatile Predicate<ResourceLocation> others;
    /** Why types are held back in this run; null before a world was there to look into. */
    @Nullable
    private volatile Map<ResourceLocation, String> held;
    /** What a file asks for that this world does not have, by the name of the file. */
    private volatile Map<String, String> files = Collections.emptyMap();
    private volatile Map<ResourceLocation, LootRule> loot = Collections.emptyMap();
    /** The loot changes that count in this run. */
    private volatile Map<ResourceLocation, List<LootChange>> changes = Collections.emptyMap();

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
            Predicate<ResourceLocation> theirs = table -> LootTableFiles.owner(tables, table) != null;
            check(table -> own.has(table) || theirs.test(table));
            others = theirs;
        }
    }

    void check(Predicate<ResourceLocation> exists) {
        Map<ResourceLocation, String> found = new LinkedHashMap<>();
        Map<String, String> byFile = new HashMap<>();
        Map<ResourceLocation, LootRule> rules = new HashMap<>();
        Map<ResourceLocation, List<LootChange>> used = new HashMap<>();
        for (StructureType type : definitions.types()) {
            if (!type.enabled()) {
                continue;
            }
            List<LootChange> sound = new ArrayList<>();
            used.put(type.id(), sound);
            for (LootChange change : definitions.lootChanges(type.id())) {
                String wrong = missing(change.rule, exists);
                if (wrong == null) {
                    sound.add(change);
                } else {
                    byFile.put(change.file, wrong);
                    warn.accept("Loot change " + change.file + ": " + wrong + "; it is not used in this world, and the chests of " + type.id() + " keep the loot they had without it");
                }
            }
            LootRule ofFile = type.loot();
            String why = ofFile == null ? null : missing(ofFile, exists);
            if (why != null) {
                String file = definitions.fileOf(type.id());
                found.put(type.id(), why);
                byFile.put(file, why);
                warn.accept("Structure file " + file + ": " + why + "; no new " + type.id() + " is placed in this world; this is looked at again when the world is loaded the next time");
                continue;
            }
            LootRule rule = LootRule.of(ofFile, sound);
            if (rule != null) {
                rules.put(type.id(), rule);
            }
        }
        files = byFile;
        loot = rules;
        changes = used;
        others = exists;
        held = Collections.unmodifiableMap(found);
    }

    @Nullable
    private String missing(LootRule rule, Predicate<ResourceLocation> exists) {
        return rule.missing(exists, definitions::isLootFile);
    }

    /**
     * The files as they are now, as {@link DefinitionRegistry#checkFiles} finds them, with the loot
     * tables of this world.
     *
     * @param one the id of a type or a loot table, or the name of a file; null for every file
     */
    public List<FileState> checkFiles(@Nullable String one) {
        return definitions.checkFiles(one, others);
    }

    /** A type as its files are now, as {@link DefinitionRegistry#validate} finds it, with the loot tables of this world. */
    @Nullable
    public DefinitionRegistry.TypeCheck validate(ResourceLocation id) {
        return definitions.validate(id, others);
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

    /**
     * The loot rule of a type in this run, with the loot changes for it; null when its chests keep
     * what they have, also for a type that is held back.
     */
    @Nullable
    public LootRule loot(World world, StructureType type) {
        // The game can load chunks before it says that the world is loaded.
        check(world);
        return loot.get(type.id());
    }

    /** The loot changes for a type that count in this run; before a world is there, those of the registry. */
    public List<LootChange> changes(StructureType type) {
        return held == null ? definitions.lootChanges(type.id()) : changes.getOrDefault(type.id(), Collections.<LootChange>emptyList());
    }

    /** A server starts or has stopped: the next world is looked into anew. */
    public void reset() {
        held = null;
        others = null;
        files = Collections.emptyMap();
        loot = Collections.emptyMap();
        changes = Collections.emptyMap();
    }
}
