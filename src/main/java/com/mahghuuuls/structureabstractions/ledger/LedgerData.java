package com.mahghuuuls.structureabstractions.ledger;

import javax.annotation.Nullable;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.world.storage.WorldSavedData;

/**
 * Saves one dimension's ledger in that dimension's {@code data} folder. The ledger is built on
 * first use, once the dimension and id source are known; until then the saved tags are kept
 * as read, so saving never loses them.
 */
public final class LedgerData extends WorldSavedData {

    static final String NAME = "structureabstractions_ledger";

    private NBTTagCompound saved = new NBTTagCompound();
    private PlacementLedger ledger;
    private String unreadable;

    /** Called by Minecraft's saved-data storage. */
    public LedgerData(String name) {
        super(name);
    }

    @Override
    public void readFromNBT(NBTTagCompound nbt) {
        saved = nbt.copy();
    }

    @Override
    public NBTTagCompound writeToNBT(NBTTagCompound nbt) {
        NBTTagCompound out = ledger != null ? LedgerCodec.write(ledger) : saved;
        for (String key : out.getKeySet()) {
            nbt.setTag(key, out.getTag(key).copy());
        }
        return nbt;
    }

    /** The ledger, or null when the saved data could not be read; see {@link #unreadableReason()}. */
    @Nullable
    PlacementLedger ledger(int dimension, PlacementLedger.IdSource ids, PlacementLedger.SaveSlots slots) {
        if (ledger == null && unreadable == null) {
            PlacementLedger fresh = new PlacementLedger(dimension, ids, slots, this::markDirty);
            try {
                LedgerCodec.read(saved, fresh);
                for (Placement p : fresh.all()) {
                    ids.keepAbove(p.id());
                }
                fresh.syncSlots();
                ledger = fresh;
            } catch (LedgerCodec.UnreadableLedgerException e) {
                unreadable = e.getMessage();
            } catch (RuntimeException e) {
                unreadable = "saved placement data is damaged: " + e;
            }
        }
        return ledger;
    }

    @Nullable
    String unreadableReason() {
        return unreadable;
    }
}
