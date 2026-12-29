package com.mahghuuuls.structureabstractions.definition;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

import javax.annotation.Nullable;

import net.minecraft.util.ResourceLocation;

/** Which loot tables the chests of a structure get: one for all, or one for those at markers of a name. Immutable. */
public final class LootRule {

    @Nullable
    private final ResourceLocation all;
    private final Map<String, ResourceLocation> markers;

    /** @param all the table of every chest that no marker names, or null to leave those as they are */
    public LootRule(@Nullable ResourceLocation all, Map<String, ResourceLocation> markers) {
        this.all = all;
        this.markers = Collections.unmodifiableMap(new LinkedHashMap<>(markers));
    }

    /**
     * The table for a chest, or null when it keeps what it has.
     *
     * @param marker the author's name of the marker at the chest, or null when there is none
     */
    @Nullable
    public ResourceLocation table(@Nullable String marker) {
        ResourceLocation own = marker == null ? null : markers.get(marker);
        return own != null ? own : all;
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
