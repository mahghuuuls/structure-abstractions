package com.mahghuuuls.structureabstractions.ledger;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

import javax.annotation.Nullable;

import com.mahghuuuls.structureabstractions.definition.Marker;

import net.minecraft.nbt.CompressedStreamTools;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.MinecraftException;
import net.minecraftforge.common.util.Constants;

/**
 * Every placement of the save that a mod requested, by dimension and key, and the only file they
 * are saved in. A requested placement is in the file before its first block is written, so a
 * server that is killed never forgets that a build started; that is why these placements are not
 * in the dimension's ledger file, which the game saves later. The occurrence slots they take are
 * counted from here and saved nowhere else.
 * <p>
 * The file is always replaced as a whole: the new content goes to a second file that then takes
 * its place, so a server killed while writing leaves the old or the new content, never a part.
 * <p>
 * One store lives as long as one server run. Its methods are locked, because a dedicated server
 * stopped with Ctrl+C saves its worlds on another thread while the server thread may still run;
 * a record is turned into its saved form on the thread that changed it.
 */
public final class RequestStore implements PlacementLedger.RequestRecords {

    static final String NAME = "structureabstractions_requests";

    /** Format written by this version. A higher saved version is refused rather than misread. */
    static final int FORMAT = 1;

    /** The reason of a placement suspended because nothing shows that its build finished. */
    static final String UNRESOLVED = "unresolved after a stop";

    /** Fails when another game has taken over the save folder. */
    interface SessionCheck {
        void check() throws MinecraftException;
    }

    private final File file;
    private final SessionCheck session;
    private final Map<Integer, Map<String, Placement>> byDimension = new LinkedHashMap<>();
    /** Each placement's saved form, by id. */
    private final Map<Long, NBTTagCompound> saved = new LinkedHashMap<>();
    private boolean unsaved;
    @Nullable
    private final String unreadable;

    /** Reads the file when there is one. */
    RequestStore(File file, SessionCheck session) {
        this.file = file;
        this.session = session;
        String problem = null;
        if (file.exists()) {
            try (InputStream in = new FileInputStream(file)) {
                read(CompressedStreamTools.readCompressed(in));
            } catch (LedgerCodec.UnreadableLedgerException e) {
                problem = e.getMessage();
            } catch (IOException | RuntimeException e) {
                problem = "cannot be read: " + e;
            }
        }
        if (problem != null) {
            byDimension.clear();
            saved.clear();
            String copy = Ledgers.copyAside(file);
            problem = "the save's placement request file " + problem + (copy == null ? "" : "; a copy is kept as " + copy);
        }
        unreadable = problem;
    }

    /** Why the file cannot be read, or null when it can; while it cannot, no key is known and nothing is written. */
    @Nullable
    public String unreadableReason() {
        return unreadable;
    }

    /** The placement requested under the key in the dimension, whatever became of it, or null when no build ever started under it. */
    @Nullable
    public synchronized Placement get(int dimension, String key) {
        return keysOf(dimension).get(key);
    }

    /** The placements requested in the dimension, in the order their builds started. */
    public synchronized List<Placement> in(int dimension) {
        return new ArrayList<>(keysOf(dimension).values());
    }

    private Map<String, Placement> keysOf(int dimension) {
        return byDimension.getOrDefault(dimension, Collections.<String, Placement>emptyMap());
    }

    /**
     * Saves a placement whose build is about to start, and waits until the disk has it. When this
     * fails the key is as free as before.
     */
    @Override
    public synchronized void begin(Placement placement) throws IOException {
        if (unreadable != null) {
            throw new IOException(unreadable);
        }
        Map<String, Placement> keys = byDimension.computeIfAbsent(placement.dimension(), d -> new LinkedHashMap<>());
        String key = placement.request().key();
        if (keys.containsKey(key)) {
            throw new IllegalStateException("key " + key + " was already used in dimension " + placement.dimension());
        }
        try {
            keys.put(key, placement);
            saved.put(placement.id(), write(placement));
            writeFile(true);
            unsaved = false;
        } catch (IOException | RuntimeException e) {
            keys.remove(key);
            saved.remove(placement.id());
            throw e instanceof IOException ? (IOException) e : new IOException(e);
        }
    }

    /** A requested placement changed; the file gets it at the next save of a world. */
    @Override
    public synchronized void changed(Placement placement) {
        if (unreadable != null) {
            return;
        }
        saved.put(placement.id(), write(placement));
        unsaved = true;
    }

    /** Writes the file when a placement changed since it was last written. When this fails it is tried again at the next save. */
    synchronized void saveIfChanged() throws IOException {
        if (unsaved) {
            writeFile(false);
            unsaved = false;
        }
    }

    /**
     * Looks at a dimension's placements as its records are opened, before anything uses them. One
     * that is not known to be complete is completed when the saved world holds its finished build,
     * also when its record says something else: the chunks can be saved later than the record, as
     * when an operator's retry in the same run finished a build that had stopped.
     * Otherwise one whose build was cut off, or that was completed in an earlier run, is suspended
     * as unresolved. It keeps its space and its slot, and nothing goes on building it. It is
     * looked at again each time, as the game does not tell a missing chunk from one it could not
     * read.
     *
     * @param buildSaved whether the saved world holds the placement's finished build
     */
    synchronized void opened(int dimension, Predicate<Placement> buildSaved) {
        for (Placement p : in(dimension)) {
            if (checkOpened(p, buildSaved)) {
                changed(p);
            }
        }
    }

    /** The check of {@link #opened} for one placement; true when it changed. */
    static boolean checkOpened(Placement p, Predicate<Placement> buildSaved) {
        if (p.state() == PlacementState.RELEASED || p.completed() && p.request().sure()) {
            return false;
        }
        if (buildSaved.test(p)) {
            p.foundFinished();
            return true;
        }
        if (p.state() == PlacementState.SUSPENDED) {
            return false;
        }
        p.request().notProven();
        p.setState(PlacementState.SUSPENDED, UNRESOLVED);
        return true;
    }

    /** Requested placements of the type that take an occurrence slot, across the save. */
    synchronized int slotsTaken(ResourceLocation type) {
        int n = 0;
        for (Map<String, Placement> keys : byDimension.values()) {
            n += slots(keys.values(), type);
        }
        return n;
    }

    /** Requested placements of the type that take an occurrence slot, in one dimension. */
    synchronized int slotsTaken(int dimension, ResourceLocation type) {
        return slots(keysOf(dimension).values(), type);
    }

    private static int slots(Collection<Placement> placements, ResourceLocation type) {
        int n = 0;
        for (Placement p : placements) {
            if (p.structureType().equals(type) && PlacementLedger.takesSlot(p)) {
                n++;
            }
        }
        return n;
    }

    /** The highest placement id in use here, or 0. */
    synchronized long highestId() {
        long highest = 0;
        for (long id : saved.keySet()) {
            highest = Math.max(highest, id);
        }
        return highest;
    }

    private static NBTTagCompound write(Placement p) {
        NBTTagCompound t = LedgerCodec.writePlacement(p);
        RequestRecord r = p.request();
        NBTTagCompound request = new NBTTagCompound();
        request.setString("key", r.key());
        request.setLong("token", r.token());
        request.setBoolean("proven", r.proven());
        request.setBoolean("unresolved", r.unresolved());
        request.setString("reasonBeforeRelease", r.reasonBeforeRelease());
        NBTTagList markers = new NBTTagList();
        for (Marker m : r.markers()) {
            NBTTagCompound mt = new NBTTagCompound();
            mt.setString("name", m.name());
            mt.setIntArray("at", new int[] {m.x(), m.y(), m.z()});
            mt.setInteger("facing", m.facingIndex());
            markers.appendTag(mt);
        }
        request.setTag("markers", markers);
        BlockPos highest = r.highestCorner();
        request.setIntArray("highestCorner", new int[] {highest.getX(), highest.getY(), highest.getZ()});
        t.setTag("request", request);
        return t;
    }

    private void writeFile(boolean waitForDisk) throws IOException {
        try {
            session.check();
        } catch (MinecraftException e) {
            throw new IOException("the save is in use by another game", e);
        }
        NBTTagCompound root = new NBTTagCompound();
        root.setInteger("format", FORMAT);
        List<Placement> all = new ArrayList<>();
        for (Map<String, Placement> keys : byDimension.values()) {
            all.addAll(keys.values());
        }
        root.setInteger("placementFormat", LedgerCodec.formatFor(all));
        NBTTagList list = new NBTTagList();
        for (NBTTagCompound t : saved.values()) {
            list.appendTag(t);
        }
        root.setTag("placements", list);
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        CompressedStreamTools.writeCompressed(root, bytes);
        Files.createDirectories(file.getParentFile().toPath());
        File next = new File(file.getParentFile(), file.getName() + ".new");
        try (FileOutputStream out = new FileOutputStream(next)) {
            out.write(bytes.toByteArray());
            if (waitForDisk) {
                out.getFD().sync();
            }
        }
        Files.move(next.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
    }

    private void read(NBTTagCompound root) throws LedgerCodec.UnreadableLedgerException {
        if (!root.hasKey("format") || !root.hasKey("placementFormat")) {
            throw new LedgerCodec.UnreadableLedgerException("has no format number");
        }
        int placementFormat = root.getInteger("placementFormat");
        if (root.getInteger("format") > FORMAT || placementFormat > LedgerCodec.FORMAT) {
            throw new LedgerCodec.UnreadableLedgerException("was written by a newer version of the library");
        }
        NBTTagList list = root.getTagList("placements", Constants.NBT.TAG_COMPOUND);
        Set<Long> ids = new HashSet<>();
        for (int i = 0; i < list.tagCount(); i++) {
            NBTTagCompound t = list.getCompoundTagAt(i);
            Placement p = LedgerCodec.readPlacement(t, i, placementFormat);
            if (!ids.add(p.id())) {
                throw new LedgerCodec.UnreadableLedgerException("has placement id " + p.id() + " twice");
            }
            NBTTagCompound request = t.getCompoundTag("request");
            String key = request.getString("key");
            if (key.isEmpty()) {
                throw new LedgerCodec.UnreadableLedgerException("has placement " + p.id() + " without its key");
            }
            List<Marker> markers = new ArrayList<>();
            NBTTagList mts = request.getTagList("markers", Constants.NBT.TAG_COMPOUND);
            for (int m = 0; m < mts.tagCount(); m++) {
                NBTTagCompound mt = mts.getCompoundTagAt(m);
                int[] at = mt.getIntArray("at");
                int facing = mt.getInteger("facing");
                if (at.length != 3 || facing < 0 || facing >= Marker.FACING_NAMES.size()) {
                    throw new LedgerCodec.UnreadableLedgerException("has placement " + p.id() + " with an incomplete marker");
                }
                markers.add(new Marker(mt.getString("name"), at[0], at[1], at[2], facing));
            }
            int[] highest = request.getIntArray("highestCorner");
            if (highest.length != 3) {
                throw new LedgerCodec.UnreadableLedgerException("has placement " + p.id() + " without its highest corner");
            }
            RequestRecord record = new RequestRecord(key, markers, new BlockPos(highest[0], highest[1], highest[2]));
            record.restore(request.getLong("token"), request.getBoolean("proven"), request.getBoolean("unresolved"),
                    request.getString("reasonBeforeRelease"));
            p.setRequest(record);
            if (byDimension.computeIfAbsent(p.dimension(), d -> new LinkedHashMap<>()).putIfAbsent(key, p) != null) {
                throw new LedgerCodec.UnreadableLedgerException("has key " + key + " twice in dimension " + p.dimension());
            }
            saved.put(p.id(), t.copy());
        }
    }
}
