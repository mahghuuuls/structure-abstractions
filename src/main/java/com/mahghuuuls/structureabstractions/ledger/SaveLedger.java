package com.mahghuuuls.structureabstractions.ledger;

import java.util.HashMap;
import java.util.Map;

import javax.annotation.Nullable;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.ResourceLocation;
import net.minecraft.world.storage.WorldSavedData;

/**
 * Save-wide library data, kept once per save in the overworld's data folder: the next placement
 * id, and the occurrence counts of each structure type in each dimension, for both limit scopes.
 * A count only grows, except that an operator's release of a suspended placement frees its slot.
 * What it answers includes the slots of requested placements, which their own file holds.
 */
public final class SaveLedger extends WorldSavedData implements PlacementLedger.IdSource, PlacementLedger.SaveSlots {

    static final String NAME = "structureabstractions_counts";

    private long nextId = 1;
    private final Map<ResourceLocation, Map<Integer, Integer>> counts = new HashMap<>();
    /** The save's requested placements, once {@link Ledgers} has opened them: their slots are counted from them, never saved here. */
    @Nullable
    private RequestStore requests;

    /** Called by Minecraft's saved-data storage. */
    public SaveLedger(String name) {
        super(name);
    }

    @Override
    public void readFromNBT(NBTTagCompound nbt) {
        nextId = Math.max(1, nbt.getLong("nextId"));
        counts.clear();
        NBTTagCompound types = nbt.getCompoundTag("counts");
        for (String type : types.getKeySet()) {
            NBTTagCompound dims = types.getCompoundTag(type);
            Map<Integer, Integer> byDim = new HashMap<>();
            for (String dim : dims.getKeySet()) {
                try {
                    byDim.put(Integer.parseInt(dim), Math.max(0, dims.getInteger(dim)));
                } catch (NumberFormatException e) {
                    // A damaged entry is skipped; the dimension's records raise it again when they load.
                }
            }
            counts.put(new ResourceLocation(type), byDim);
        }
    }

    @Override
    public NBTTagCompound writeToNBT(NBTTagCompound nbt) {
        nbt.setLong("nextId", nextId);
        NBTTagCompound types = new NBTTagCompound();
        for (Map.Entry<ResourceLocation, Map<Integer, Integer>> e : counts.entrySet()) {
            NBTTagCompound dims = new NBTTagCompound();
            for (Map.Entry<Integer, Integer> d : e.getValue().entrySet()) {
                dims.setInteger(Integer.toString(d.getKey()), d.getValue());
            }
            types.setTag(e.getKey().toString(), dims);
        }
        nbt.setTag("counts", types);
        return nbt;
    }

    @Override
    public void keepAbove(long usedId) {
        if (nextId <= usedId) {
            nextId = usedId + 1;
            markDirty();
        }
    }

    @Override
    public long next() {
        long id = nextId++;
        markDirty();
        return id;
    }

    @Override
    public int taken(ResourceLocation type) {
        int n = 0;
        for (int c : counts.getOrDefault(type, new HashMap<>()).values()) {
            n += c;
        }
        return requests == null ? n : n + requests.slotsTaken(type);
    }

    @Override
    public int taken(int dimension, ResourceLocation type) {
        int n = counts.getOrDefault(type, new HashMap<>()).getOrDefault(dimension, 0);
        return requests == null ? n : n + requests.slotsTaken(dimension, type);
    }

    @Override
    public void take(int dimension, ResourceLocation type) {
        counts.computeIfAbsent(type, t -> new HashMap<>()).merge(dimension, 1, Integer::sum);
        markDirty();
    }

    /** The save's requested placements, or null before they were opened. */
    @Nullable
    RequestStore requests() {
        return requests;
    }

    /** Takes the save's requested placements; later ids are higher than theirs. */
    void setRequests(RequestStore store) {
        requests = store;
        keepAbove(store.highestId());
    }

    /** Why the counts file cannot be read, or null when it can. */
    @Nullable
    String unreadable;

    /** Whether {@link Ledgers} has read the file itself this server run. */
    boolean fileChecked;

    /** Never saved while unreadable, so the file is kept as it is. */
    @Override
    public boolean isDirty() {
        return unreadable == null && super.isDirty();
    }

    @Override
    public void release(int dimension, ResourceLocation type) {
        Map<Integer, Integer> byDim = counts.get(type);
        Integer now = byDim == null ? null : byDim.get(dimension);
        if (now != null && now > 0) {
            byDim.put(dimension, now - 1);
            markDirty();
        }
    }

    @Override
    public void atLeast(int dimension, ResourceLocation type, int count) {
        Map<Integer, Integer> byDim = counts.computeIfAbsent(type, t -> new HashMap<>());
        if (byDim.getOrDefault(dimension, 0) < count) {
            byDim.put(dimension, count);
            markDirty();
        }
    }
}
