package com.mahghuuuls.structureabstractions.ledger;

import javax.annotation.Nullable;

import net.minecraft.world.World;
import net.minecraft.world.storage.MapStorage;

/** Finds the ledger of a server world, creating its saved data on first use. */
public final class Ledgers {

    private Ledgers() {
    }

    /**
     * The world's ledger, or null when its saved data cannot be read.
     *
     * @param world a server world
     */
    @Nullable
    public static PlacementLedger of(World world) {
        LedgerData data = ledgerData(world);
        SaveLedger save = saveData(world);
        return data.ledger(world.provider.getDimension(), save, save);
    }

    /** Why the world's ledger cannot be read, or null when it can. */
    @Nullable
    public static String unreadableReason(World world) {
        LedgerData data = ledgerData(world);
        SaveLedger save = saveData(world);
        data.ledger(world.provider.getDimension(), save, save);
        return data.unreadableReason();
    }

    private static LedgerData ledgerData(World world) {
        MapStorage storage = world.getPerWorldStorage();
        LedgerData data = (LedgerData) storage.getOrLoadData(LedgerData.class, LedgerData.NAME);
        if (data == null) {
            data = new LedgerData(LedgerData.NAME);
            storage.setData(LedgerData.NAME, data);
        }
        return data;
    }

    private static SaveLedger saveData(World world) {
        MapStorage storage = world.getMapStorage();
        SaveLedger data = (SaveLedger) storage.getOrLoadData(SaveLedger.class, SaveLedger.NAME);
        if (data == null) {
            data = new SaveLedger(SaveLedger.NAME);
            storage.setData(SaveLedger.NAME, data);
        }
        return data;
    }
}
