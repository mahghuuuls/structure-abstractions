package com.mahghuuuls.structureabstractions.ledger;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import com.mahghuuuls.structureabstractions.api.StructureTypeSpec;
import com.mahghuuuls.structureabstractions.geometry.Box;
import com.mahghuuuls.structureabstractions.geometry.Rotation;
import com.mahghuuuls.structureabstractions.geometry.VolumeSet;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagIntArray;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.nbt.NBTTagString;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.common.util.Constants;

/**
 * The saved form of a dimension's placements. Owns the format and its version; nothing else
 * reads or writes these tags.
 */
final class LedgerCodec {

    /**
     * Format written by this version. A higher saved version is refused rather than misread.
     * Format 5 adds the clash monitor's record of a completed placement; format 4 adds the build progress, its fingerprint, the foundation boxes and the template
     * identity; format 3 adds the markers handed off;
     * format 2 adds the external decisions; format 1 has none of these.
     */
    static final int FORMAT = 5;

    private LedgerCodec() {
    }

    /** Thrown when saved data cannot be read safely. */
    static final class UnreadableLedgerException extends Exception {
        private static final long serialVersionUID = 1L;

        UnreadableLedgerException(String message) {
            super(message);
        }
    }

    static NBTTagCompound write(PlacementLedger ledger) {
        NBTTagCompound root = new NBTTagCompound();
        root.setInteger("format", FORMAT);
        NBTTagList list = new NBTTagList();
        for (Placement p : ledger.all()) {
            NBTTagCompound t = new NBTTagCompound();
            t.setLong("id", p.id());
            t.setString("type", p.structureType().toString());
            t.setString("template", p.template().toString());
            t.setInteger("dim", p.dimension());
            t.setIntArray("anchor", new int[] {p.anchorX(), p.anchorY(), p.anchorZ()});
            t.setInteger("rotation", p.libraryRotation().quarterTurns());
            t.setTag("structure", boxes(p.structureSpace().boxes()));
            t.setTag("terrain", boxes(p.terrainChangeSpace().boxes()));
            t.setTag("routes", boxes(p.accessRoutes()));
            t.setTag("support", boxes(p.accessSupport().boxes()));
            t.setInteger("clearance", p.spacing().clearance());
            if (p.spacing().group() != null) {
                t.setString("group", p.spacing().group());
            }
            NBTTagList shares = new NBTTagList();
            for (String g : p.spacing().sharesColumnsWith()) {
                shares.appendTag(new NBTTagString(g));
            }
            t.setTag("shares", shares);
            t.setBoolean("test", p.test());
            t.setString("state", p.state().name());
            NBTTagList markers = new NBTTagList();
            for (String m : p.markersHandedOff()) {
                markers.appendTag(new NBTTagString(m));
            }
            t.setTag("markers", markers);
            if (!p.progress().isEmpty()) {
                t.setString("progress", p.progress());
                t.setLong("fingerprint", p.fingerprint());
            }
            t.setTag("foundation", boxes(p.foundation().boxes()));
            t.setLong("templateIdentity", p.templateIdentity());
            if (p.clash() != null) {
                ClashRecord c = p.clash();
                NBTTagCompound clash = new NBTTagCompound();
                clash.setString("state", c.state().name());
                clash.setIntArray("columns", c.columns());
                clash.setIntArray("hashes", c.hashes());
                clash.setIntArray("excluded", c.excluded());
                clash.setInteger("total", c.totalColumns());
                clash.setInteger("changed", c.changedColumns());
                clash.setIntArray("first", new int[] {c.firstX(), c.firstZ()});
                t.setTag("clash", clash);
            }
            t.setString("reason", p.stateReason());
            list.appendTag(t);
        }
        root.setTag("placements", list);
        NBTTagList externals = new NBTTagList();
        for (ExternalRecord e : ledger.externals()) {
            NBTTagCompound t = new NBTTagCompound();
            t.setString("adapter", e.adapter());
            t.setString("key", e.key());
            t.setString("decision", e.decision().name());
            t.setTag("envelope", boxes(java.util.Collections.singletonList(e.envelope())));
            t.setTag("entrances", boxes(e.entrances()));
            externals.appendTag(t);
        }
        root.setTag("externals", externals);
        return root;
    }

    static void read(NBTTagCompound root, PlacementLedger into) throws UnreadableLedgerException {
        int format = root.hasKey("format") ? root.getInteger("format") : FORMAT;
        if (format > FORMAT) {
            throw new UnreadableLedgerException("saved format " + format + " is newer than this version reads (" + FORMAT + ")");
        }
        NBTTagList list = root.getTagList("placements", Constants.NBT.TAG_COMPOUND);
        java.util.Set<Long> seen = new java.util.HashSet<>();
        for (int i = 0; i < list.tagCount(); i++) {
            NBTTagCompound t = list.getCompoundTagAt(i);
            int[] anchor = t.getIntArray("anchor");
            if (anchor.length != 3 || !t.hasKey("id") || t.getString("type").isEmpty()) {
                throw new UnreadableLedgerException("placement entry " + i + " is incomplete");
            }
            if (!seen.add(t.getLong("id"))) {
                throw new UnreadableLedgerException("placement id " + t.getLong("id") + " appears twice");
            }
            if (t.getTagList("structure", Constants.NBT.TAG_INT_ARRAY).tagCount() == 0) {
                throw new UnreadableLedgerException("placement " + t.getLong("id") + " has no structure space");
            }
            PlacementState state;
            try {
                state = PlacementState.valueOf(t.getString("state"));
            } catch (IllegalArgumentException e) {
                throw new UnreadableLedgerException("placement " + t.getLong("id") + " has unknown state " + t.getString("state"));
            }
            Placement placement = new Placement(t.getLong("id"), new ResourceLocation(t.getString("type")),
                    new ResourceLocation(t.getString("template")), t.getInteger("dim"), anchor[0], anchor[1], anchor[2],
                    Rotation.byQuarterTurns(t.getInteger("rotation")), VolumeSet.of(readBoxes(t, "structure")),
                    VolumeSet.of(readBoxes(t, "terrain")), readBoxes(t, "routes"), VolumeSet.of(readBoxes(t, "support")),
                    spacing(t, t.getLong("id")), t.getBoolean("test"), state, t.getString("reason"));
            // Entries written before format 3 have no list: none of their markers was handed off.
            NBTTagList markers = t.getTagList("markers", Constants.NBT.TAG_STRING);
            for (int m = 0; m < markers.tagCount(); m++) {
                placement.markerHandedOff(markers.getStringTagAt(m));
            }
            // Entries written before format 4, or never stopped, have no progress.
            if (t.hasKey("progress")) {
                placement.setProgress(t.getString("progress"), t.getLong("fingerprint"));
            }
            placement.setBuildRecord(VolumeSet.of(readBoxes(t, "foundation")), t.getLong("templateIdentity"));
            // Entries written before format 5, or never watched, have no clash record.
            if (t.hasKey("clash", Constants.NBT.TAG_COMPOUND)) {
                placement.setClash(clash(t.getCompoundTag("clash"), t.getLong("id")));
            }
            into.restore(placement);
        }
        NBTTagList externals = root.getTagList("externals", Constants.NBT.TAG_COMPOUND);
        for (int i = 0; i < externals.tagCount(); i++) {
            NBTTagCompound t = externals.getCompoundTagAt(i);
            if (t.getString("adapter").isEmpty() || t.getString("key").isEmpty()) {
                throw new UnreadableLedgerException("external entry " + i + " is incomplete");
            }
            ExternalStructureGate.Decision decision;
            try {
                decision = ExternalStructureGate.Decision.valueOf(t.getString("decision"));
            } catch (IllegalArgumentException e) {
                throw new UnreadableLedgerException("external entry " + i + " has unknown decision " + t.getString("decision"));
            }
            List<Box> envelope = readBoxes(t, "envelope");
            if (envelope.size() != 1) {
                throw new UnreadableLedgerException("external entry " + i + " has no single envelope");
            }
            into.restoreExternal(new ExternalRecord(t.getString("adapter"), t.getString("key"), decision, envelope.get(0), readBoxes(t, "entrances")));
        }
    }

    /**
     * The placement's spacing rule. Entries written before spacing was saved have none: they get
     * the library's default clearance and no group, whatever their type declares now.
     */
    private static SpacingRule spacing(NBTTagCompound t, long id) throws UnreadableLedgerException {
        int clearance = t.hasKey("clearance") ? t.getInteger("clearance") : StructureTypeSpec.DEFAULT_SPACING;
        if (clearance < 0) {
            throw new UnreadableLedgerException("placement " + id + " has a negative clearance");
        }
        String group = t.hasKey("group") ? t.getString("group") : null;
        Set<String> shares = new LinkedHashSet<>();
        NBTTagList list = t.getTagList("shares", Constants.NBT.TAG_STRING);
        for (int i = 0; i < list.tagCount(); i++) {
            shares.add(list.getStringTagAt(i));
        }
        return SpacingRule.of(clearance, group, shares);
    }

    private static NBTTagList boxes(List<Box> boxes) {
        NBTTagList list = new NBTTagList();
        for (Box b : boxes) {
            list.appendTag(new NBTTagIntArray(new int[] {b.minX(), b.minY(), b.minZ(), b.maxX(), b.maxY(), b.maxZ()}));
        }
        return list;
    }

    private static List<Box> readBoxes(NBTTagCompound t, String key) throws UnreadableLedgerException {
        NBTTagList list = t.getTagList(key, Constants.NBT.TAG_INT_ARRAY);
        List<Box> result = new ArrayList<>();
        for (int i = 0; i < list.tagCount(); i++) {
            int[] v = list.getIntArrayAt(i);
            if (v.length != 6) {
                throw new UnreadableLedgerException("a box in " + key + " is malformed");
            }
            result.add(Box.between(v[0], v[1], v[2], v[3], v[4], v[5]));
        }
        return result;
    }

    private static ClashRecord clash(NBTTagCompound c, long id) throws UnreadableLedgerException {
        ClashRecord.State state;
        try {
            state = ClashRecord.State.valueOf(c.getString("state"));
        } catch (IllegalArgumentException e) {
            throw new UnreadableLedgerException("placement " + id + " has unknown clash state " + c.getString("state"));
        }
        int[] first = c.getIntArray("first");
        try {
            return new ClashRecord(state, c.getIntArray("columns"), c.getIntArray("hashes"), c.getIntArray("excluded"), c.getInteger("total"),
                    c.getInteger("changed"), first.length == 2 ? first[0] : 0, first.length == 2 ? first[1] : 0);
        } catch (IllegalArgumentException e) {
            throw new UnreadableLedgerException("placement " + id + " has an incomplete clash record: " + e.getMessage());
        }
    }
}
