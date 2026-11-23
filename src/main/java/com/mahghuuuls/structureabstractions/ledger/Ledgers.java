package com.mahghuuuls.structureabstractions.ledger;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.util.Arrays;

import javax.annotation.Nullable;

import net.minecraft.nbt.CompressedStreamTools;
import net.minecraft.world.World;
import net.minecraft.world.WorldServer;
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
        SaveLedger save = saveData(world);
        if (save.unreadable != null) {
            return null;
        }
        LedgerData data = ledgerData(world);
        PlacementLedger ledger = data.ledger(world.provider.getDimension(), save, save);
        if (ledger == null && !data.copiedAside) {
            data.copiedAside = true;
            data.copiedTo = copyAside(ledgerFile(world));
        }
        return ledger;
    }

    /** Why the world's ledger cannot be read, or null when it can. */
    @Nullable
    public static String unreadableReason(World world) {
        of(world);
        SaveLedger save = saveData(world);
        if (save.unreadable != null) {
            return save.unreadable;
        }
        return ledgerData(world).unreadableReason();
    }

    /**
     * Why a saved-data file cannot be read, or null when it can or does not exist. Minecraft keeps
     * an empty object for a file it could not read, so this tells that apart from an empty file.
     */
    @Nullable
    static String unreadableFile(File file) {
        if (!file.exists()) {
            return null;
        }
        try (InputStream in = new FileInputStream(file)) {
            CompressedStreamTools.readCompressed(in);
            return null;
        } catch (IOException | RuntimeException e) {
            return "cannot be read: " + e;
        }
    }

    private static LedgerData ledgerData(World world) {
        MapStorage storage = world.getPerWorldStorage();
        LedgerData data = (LedgerData) storage.getOrLoadData(LedgerData.class, LedgerData.NAME);
        if (data == null) {
            data = new LedgerData(LedgerData.NAME);
            storage.setData(LedgerData.NAME, data);
        }
        if (!data.fileChecked) {
            data.fileChecked = true;
            String reason = unreadableFile(ledgerFile(world));
            if (reason != null) {
                data.markUnreadable("the saved placement file " + reason);
            }
        }
        return data;
    }

    /** The dimension's ledger file: {@code data/structureabstractions_ledger.dat} in its own save folder. */
    private static File ledgerFile(World world) {
        return new File(new File(((WorldServer) world).getChunkSaveLocation(), "data"), LedgerData.NAME + ".dat");
    }

    /** The save-wide counts file, in the overworld's data folder. */
    private static File countsFile(World world) {
        return world.getSaveHandler().getMapFileFromName(SaveLedger.NAME);
    }

    /**
     * Keeps a copy of an unreadable saved-data file next to it, named {@code <file>.unreadable}
     * (with the time when that name holds other bytes), and says where; any content is copied
     * once, however often the server starts with it. The file itself is never written
     * while it cannot be read.
     */
    @Nullable
    static String copyAside(File file) {
        if (!file.exists()) {
            return null;
        }
        try {
            byte[] bytes = Files.readAllBytes(file.toPath());
            File[] kept = file.getParentFile().listFiles((dir, name) -> name.startsWith(file.getName() + ".unreadable"));
            if (kept != null) {
                Arrays.sort(kept);
                for (File earlier : kept) {
                    if (Arrays.equals(Files.readAllBytes(earlier.toPath()), bytes)) {
                        // The same bytes were kept at an earlier start.
                        return earlier.getName();
                    }
                }
            }
            File copy = new File(file.getParentFile(), file.getName() + ".unreadable");
            if (copy.exists()) {
                copy = new File(file.getParentFile(), file.getName() + ".unreadable-" + System.currentTimeMillis());
            }
            Files.copy(file.toPath(), copy.toPath());
            return copy.getName();
        } catch (IOException e) {
            return "not copied: " + e;
        }
    }

    private static SaveLedger saveData(World world) {
        MapStorage storage = world.getMapStorage();
        SaveLedger data = (SaveLedger) storage.getOrLoadData(SaveLedger.class, SaveLedger.NAME);
        if (data == null) {
            data = new SaveLedger(SaveLedger.NAME);
            storage.setData(SaveLedger.NAME, data);
        }
        if (!data.fileChecked) {
            // A counts file that cannot be read would hand out ids and counts from zero again, so
            // placement stays off in every dimension until it is fixed.
            data.fileChecked = true;
            File file = countsFile(world);
            String reason = unreadableFile(file);
            if (reason != null) {
                data.unreadable = "the save's placement counts file " + reason;
                String copy = copyAside(file);
                if (copy != null) {
                    data.unreadable += "; a copy is kept as " + copy;
                }
            }
        }
        return data;
    }
}
