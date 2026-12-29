package com.mahghuuuls.structureabstractions.definition;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

import javax.annotation.Nullable;

import net.minecraft.util.ResourceLocation;

/** Which loot tables the chests of a structure get: one for all, or one for those at markers of a name. Immutable. */
public final class LootRule {

    @Nullable
    private final ResourceLocation all;
    /** The first name wins where a chest has several of them. */
    private final Map<String, ResourceLocation> markers;

    /** @param all the table of every chest that no marker names, or null to leave those as they are */
    public LootRule(@Nullable ResourceLocation all, Map<String, ResourceLocation> markers) {
        this.all = all;
        this.markers = Collections.unmodifiableMap(new LinkedHashMap<>(markers));
    }

    /**
     * The table for a chest, or null when it keeps what it has.
     *
     * @param atChest the author's names of the markers at the chest
     */
    @Nullable
    public ResourceLocation table(Collection<String> atChest) {
        for (Map.Entry<String, ResourceLocation> marker : markers.entrySet()) {
            if (atChest.contains(marker.getKey())) {
                return marker.getValue();
            }
        }
        return all;
    }

    /**
     * This rule with a change on top: the change wins, and one for all chests also takes those that
     * this rule names by a marker.
     *
     * @param before the rule that is changed, or null when there is none
     */
    private static LootRule changed(@Nullable LootRule before, LootRule change) {
        if (before == null || change.all != null) {
            return change;
        }
        Map<String, ResourceLocation> markers = new LinkedHashMap<>(change.markers);
        before.markers.forEach(markers::putIfAbsent);
        return new LootRule(before.all, markers);
    }

    /** Two changes that do not name the same chests as one; the names of the first one come first. */
    private static LootRule both(LootRule one, LootRule other) {
        Map<String, ResourceLocation> markers = new LinkedHashMap<>(one.markers);
        markers.putAll(other.markers);
        return new LootRule(one.all != null ? one.all : other.all, markers);
    }

    /** The rule that comes out of a type's own rule and the loot changes for it; null when there is neither. */
    @Nullable
    public static LootRule of(@Nullable LootRule own, Collection<LootChange> changes) {
        LootRule change = null;
        for (LootChange one : changes) {
            change = change == null ? one.rule : both(change, one.rule);
        }
        return change == null ? own : changed(own, change);
    }

    /** Which chests both rules name in the same way, in words for a message; null when there are none. */
    @Nullable
    String sameChests(LootRule other) {
        if (all != null && other.all != null) {
            return "all chests";
        }
        for (String name : other.markers.keySet()) {
            if (markers.containsKey(name)) {
                return "the chests at the marker \"" + name + "\"";
            }
        }
        return null;
    }

    /**
     * Which of its tables do not exist, in words for a message; null when all do.
     *
     * @param exists whether the game can use a table
     * @param named  whether a loot file has the name of a table
     */
    @Nullable
    public String missing(Predicate<ResourceLocation> exists, Predicate<ResourceLocation> named) {
        List<String> missing = new ArrayList<>();
        boolean file = false;
        for (ResourceLocation table : tables()) {
            if (!exists.test(table)) {
                missing.add(table.toString());
                file |= named.test(table);
            }
        }
        return missing.isEmpty() ? null : "\"loot\" names " + String.join(", ", missing) + ", but this world, the mods, the loot files and the game have no loot table of "
                + (missing.size() == 1 ? "this name" : "these names") + (file ? " that the game can use; a loot file has the name, see the files command" : "");
    }

    /** The marker names that have a table of their own. */
    public Set<String> markers() {
        return markers.keySet();
    }

    /** Every table that it names, each once. */
    public Set<ResourceLocation> tables() {
        Set<ResourceLocation> tables = new LinkedHashSet<>(markers.values());
        if (all != null) {
            tables.add(all);
        }
        return tables;
    }
}
