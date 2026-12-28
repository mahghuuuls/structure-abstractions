package com.mahghuuuls.structureabstractions.definition;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.ResourceLocation;

/** One body that arrives: its kind, its data and the bodies that ride it. Immutable. */
public final class CreatureBody {

    private final ResourceLocation id;
    private final NBTTagCompound data;
    private final List<CreatureBody> riders;

    CreatureBody(ResourceLocation id, NBTTagCompound data, List<CreatureBody> riders) {
        this.id = id;
        this.data = data;
        this.riders = Collections.unmodifiableList(riders);
    }

    public ResourceLocation id() {
        return id;
    }

    /** A copy of its data, without its riders and without what belongs to one single creature. */
    public NBTTagCompound data() {
        return data.copy();
    }

    public List<CreatureBody> riders() {
        return riders;
    }

    /** Its kind, then the kinds of all its riders, also of riders on riders. */
    public List<ResourceLocation> kinds() {
        List<ResourceLocation> all = new ArrayList<>();
        all.add(id);
        riders.forEach(r -> all.addAll(r.kinds()));
        return all;
    }
}
