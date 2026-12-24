package com.mahghuuuls.structureabstractions.ledger;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import com.mahghuuuls.structureabstractions.api.StructureTypeSpec;
import com.mahghuuuls.structureabstractions.definition.Assembly;
import com.mahghuuuls.structureabstractions.geometry.Box;
import com.mahghuuuls.structureabstractions.geometry.Rotation;
import com.mahghuuuls.structureabstractions.geometry.VolumeSet;

import net.minecraft.block.Block;
import net.minecraft.block.state.IBlockState;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagIntArray;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.nbt.NBTTagString;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.common.util.Constants;

/**
 * The saved form of a dimension's placements. Owns the format and its version; nothing else
 * reads or writes these tags. {@link RequestStore} saves each of its placements in the same form.
 */
final class LedgerCodec {

    /**
     * The newest format this version reads and writes. A higher saved version is refused rather than
     * misread. A file is written in the lowest format that has room for its placements
     * ({@link #formatFor}), and the entry of a placement is the same in each of them, so an older
     * release can read every file without anything it does not know.
     * Format 8 adds placements in a dimension without sky light, on a cave floor, under a ceiling, of a ship, on a coast and in a mountain side, and
     * what a build adds beside its template; format 7 adds sky and island
     * placements with their settings.
     * Format 6 adds each placement's mode, its parts and its queued marker handoffs, and the
     * decided candidates; format 5 adds the clash monitor's record of a completed placement;
     * format 4 adds the build progress, its fingerprint, the foundation boxes and the template
     * identity; format 3 adds the markers handed off; format 2 adds the external decisions;
     * format 1 has none of these. Release 1.0.0 writes format 5, releases 1.1.0 and 1.2.0 format 6, release 1.3.0 formats 6 and 7.
     */
    static final int FORMAT = 8;

    /** The first format with sky and island placements. */
    static final int FORMAT_SKY_AND_ISLAND = 7;

    /** The format of a file whose placements are all underground or on the ground, with sky light. */
    static final int FORMAT_GROUND_ONLY = 6;

    /** The first format with parts, modes, queued handoffs and decided candidates. */
    static final int FIRST_WITH_PARTS = 6;

    private LedgerCodec() {
    }

    /** Thrown when saved data cannot be read safely. */
    static final class UnreadableLedgerException extends Exception {
        private static final long serialVersionUID = 1L;

        UnreadableLedgerException(String message) {
            super(message);
        }
    }

    /** No slope is as wide as this in any version that writes this format; a wider one is a broken record. */
    private static final int MOST_SLOPE = 32;

    /** The format of a file that holds these placements, whatever their states: the lowest that has room for all of them. */
    static int formatFor(Iterable<Placement> placements) {
        int format = FORMAT_GROUND_ONLY;
        for (Placement p : placements) {
            format = Math.max(format, p.work().isEmpty() && p.slope() == 0 && p.assembly().isPlain() ? formatFor(p.mode(), p.noSkyLight()) : FORMAT);
        }
        return format;
    }

    /** The first format that has room for a placement of the mode in such a dimension. */
    private static int formatFor(StructureTypeSpec.PlacementMode mode, boolean noSkyLight) {
        if (noSkyLight || mode == StructureTypeSpec.PlacementMode.CAVE_FLOOR || mode == StructureTypeSpec.PlacementMode.CEILING
                || mode == StructureTypeSpec.PlacementMode.SHIP || mode == StructureTypeSpec.PlacementMode.COAST
                || mode == StructureTypeSpec.PlacementMode.MOUNTAIN_SIDE || mode == StructureTypeSpec.PlacementMode.BRIDGE) {
            return FORMAT;
        }
        return mode == StructureTypeSpec.PlacementMode.SKY || mode == StructureTypeSpec.PlacementMode.ISLAND ? FORMAT_SKY_AND_ISLAND : FORMAT_GROUND_ONLY;
    }

    static NBTTagCompound write(PlacementLedger ledger) {
        NBTTagCompound root = new NBTTagCompound();
        NBTTagList list = new NBTTagList();
        List<Placement> here = new ArrayList<>();
        for (Placement p : ledger.all()) {
            // Requested placements are saved in the request file only.
            if (p.request() == null) {
                here.add(p);
                list.appendTag(writePlacement(p));
            }
        }
        root.setInteger("format", formatFor(here));
        root.setTag("placements", list);
        NBTTagList decided = new NBTTagList();
        for (java.util.Map.Entry<DecidedAnchors.Key, int[]> e : ledger.decided().regions().entrySet()) {
            NBTTagCompound t = new NBTTagCompound();
            t.setString("type", e.getKey().type.toString());
            t.setIntArray("region", new int[] {e.getKey().regionX, e.getKey().regionZ});
            t.setIntArray("bits", e.getValue().clone());
            decided.appendTag(t);
        }
        root.setTag("decided", decided);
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

    /** The saved form of one placement: the same in every format of {@link #formatFor} that has room for it. */
    static NBTTagCompound writePlacement(Placement p) {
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
        t.setString("mode", p.mode().name());
        t.setBoolean("inParts", p.builtInParts());
        if (p.builtInParts()) {
            t.setIntArray("plan", p.plan());
        }
        if (p.noSkyLight()) {
            t.setBoolean("noSkyLight", true);
        }
        if (p.slope() > 0) {
            t.setInteger("slope", p.slope());
        }
        if (p.air() != null) {
            t.setIntArray("sky", new int[] {p.air().minY(), p.air().maxY(), p.air().freeDistance()});
        }
        if (p.island() != null) {
            IslandRecord i = p.island();
            Box c = i.columns();
            NBTTagCompound island = new NBTTagCompound();
            island.setIntArray("depth", new int[] {i.minDepth(), i.maxDepth()});
            island.setString("block", i.block().toString());
            island.setInteger("metadata", i.metadata());
            island.setIntArray("columns", new int[] {c.minX(), c.minZ(), c.sizeX(), c.sizeZ()});
            island.setByteArray("lowest", i.packed());
            t.setTag("island", island);
        }
        if (!p.work().isEmpty()) {
            NBTTagCompound work = new NBTTagCompound();
            NBTTagList blocks = new NBTTagList();
            for (String name : p.work().blockNames()) {
                blocks.appendTag(new NBTTagString(name));
            }
            work.setTag("blocks", blocks);
            work.setIntArray("metadata", p.work().blockMetadata());
            work.setIntArray("added", p.work().packed());
            if (!p.work().dug().isEmpty()) {
                work.setIntArray("dug", p.work().packedDug());
            }
            t.setTag("work", work);
        }
        if (p.way() != null) {
            NBTTagCompound way = new NBTTagCompound();
            way.setString("kind", p.way().kind().name());
            way.setString("door", p.way().door());
            way.setInteger("direction", p.way().direction().getHorizontalIndex());
            IBlockState lining = p.way().lining();
            if (lining != null) {
                way.setString("lining", lining.getBlock().getRegistryName().toString());
                way.setInteger("metadata", lining.getBlock().getMetaFromState(lining));
            }
            t.setTag("way", way);
        }
        if (!p.assembly().isPlain()) {
            NBTTagList pieces = new NBTTagList();
            for (Assembly.Piece piece : p.assembly().pieces()) {
                NBTTagCompound one = new NBTTagCompound();
                one.setString("template", piece.template().toString());
                one.setString("source", piece.source().name());
                one.setLong("identity", piece.identity());
                NBTTagList open = new NBTTagList();
                for (String door : piece.openDoors()) {
                    open.appendTag(new NBTTagString(door));
                }
                one.setTag("open", open);
                if (p.assembly().pieces().size() > 1) {
                    one.setIntArray("at", new int[] {piece.x(), piece.y(), piece.z()});
                    one.setInteger("turn", piece.turn().quarterTurns());
                    one.setBoolean("stands", piece.stands());
                }
                pieces.appendTag(one);
            }
            t.setTag("pieces", pieces);
        }
        NBTTagList parts = new NBTTagList();
        for (Part part : p.parts()) {
            NBTTagCompound pt = new NBTTagCompound();
            pt.setIntArray("chunk", new int[] {part.chunkX(), part.chunkZ()});
            pt.setString("state", part.state().name());
            if (!part.change().isEmpty()) {
                pt.setString("change", part.change());
            }
            parts.appendTag(pt);
        }
        t.setTag("parts", parts);
        NBTTagList handoffs = new NBTTagList();
        for (PendingHandoff h : p.pendingHandoffs()) {
            NBTTagCompound ht = new NBTTagCompound();
            ht.setString("marker", h.marker());
            ht.setIntArray("chunk", new int[] {h.chunkX(), h.chunkZ()});
            if (h.at() != null) {
                ht.setIntArray("at", h.at());
            }
            handoffs.appendTag(ht);
        }
        t.setTag("handoffs", handoffs);
        return t;
    }

    static void read(NBTTagCompound root, PlacementLedger into) throws UnreadableLedgerException {
        int format = root.hasKey("format") ? root.getInteger("format") : FORMAT_GROUND_ONLY;
        if (format > FORMAT) {
            throw new UnreadableLedgerException("saved format " + format + " is newer than this version reads (" + FORMAT + ")");
        }
        NBTTagList list = root.getTagList("placements", Constants.NBT.TAG_COMPOUND);
        java.util.Set<Long> seen = new java.util.HashSet<>();
        for (int i = 0; i < list.tagCount(); i++) {
            NBTTagCompound t = list.getCompoundTagAt(i);
            Placement placement = readPlacement(t, i, format);
            if (!seen.add(placement.id())) {
                throw new UnreadableLedgerException("placement id " + placement.id() + " appears twice");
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
        // Files written before format 6 have no list: no candidate was decided in advance then.
        NBTTagList decided = root.getTagList("decided", Constants.NBT.TAG_COMPOUND);
        for (int i = 0; i < decided.tagCount(); i++) {
            NBTTagCompound t = decided.getCompoundTagAt(i);
            int[] region = t.getIntArray("region");
            int[] bits = t.getIntArray("bits");
            if (t.getString("type").isEmpty() || region.length != 2 || bits.length != DecidedAnchors.REGION_INTS) {
                throw new UnreadableLedgerException("decided entry " + i + " is incomplete");
            }
            DecidedAnchors.Key key = new DecidedAnchors.Key(new ResourceLocation(t.getString("type")), region[0], region[1]);
            if (into.decided().regions().containsKey(key)) {
                throw new UnreadableLedgerException("decided entry " + i + " repeats a region");
            }
            into.decided().restore(key, bits);
        }
    }

    /** One saved placement, written in the given format; {@code i} is its place in its list, for messages. */
    static Placement readPlacement(NBTTagCompound t, int i, int format) throws UnreadableLedgerException {
        int[] anchor = t.getIntArray("anchor");
        if (anchor.length != 3 || !t.hasKey("id") || t.getString("type").isEmpty()) {
            throw new UnreadableLedgerException("placement entry " + i + " is incomplete");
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
        VolumeSet structure = VolumeSet.of(readBoxes(t, "structure"));
        VolumeSet terrain = VolumeSet.of(readBoxes(t, "terrain"));
        StructureTypeSpec.PlacementMode mode;
        boolean inParts;
        List<Part> parts;
        if (format >= FIRST_WITH_PARTS) {
            mode = mode(t, t.getLong("id"), format);
            if (!t.hasKey("inParts")) {
                throw new UnreadableLedgerException("placement " + t.getLong("id") + " does not say whether it is built in parts");
            }
            inParts = t.getBoolean("inParts");
            parts = parts(t, t.getLong("id"));
            if (mode != StructureTypeSpec.PlacementMode.SURFACE && !inParts) {
                throw new UnreadableLedgerException("placement " + t.getLong("id") + " has mode " + mode + " but is built in one step");
            }
            if (!inParts && parts.size() != 1) {
                throw new UnreadableLedgerException("placement " + t.getLong("id") + " is built in one step but has " + parts.size() + " parts");
            }
            if (!inParts) {
                // The part of a placement built in one step follows its state; it is set from
                // the state, not trusted as saved.
                parts.get(0).setState(Placement.partStateOf(state));
            }
        } else {
            // Saved before parts existed: every such placement was built in one step on the
            // ground surface, so it is one part in the state the placement was recorded in.
            mode = StructureTypeSpec.PlacementMode.SURFACE;
            inParts = false;
            parts = java.util.Collections.singletonList(Part.whole(structure.union(terrain), Placement.partStateOf(state)));
        }
        Placement placement = new Placement(t.getLong("id"), new ResourceLocation(t.getString("type")),
                new ResourceLocation(t.getString("template")), t.getInteger("dim"), anchor[0], anchor[1], anchor[2],
                Rotation.byQuarterTurns(t.getInteger("rotation")), structure, terrain, readBoxes(t, "routes"),
                VolumeSet.of(readBoxes(t, "support")), spacing(t, t.getLong("id")), t.getBoolean("test"), mode, inParts, parts, state,
                t.getString("reason"));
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
        // Entries written before format 6 have no queue: nothing waited for its chunk then.
        NBTTagList handoffs = t.getTagList("handoffs", Constants.NBT.TAG_COMPOUND);
        for (int h = 0; h < handoffs.tagCount(); h++) {
            NBTTagCompound ht = handoffs.getCompoundTagAt(h);
            int[] chunk = ht.getIntArray("chunk");
            int[] at = ht.hasKey("at") ? ht.getIntArray("at") : null;
            if (ht.getString("marker").isEmpty() || chunk.length != 2 || (at != null && (at.length != 4 || at[3] < 0 || at[3] > 3))) {
                throw new UnreadableLedgerException("placement " + t.getLong("id") + " has an incomplete queued handoff");
            }
            placement.queueHandoff(new PendingHandoff(ht.getString("marker"), chunk[0], chunk[1], at));
        }
        if (inParts) {
            int[] plan = t.getIntArray("plan");
            if (plan.length != Placement.PLAN_SIZE) {
                throw new UnreadableLedgerException("placement " + t.getLong("id") + " is built in parts but "
                        + (plan.length == 0 ? "has no plan settings" : "its plan settings have " + plan.length + " values, not " + Placement.PLAN_SIZE));
            }
            placement.setPlan(plan);
        }
        placement.setNoSkyLight(t.getBoolean("noSkyLight"));
        if (placement.noSkyLight() && format < FORMAT) {
            throw new UnreadableLedgerException("placement " + t.getLong("id") + " is in a dimension without sky light, which format " + format
                    + " does not have");
        }
        placement.setSlope(t.getInteger("slope"));
        if (placement.slope() != 0 && (format < FORMAT || !inParts || placement.slope() < 0 || placement.slope() > MOST_SLOPE)) {
            throw new UnreadableLedgerException("placement " + t.getLong("id") + " has a slope " + placement.slope() + " wide, which it cannot have in format " + format);
        }
        if (mode == StructureTypeSpec.PlacementMode.SKY || mode == StructureTypeSpec.PlacementMode.CEILING) {
            // The name is that of format 7, which has no ceilings.
            int[] air = t.getIntArray("sky");
            if (air.length != 3) {
                throw new UnreadableLedgerException("placement " + t.getLong("id") + " has mode " + mode + " but its range and free distance are missing");
            }
            placement.setAir(new AirSettings(air[0], air[1], air[2]));
        }
        if (mode == StructureTypeSpec.PlacementMode.ISLAND) {
            placement.setIsland(island(t.getCompoundTag("island"), t.getLong("id")));
        }
        if (t.hasKey("work")) {
            if (format < FORMAT) {
                throw new UnreadableLedgerException("placement " + t.getLong("id") + " has blocks added beside its template, which format " + format + " does not know");
            }
            placement.setWork(work(t.getCompoundTag("work"), t.getLong("id")));
            if (t.hasKey("way")) {
                placement.setWay(way(t.getCompoundTag("way"), t.getLong("id")));
            }
        }
        if (t.hasKey("pieces")) {
            placement.setAssembly(assembly(t.getTagList("pieces", Constants.NBT.TAG_COMPOUND), t.getLong("id")));
        }
        return placement;
    }

    private static Assembly assembly(NBTTagList list, long id) throws UnreadableLedgerException {
        if (list.tagCount() == 0) {
            throw new UnreadableLedgerException("placement " + id + " has an empty list of pieces");
        }
        List<Assembly.Piece> pieces = new ArrayList<>();
        for (int i = 0; i < list.tagCount(); i++) {
            pieces.add(piece(list.getCompoundTagAt(i), list.tagCount() == 1, id));
        }
        return Assembly.of(pieces);
    }

    private static Assembly.Piece piece(NBTTagCompound t, boolean only, long id) throws UnreadableLedgerException {
        Assembly.Source source;
        try {
            source = Assembly.Source.valueOf(t.getString("source"));
        } catch (IllegalArgumentException e) {
            throw new UnreadableLedgerException("placement " + id + " has a piece from unknown source " + t.getString("source"));
        }
        if (t.getString("template").isEmpty()) {
            throw new UnreadableLedgerException("placement " + id + " has a piece without its template");
        }
        List<String> open = new ArrayList<>();
        NBTTagList doors = t.getTagList("open", Constants.NBT.TAG_STRING);
        for (int i = 0; i < doors.tagCount(); i++) {
            open.add(doors.getStringTagAt(i));
        }
        ResourceLocation template = new ResourceLocation(t.getString("template"));
        if (only) {
            return new Assembly.Piece(template, source, t.getLong("identity"), open);
        }
        int[] at = t.getIntArray("at");
        if (at.length != 3) {
            throw new UnreadableLedgerException("placement " + id + " has a piece " + template + " without its place");
        }
        return new Assembly.Piece(template, source, t.getLong("identity"), open, at[0], at[1], at[2], Rotation.byQuarterTurns(t.getInteger("turn")), t.getBoolean("stands"));
    }

    /** A lining whose block is not registered now is left out: the rest of the way is built without it. */
    @SuppressWarnings("deprecation")
    private static WayIn way(NBTTagCompound t, long id) throws UnreadableLedgerException {
        WayIn.Kind kind;
        try {
            kind = WayIn.Kind.valueOf(t.getString("kind"));
        } catch (IllegalArgumentException e) {
            throw new UnreadableLedgerException("placement " + id + " has a way in of unknown kind " + t.getString("kind"));
        }
        ResourceLocation lining = t.hasKey("lining") ? new ResourceLocation(t.getString("lining")) : null;
        return new WayIn(kind, t.getString("door"), EnumFacing.byHorizontalIndex(t.getInteger("direction")),
                lining == null || !Block.REGISTRY.containsKey(lining) ? null : Block.REGISTRY.getObject(lining).getStateFromMeta(t.getInteger("metadata")));
    }

    private static SiteWork work(NBTTagCompound t, long id) throws UnreadableLedgerException {
        NBTTagList blocks = t.getTagList("blocks", Constants.NBT.TAG_STRING);
        List<String> names = new ArrayList<>();
        for (int i = 0; i < blocks.tagCount(); i++) {
            names.add(blocks.getStringTagAt(i));
        }
        SiteWork work = SiteWork.unpack(names, t.getIntArray("metadata"), t.getIntArray("added"), t.getIntArray("dug"));
        if (work == null) {
            throw new UnreadableLedgerException("placement " + id + " has a broken record of the blocks added beside its template");
        }
        return work;
    }

    private static IslandRecord island(NBTTagCompound t, long id) throws UnreadableLedgerException {
        int[] depth = t.getIntArray("depth");
        int[] c = t.getIntArray("columns");
        boolean complete = depth.length == 2 && !t.getString("block").isEmpty() && c.length == 4 && c[2] > 0 && c[3] > 0
                && (long) c[2] * c[3] <= IslandRecord.MOST_COLUMNS;
        IslandRecord record = !complete ? null : IslandRecord.unpack(depth[0], depth[1], new ResourceLocation(t.getString("block")),
                t.getInteger("metadata"), Box.ofSize(c[0], 0, c[1], c[2], 1, c[3]), t.getByteArray("lowest"));
        if (record == null) {
            throw new UnreadableLedgerException("placement " + id + " is an island but its water depth, its fill or its sea floor is missing");
        }
        return record;
    }

    private static StructureTypeSpec.PlacementMode mode(NBTTagCompound t, long id, int format) throws UnreadableLedgerException {
        StructureTypeSpec.PlacementMode mode;
        try {
            mode = StructureTypeSpec.PlacementMode.valueOf(t.getString("mode"));
        } catch (IllegalArgumentException e) {
            throw new UnreadableLedgerException("placement " + id + " has unknown mode " + t.getString("mode"));
        }
        if (format < formatFor(mode, false)) {
            throw new UnreadableLedgerException("placement " + id + " has mode " + mode + ", which format " + format + " does not have");
        }
        return mode;
    }

    private static List<Part> parts(NBTTagCompound t, long id) throws UnreadableLedgerException {
        NBTTagList list = t.getTagList("parts", Constants.NBT.TAG_COMPOUND);
        if (list.tagCount() == 0) {
            throw new UnreadableLedgerException("placement " + id + " has no part");
        }
        List<Part> parts = new ArrayList<>();
        Set<Long> seen = new java.util.HashSet<>();
        for (int i = 0; i < list.tagCount(); i++) {
            NBTTagCompound pt = list.getCompoundTagAt(i);
            int[] chunk = pt.getIntArray("chunk");
            if (chunk.length != 2) {
                throw new UnreadableLedgerException("placement " + id + " has a part without its chunk");
            }
            if (!seen.add(((long) chunk[0] << 32) ^ (chunk[1] & 0xFFFFFFFFL))) {
                throw new UnreadableLedgerException("placement " + id + " has part " + chunk[0] + " " + chunk[1] + " twice");
            }
            PartState state;
            try {
                state = PartState.valueOf(pt.getString("state"));
            } catch (IllegalArgumentException e) {
                throw new UnreadableLedgerException("placement " + id + " has a part with unknown state " + pt.getString("state"));
            }
            Part part = new Part(chunk[0], chunk[1], state);
            part.setChange(pt.getString("change"));
            parts.add(part);
        }
        return parts;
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
