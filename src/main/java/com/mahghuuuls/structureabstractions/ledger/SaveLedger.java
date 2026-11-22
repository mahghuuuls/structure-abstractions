package com.mahghuuuls.structureabstractions.ledger;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.world.storage.WorldSavedData;

/** Save-wide library data, kept once per save in the overworld's data folder: the next placement id. */
public final class SaveLedger extends WorldSavedData implements PlacementLedger.IdSource {

    static final String NAME = "structureabstractions_counts";

    private long nextId = 1;

    /** Called by Minecraft's saved-data storage. */
    public SaveLedger(String name) {
        super(name);
    }

    @Override
    public void readFromNBT(NBTTagCompound nbt) {
        nextId = Math.max(1, nbt.getLong("nextId"));
    }

    @Override
    public NBTTagCompound writeToNBT(NBTTagCompound nbt) {
        nbt.setLong("nextId", nextId);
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
}
