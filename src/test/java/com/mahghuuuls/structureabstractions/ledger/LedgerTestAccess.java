package com.mahghuuuls.structureabstractions.ledger;

import java.io.File;
import java.util.List;

import com.mahghuuuls.structureabstractions.geometry.Box;

import net.minecraft.world.MinecraftException;

/** Lets tests in other packages reach the ledger's gate entries without a world. */
public final class LedgerTestAccess {

    private LedgerTestAccess() {
    }

    /** The ledger as it would be saved. */
    public static net.minecraft.nbt.NBTTagCompound write(PlacementLedger ledger) {
        return LedgerCodec.write(ledger);
    }

    /** The ledger as a later server run reads it. */
    public static PlacementLedger reloaded(PlacementLedger ledger) {
        PlacementLedger loaded = ledgerForRequests(0);
        try {
            LedgerCodec.read(LedgerCodec.write(ledger), loaded);
        } catch (LedgerCodec.UnreadableLedgerException e) {
            throw new AssertionError(e);
        }
        return loaded;
    }

    /** The requested placements of a save that has none; nothing is ever written. */
    static RequestStore noRequests() {
        return new RequestStore(new File("no such folder", "requests.dat"), () -> {
            throw new MinecraftException("this test saves no request");
        });
    }

    /** A ledger that takes requested placements and keeps their records in memory only. */
    public static PlacementLedger ledgerForRequests(int dimension) {
        SaveLedger save = new SaveLedger(SaveLedger.NAME);
        return new PlacementLedger(dimension, save, save, new PlacementLedger.RequestRecords() {
            @Override
            public void begin(Placement placement) {
            }

            @Override
            public void changed(Placement placement) {
            }
        }, () -> { });
    }

    /**
     * Treats the ledger's requested placements as a later server run does when it opens their records.
     * @param saved whether the saved world holds their finished builds
     */
    public static void openAgain(PlacementLedger ledger, boolean saved) {
        for (Placement p : ledger.all()) {
            RequestStore.checkOpened(p, any -> saved);
        }
    }

    /** Gives a placement another island record, as one read from a save of another set of mods. */
    public static void setIsland(Placement placement, IslandRecord record) {
        placement.setIsland(record);
    }

    /** As {@link ExternalStructureGate#record}. */
    public static ExternalStructureGate.Result recordExternal(PlacementLedger ledger, String adapter, String key, Box envelope, List<Box> entrances) {
        return ledger.recordExternal(adapter, key, envelope, entrances);
    }
}
