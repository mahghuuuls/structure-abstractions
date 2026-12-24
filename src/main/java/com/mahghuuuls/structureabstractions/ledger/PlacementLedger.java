package com.mahghuuuls.structureabstractions.ledger;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

import javax.annotation.Nullable;

import com.mahghuuuls.structureabstractions.api.RejectionReason;
import com.mahghuuuls.structureabstractions.api.StructureTypeSpec;
import com.mahghuuuls.structureabstractions.definition.Marker;
import com.mahghuuuls.structureabstractions.geometry.Box;
import com.mahghuuuls.structureabstractions.geometry.VolumeSet;

import net.minecraft.util.ResourceLocation;

/**
 * The placements of one dimension and the only owner of their reserved space. {@link #reserve}
 * checks a candidate against every recorded placement and records it in the same step, so no
 * caller can check and then forget to record. All calls run on the server thread.
 */
public final class PlacementLedger {

    /** Hands out placement ids, unique within the save. */
    public interface IdSource {
        long next();

        /** Makes sure later ids are higher than an id already in use. */
        void keepAbove(long usedId);
    }

    /**
     * The occurrence counts of the save, per type and dimension, for both limit scopes; each
     * dimension's count is raised to what its own records show when it loads.
     */
    public interface SaveSlots {
        /** Placements of the type across the whole save. */
        int taken(ResourceLocation type);

        /** Placements of the type in one dimension. */
        int taken(int dimension, ResourceLocation type);

        /** One more placement of the type in the dimension. */
        void take(int dimension, ResourceLocation type);

        /** Raises the dimension's count for the type to at least the given number. */
        void atLeast(int dimension, ResourceLocation type, int count);

        /** One placement of the type in the dimension released by an operator: its slot is free again. */
        void release(int dimension, ResourceLocation type);
    }

    /** Where requested placements are saved, apart from this ledger's own saved data. */
    public interface RequestRecords {
        /** Saves a placement whose build is about to start; only when this returns may it be reserved. */
        void begin(Placement placement) throws IOException;

        /** A requested placement changed. */
        void changed(Placement placement);
    }

    /** For a ledger that is never asked for a requested placement. */
    private static final RequestRecords NO_REQUESTS = new RequestRecords() {
        @Override
        public void begin(Placement placement) throws IOException {
            throw new IOException("this ledger saves no requested placement");
        }

        @Override
        public void changed(Placement placement) {
            throw new IllegalStateException("this ledger holds no requested placement");
        }
    };

    /** Empty columns kept between library placements and external envelopes (REQ-026). */
    static final int EXTERNAL_MARGIN = 4;

    private final int dimension;
    private final IdSource ids;
    private final SaveSlots slots;
    private final RequestRecords requests;
    private final Runnable changed;
    /** This dimension's records, requested ones apart, counted per type as occurrence slots; only the source for {@link #syncSlots}. */
    private final Map<ResourceLocation, Integer> recordedSlots = new HashMap<>();
    private final Map<Long, Placement> placements = new LinkedHashMap<>();
    private final RegionIndex<Placement> placementIndex = new RegionIndex<>();
    /** External decisions by adapter and key, in the order they were made. */
    private final Map<String, ExternalRecord> externals = new LinkedHashMap<>();
    private final RegionIndex<ExternalRecord> externalIndex = new RegionIndex<>();
    /** The largest clearance any recorded placement asks for, so a search reaches every placement that could object. */
    private int largestClearance;
    /** The widest shell of the underground placements held, so a query for what they guard is made wide enough. */
    private int widestShell;
    /** The candidates of this dimension already decided, so none is decided twice. */
    private final DecidedAnchors decided = new DecidedAnchors();
    /** Placements built in parts, by the population area of each part not built yet (pending or failed). */
    private final Map<Long, Set<Placement>> unbuiltByArea = new HashMap<>();
    /** Placements with queued marker handoffs, by the chunk each marker waits for. */
    private final Map<Long, Set<Placement>> handoffsByChunk = new HashMap<>();

    /**
     * A ledger that is a whole save on its own, with its own counts; for tests and tools.
     * @param changed called after every change, so the owner can mark its saved data dirty
     */
    public PlacementLedger(int dimension, IdSource ids, Runnable changed) {
        this(dimension, ids, new SaveLedger(SaveLedger.NAME), changed);
    }

    /** A ledger that is never asked for a requested placement; for tests and tools. */
    public PlacementLedger(int dimension, IdSource ids, SaveSlots slots, Runnable changed) {
        this(dimension, ids, slots, NO_REQUESTS, changed);
    }

    /**
     * @param slots    the save-wide occurrence counts, requested placements included
     * @param requests where requested placements are saved
     * @param changed  called after every change of anything else, so the owner can mark its saved data dirty
     */
    public PlacementLedger(int dimension, IdSource ids, SaveSlots slots, RequestRecords requests, Runnable changed) {
        this.dimension = dimension;
        this.ids = ids;
        this.slots = slots;
        this.requests = requests;
        this.changed = changed;
    }

    public int dimension() {
        return dimension;
    }

    /** Tells the one place the placement is saved in that it changed. */
    private void recordChanged(Placement placement) {
        if (placement.request() != null) {
            requests.changed(placement);
        } else {
            changed.run();
        }
    }

    /**
     * Where the vanilla neighbours of a space can matter: its columns, widened by the external
     * margin, at the heights it uses.
     */
    public static Box vanillaArea(VolumeSet space) {
        return RegionIndex.widen(space.bounds(), EXTERNAL_MARGIN);
    }

    /** What the candidate occupies, changes or protects: the space {@link #nearVanilla} keeps the margin for. */
    public static VolumeSet vanillaSpace(Candidate candidate) {
        return candidate.occupied().union(candidate.accessProtection());
    }

    /**
     * The margin rule for vanilla structure pieces: the first piece whose box, grown by the
     * external margin in X and Z but not in height, meets the space; null when none does. A piece without a box does not count. A piece
     * that counts at every height is thus kept the margin away at any height, while a deep piece
     * leaves the surface above it free.
     */
    @Nullable
    public static <T> T nearVanilla(VolumeSet all, List<T> pieces, Function<T, Box> box) {
        for (T piece : pieces) {
            Box counted = box.apply(piece);
            if (counted != null && all.intersects(RegionIndex.widen(counted, EXTERNAL_MARGIN))) {
                return piece;
            }
        }
        return null;
    }

    /**
     * Checks the candidate against every placement that holds space and, when nothing is in the
     * way, records it as a new approved placement in the same step. Otherwise records nothing and
     * returns the reason. The rules, strongest first:
     * <ul>
     * <li>"external": what the candidate occupies, changes or protects keeps fewer empty columns
     * than the external margin from an external structure that was allowed to generate, or meets
     * one of its entrance approaches;</li>
     * <li>"reserved": what the candidate occupies or changes (structure and terrain-change space)
     * meets what another placement occupies or changes, or the rock one of the two keeps solid
     * underground around its structure space (its shell and cover) meets what the other occupies
     * or changes;</li>
     * <li>"access": what the candidate occupies or changes meets another placement's entrance
     * routes or their supporting blocks, or the candidate's own entrance protection meets what
     * another placement occupies or changes;</li>
     * <li>"spacing": one of the two is in the sky over the other ({@link #skyOver}), or fewer
     * empty columns between the two structure spaces than the larger of the
     * two clearances, at any height. The one exception: the two structure
     * spaces stand over common columns, one above the other without meeting, and both sides let
     * the other's spacing group share their columns. Side by side the clearance still applies.</li>
     * <li>"limit": the type's occurrence limit is reached, counted across the save or in this
     * dimension. A test candidate is never limited and takes no slot. The slot
     * is taken in the same step as the reservation.</li>
     * </ul>
     * A requested candidate that passes is saved first; when that fails nothing is recorded.
     * Entrance protections may meet each other: both stay free, and so may the rock two
     * underground placements keep solid. Occupied and changed space never meets anything else even
     * under a column-sharing exception. The rules between two at their heights have one owner,
     * {@link #between(Candidate, Candidate)} and the form of it this method uses.
     */
    public ReserveResult reserve(Candidate candidate) {
        if (candidate.dimension != dimension) {
            throw new IllegalArgumentException("candidate for dimension " + candidate.dimension + " given to the ledger of " + dimension);
        }
        VolumeSet all = candidate.occupied().union(candidate.accessProtection());
        Box b = all.bounds();
        for (ExternalRecord e : externalIndex.near(RegionIndex.widen(b, EXTERNAL_MARGIN))) {
            if (e.holdsSpace() && e.tooClose(all, EXTERNAL_MARGIN)) {
                return ReserveResult.refused(RejectionReason.EXTERNAL);
            }
        }
        Claim mine = Claim.of(candidate);
        // Within the larger clearance, or within the widest shell of a placement held, of all the
        // candidate occupies, changes, protects or keeps solid.
        int reach = Math.max(Math.max(candidate.spacing.clearance(), largestClearance), widestShell);
        boolean access = false;
        boolean spacing = false;
        for (Placement other : placementIndex.near(RegionIndex.widen(all.union(mine.solid).bounds(), reach))) {
            if (!other.holdsSpace()) {
                continue;
            }
            RejectionReason refusal = between(mine, Claim.of(other));
            if (refusal == RejectionReason.RESERVED) {
                return ReserveResult.refused(RejectionReason.RESERVED);
            }
            access |= refusal == RejectionReason.ACCESS;
            spacing |= refusal == RejectionReason.SPACING;
        }
        if (access) {
            return ReserveResult.refused(RejectionReason.ACCESS);
        }
        if (spacing) {
            return ReserveResult.refused(RejectionReason.SPACING);
        }
        if (!candidate.test && candidate.limit.limited() && slotsTaken(candidate.type, candidate.limit.saveWide()) >= candidate.limit.max()) {
            // A test candidate is never limited; see takesSlot for which placements count.
            return ReserveResult.refused(RejectionReason.LIMIT);
        }
        Placement placement = new Placement(ids.next(), candidate.type, candidate.template, dimension,
                candidate.anchorX, candidate.anchorY, candidate.anchorZ, candidate.rotation,
                candidate.structureSpace, candidate.terrainChangeSpace, candidate.accessRoutes, candidate.accessSupport,
                candidate.spacing, candidate.test, candidate.mode, candidate.builtInParts, candidate.parts(), PlacementState.APPROVED, "");
        placement.setBuildRecord(candidate.foundation, candidate.templateIdentity);
        placement.setPlan(candidate.plan());
        placement.setNoSkyLight(candidate.noSkyLight());
        placement.setSlope(candidate.slope());
        placement.setAir(candidate.air);
        placement.setIsland(candidate.island == null ? null : candidate.island.copy());
        placement.setWork(candidate.work().copy());
        placement.setWay(candidate.way());
        placement.setAssembly(candidate.assembly());
        if (candidate.requestKey != null) {
            placement.setRequest(new RequestRecord(candidate.requestKey, candidate.requestMarkers, candidate.requestHighestCorner));
            try {
                requests.begin(placement);
            } catch (IOException e) {
                return ReserveResult.notSaved(e.toString());
            }
            // Its slot is counted from the request records, which hold it now.
            add(placement);
            return ReserveResult.reserved(placement);
        }
        add(placement);
        if (takesSlot(placement)) {
            slots.take(dimension, placement.structureType());
        }
        changed.run();
        return ReserveResult.reserved(placement);
    }

    /**
     * The rules of {@link #reserve} between two candidates at the heights they were found, for a
     * planner that must judge two candidates before either is reserved: "reserved", "access" or
     * "spacing", the strongest that applies; null when both may be reserved.
     */
    @Nullable
    public static RejectionReason between(Candidate one, Candidate other) {
        return between(Claim.of(one), Claim.of(other));
    }

    /**
     * The rules between two placements or candidates at their heights, strongest first:
     * "reserved" when what one occupies or changes meets what the other occupies or changes or
     * keeps solid underground; "access" when what one occupies or changes meets the other's
     * entrance protection; "spacing" when they are too close by {@link SpacingRule#tooClose},
     * one stands in the sky over the other ({@link #skyOver}), or one fills space that the other,
     * which hangs from a ceiling, keeps free below it. Null when none applies.
     */
    @Nullable
    private static RejectionReason between(Claim one, Claim other) {
        RejectionReason meeting = meeting(one, other);
        if (meeting != null) {
            return meeting;
        }
        boolean below = one.free.intersects(other.occupied) || other.free.intersects(one.occupied);
        return below || one.spacing.tooClose(one.space, other.spacing, other.space) || skyOver(one, other) ? RejectionReason.SPACING : null;
    }

    /**
     * True when one of the two is in the sky and both occupy or change blocks over a common
     * column, whatever their spacing and groups say. Only a placement below the land may lie under
     * a sky structure, when their groups allow it on both sides.
     */
    private static boolean skyOver(Claim one, Claim other) {
        if (one.mode != StructureTypeSpec.PlacementMode.SKY && other.mode != StructureTypeSpec.PlacementMode.SKY) {
            return false;
        }
        boolean below = belowTheLand(one.mode) || belowTheLand(other.mode);
        return !(below && one.spacing.mayShareColumnsWith(other.spacing)) && one.occupied.sharesColumnsWith(other.occupied);
    }

    /** True for a mode whose placements always have rock above them. */
    private static boolean belowTheLand(StructureTypeSpec.PlacementMode mode) {
        return mode == StructureTypeSpec.PlacementMode.UNDERGROUND || mode == StructureTypeSpec.PlacementMode.CAVE_FLOOR
                || mode == StructureTypeSpec.PlacementMode.CEILING;
    }

    /**
     * The rules of {@link #between(Claim, Claim)} that need the two to meet: "reserved" or
     * "access"; null when they do not meet.
     */
    @Nullable
    private static RejectionReason meeting(Claim one, Claim other) {
        if (one.occupied.intersects(other.occupied) || one.occupied.intersects(other.solid) || one.solid.intersects(other.occupied)) {
            return RejectionReason.RESERVED;
        }
        if (one.occupied.intersects(other.protection) || one.protection.intersects(other.occupied)) {
            return RejectionReason.ACCESS;
        }
        return null;
    }

    /** What the reservation rules compare of one placement or candidate at its height. */
    private static final class Claim {
        final VolumeSet occupied;
        final VolumeSet protection;
        final VolumeSet solid;
        /** What it keeps free of other placements below it. */
        final VolumeSet free;
        /** Null for {@link #cells}, which only {@link #meeting} compares. */
        @Nullable
        final SpacingRule spacing;
        final VolumeSet space;
        /** Null for {@link #cells}. */
        @Nullable
        final StructureTypeSpec.PlacementMode mode;

        private Claim(VolumeSet occupied, VolumeSet protection, VolumeSet solid, VolumeSet free, @Nullable SpacingRule spacing, VolumeSet space,
                      @Nullable StructureTypeSpec.PlacementMode mode) {
            this.occupied = occupied;
            this.protection = protection;
            this.solid = solid;
            this.free = free;
            this.spacing = spacing;
            this.space = space;
            this.mode = mode;
        }

        static Claim of(Candidate c) {
            return new Claim(c.occupied(), c.accessProtection(), c.keptSolid(), c.keptFree(), c.spacing, c.structureSpace, c.mode);
        }

        static Claim of(Placement p) {
            return new Claim(p.occupied(), p.accessProtection(), p.keptSolid(), p.keptFree(), p.spacing(), p.structureSpace(), p.mode());
        }

        /** Cells a placement would change, with no space, protection or spacing of their own. */
        static Claim cells(VolumeSet changed) {
            return new Claim(changed, VolumeSet.empty(), VolumeSet.empty(), VolumeSet.empty(), null, VolumeSet.empty(), null);
        }
    }

    /**
     * The reservation rules that do not depend on a candidate's height, for a candidate whose
     * height is not known yet, strongest first: "external" when what it occupies, changes or
     * protects keeps fewer empty columns than the external margin from the envelope of an
     * external structure allowed to generate (columns count at every height; the entrance
     * approaches depend on height and wait for the full rules); "spacing" when another
     * placement is too close by {@link SpacingRule#tooClose} and nothing either of them occupies,
     * changes or protects shares a column with the other (so no height can make them stack or
     * meet, and they are too close at every height), or one of the two is in the sky over the
     * other ({@link #skyOver}); and "limit" when the occurrence limit is
     * reached. Null when none applies;
     * the full rules of {@link #reserve} still run once the height is known. Records nothing.
     */
    @Nullable
    public RejectionReason refusalAtAnyHeight(Candidate candidate) {
        VolumeSet all = candidate.occupied().union(candidate.accessProtection());
        Box bounds = all.bounds();
        for (ExternalRecord e : externalIndex.near(RegionIndex.widen(bounds, EXTERNAL_MARGIN))) {
            if (e.holdsSpace() && e.envelopeTooClose(all, EXTERNAL_MARGIN)) {
                return RejectionReason.EXTERNAL;
            }
        }
        int reach = Math.max(candidate.spacing.clearance(), largestClearance);
        for (Placement other : placementIndex.near(RegionIndex.widen(all.bounds(), reach))) {
            if (!other.holdsSpace()) {
                continue;
            }
            if (all.sharesColumnsWith(other.everything())) {
                if (skyOver(Claim.of(candidate), Claim.of(other))) {
                    return RejectionReason.SPACING;
                }
                continue;
            }
            if (candidate.spacing.tooClose(candidate.structureSpace, other.spacing(), other.structureSpace())) {
                return RejectionReason.SPACING;
            }
        }
        return limitReached(candidate) ? RejectionReason.LIMIT : null;
    }

    /** True when the occurrence limit of the candidate's type is reached, wherever the candidate would stand. */
    public boolean limitReached(Candidate candidate) {
        return !candidate.test && candidate.limit.limited() && slotsTaken(candidate.type, candidate.limit.saveWide()) >= candidate.limit.max();
    }

    /**
     * How many of the given placements are unfinished: approved or under construction, so neither
     * completed nor suspended yet. Ids that are not in this ledger do not count.
     */
    public long unfinishedAmong(Collection<Long> ids) {
        long n = 0;
        for (long id : ids) {
            Placement p = placements.get(id);
            if (p != null && (p.state() == PlacementState.APPROVED || p.state() == PlacementState.UNDER_CONSTRUCTION)) {
                n++;
            }
        }
        return n;
    }

    /**
     * Decides an external structure (ARC-006): the saved answer when this adapter and key were
     * decided before; otherwise cancel when the envelope, with the external margin, or an
     * entrance approach meets anything a library placement occupies, changes or protects, and
     * proceed otherwise, recording the envelope. Other external structures play no part.
     */
    ExternalStructureGate.Result decideExternal(String adapter, String key, Box envelope, List<Box> entrances) {
        String id = ExternalRecord.id(adapter, key);
        ExternalRecord saved = externals.get(id);
        if (saved != null) {
            return new ExternalStructureGate.Result(saved.decision(), false);
        }
        Placement met = libraryMet(adapter, key, envelope, entrances);
        ExternalStructureGate.Decision decision = met != null ? ExternalStructureGate.Decision.CANCEL : ExternalStructureGate.Decision.PROCEED;
        addExternal(new ExternalRecord(adapter, key, decision, envelope, entrances));
        changed.run();
        return new ExternalStructureGate.Result(decision, true, met == null ? null : named(met, adapter, key, envelope, entrances));
    }

    /**
     * Checks a small external feature that is not recorded, as vanilla trees are not: cancel when
     * its envelope, with the external margin, or an entrance approach meets anything a library
     * placement occupies, changes or protects; otherwise proceed. Nothing is saved, so only a
     * cancel is a decision to report ({@code first} true); a proceed has {@code first} false.
     */
    ExternalStructureGate.Result checkExternal(String adapter, String key, Box envelope, List<Box> entrances) {
        Placement met = libraryMet(adapter, key, envelope, entrances);
        return met != null
                ? new ExternalStructureGate.Result(ExternalStructureGate.Decision.CANCEL, true, named(met, adapter, key, envelope, entrances))
                : new ExternalStructureGate.Result(ExternalStructureGate.Decision.PROCEED, false);
    }

    /**
     * The library placement that holds space and that the envelope, with the external margin, or
     * an entrance approach would meet, the lowest id first; null when there is none. A placement
     * built in parts counts with its whole reservation, its pending parts included.
     */
    @Nullable
    private Placement libraryMet(String adapter, String key, Box envelope, List<Box> entrances) {
        ExternalRecord probe = new ExternalRecord(adapter, key, ExternalStructureGate.Decision.PROCEED, envelope, entrances);
        Placement met = null;
        for (Placement p : placementIndex.near(RegionIndex.widen(probe.bounds(), EXTERNAL_MARGIN))) {
            if (p.holdsSpace() && probe.tooClose(p.everything(), EXTERNAL_MARGIN) && (met == null || p.id() < met.id())) {
                met = p;
            }
        }
        return met;
    }

    /**
     * The met placement as the cancel names it; for one built in parts also how many of its parts
     * are built, and of the parts whose share of its space the structure would meet (with the
     * external margin), how many are still pending.
     */
    private static String named(Placement p, String adapter, String key, Box envelope, List<Box> entrances) {
        String name = "placement #" + p.id() + " of " + p.structureType();
        if (!p.builtInParts()) {
            return name;
        }
        ExternalRecord probe = new ExternalRecord(adapter, key, ExternalStructureGate.Decision.PROCEED, envelope, entrances);
        int reached = 0;
        int pending = 0;
        for (Part part : p.parts()) {
            Box area = part.area();
            List<Box> inArea = new ArrayList<>();
            for (Box b : p.everything().boxes()) {
                Box clipped = b.withinColumns(area);
                if (clipped != null) {
                    inArea.add(clipped);
                }
            }
            if (!inArea.isEmpty() && probe.tooClose(VolumeSet.of(inArea), EXTERNAL_MARGIN)) {
                reached++;
                if (part.state() == PartState.PENDING) {
                    pending++;
                }
            }
        }
        return name + " (" + p.partsBuilt() + " of " + p.parts().size() + " parts built; it reaches " + reached + (reached == 1 ? " part, " : " parts, ")
                + pending + " of them pending)";
    }

    /**
     * Records an external structure its mod cannot cancel: the saved answer when this adapter and
     * key were decided before; otherwise the envelope is recorded and the answer is proceed, even
     * where it meets a library placement (the clash monitor reports that clash after the build).
     */
    ExternalStructureGate.Result recordExternal(String adapter, String key, Box envelope, List<Box> entrances) {
        ExternalRecord saved = externals.get(ExternalRecord.id(adapter, key));
        if (saved != null) {
            return new ExternalStructureGate.Result(saved.decision(), false);
        }
        addExternal(new ExternalRecord(adapter, key, ExternalStructureGate.Decision.PROCEED, envelope, entrances));
        changed.run();
        return new ExternalStructureGate.Result(ExternalStructureGate.Decision.PROCEED, true);
    }

    /**
     * Replaces the envelope and entrance approaches of an external structure decided proceed
     * earlier, once its mod has built it and knows its real extent; library candidates then keep
     * away from what was built. Only a saved proceed for this adapter and key is replaced; anything
     * else changes nothing and answers false.
     */
    boolean replaceExternal(String adapter, String key, Box envelope, List<Box> entrances) {
        ExternalRecord saved = externals.get(ExternalRecord.id(adapter, key));
        if (saved == null || saved.decision() != ExternalStructureGate.Decision.PROCEED) {
            return false;
        }
        externalIndex.remove(saved, saved.bounds());
        addExternal(new ExternalRecord(adapter, key, ExternalStructureGate.Decision.PROCEED, envelope, entrances));
        changed.run();
        return true;
    }

    /** Every external decision in this dimension, in the order they were made. */
    public Collection<ExternalRecord> externals() {
        return Collections.unmodifiableCollection(externals.values());
    }

    /** External structures allowed to generate whose envelope or entrance approaches contain the block. */
    public List<ExternalRecord> externalsAt(int x, int y, int z) {
        List<ExternalRecord> result = new ArrayList<>();
        Box block = Box.between(x, y, z, x, y, z);
        for (ExternalRecord e : externalIndex.near(block)) {
            if (!e.holdsSpace()) {
                continue;
            }
            boolean in = e.envelope().intersects(block);
            for (Box entrance : e.entrances()) {
                in |= entrance.intersects(block);
            }
            if (in) {
                result.add(e);
            }
        }
        return result;
    }

    /**
     * The type's candidate of that chunk was decided, approved or rejected; it is never decided
     * again. False when it was recorded before.
     */
    public boolean markDecided(ResourceLocation type, int chunkX, int chunkZ) {
        boolean first = decided.mark(type, chunkX, chunkZ);
        if (first) {
            changed.run();
        }
        return first;
    }

    /** The candidates of this dimension already decided. */
    public DecidedAnchors decided() {
        return decided;
    }

    /**
     * Moves one part of a placement built in parts to a new state. The placement's own state is
     * not changed here: completion and suspension go through {@link #setState}. The part of a
     * placement built in one step follows that placement's state and is not set here.
     */
    public void setPartState(Placement placement, Part part, PartState state) {
        if (placements.get(placement.id()) != placement) {
            throw new IllegalArgumentException("placement " + placement.id() + " is not in this ledger");
        }
        if (!placement.builtInParts()) {
            throw new IllegalStateException("placement " + placement.id() + " is built in one step; its part follows its state");
        }
        if (!placement.parts().contains(part)) {
            throw new IllegalArgumentException(part + " is not a part of placement " + placement.id());
        }
        if (part.state() != PartState.BUILT && state == PartState.BUILT) {
            unindex(unbuiltByArea, Part.areaKey(part.chunkX(), part.chunkZ()), placement);
        } else if (part.state() == PartState.BUILT && state != PartState.BUILT) {
            unbuiltByArea.computeIfAbsent(Part.areaKey(part.chunkX(), part.chunkZ()), k -> new LinkedHashSet<>()).add(placement);
        }
        part.setState(state);
        recordChanged(placement);
    }

    /**
     * Records the first change a player or an explosion made in the reserved space of a part not
     * built yet, pending or failed, so the part's check before writing suspends the placement and
     * a retry is refused. A later change, or one in a built part, is not recorded.
     *
     * @return true when this change was recorded
     */
    public boolean recordPartChange(Placement placement, Part part, String change) {
        if (placements.get(placement.id()) != placement || !placement.parts().contains(part)) {
            throw new IllegalArgumentException(part + " is not a part of placement " + placement.id() + " in this ledger");
        }
        if (part.state() == PartState.BUILT || !part.change().isEmpty()) {
            return false;
        }
        part.setChange(change);
        recordChanged(placement);
        return true;
    }

    /**
     * The placements built in parts with a part not built yet, pending or failed, in the population
     * area of that chunk, in the order they were recorded.
     */
    public List<Placement> unbuiltPartsIn(int chunkX, int chunkZ) {
        Set<Placement> found = unbuiltByArea.get(Part.areaKey(chunkX, chunkZ));
        return found == null ? Collections.<Placement>emptyList() : new ArrayList<>(found);
    }

    /** The placements with a marker that waits for that chunk to load. */
    public List<Placement> queuedHandoffsIn(int chunkX, int chunkZ) {
        Set<Placement> found = handoffsByChunk.get(Part.areaKey(chunkX, chunkZ));
        return found == null ? Collections.<Placement>emptyList() : new ArrayList<>(found);
    }

    /** Placements built in parts that still hold space, are not completed and have a part not yet written. */
    public long withPendingParts() {
        long n = 0;
        for (Placement p : placements.values()) {
            if (p.builtInParts() && p.holdsSpace() && p.state() != PlacementState.COMPLETED && p.partsPending() > 0) {
                n++;
            }
        }
        return n;
    }

    private static void unindex(Map<Long, Set<Placement>> index, long key, Placement placement) {
        Set<Placement> set = index.get(key);
        if (set != null) {
            set.remove(placement);
            if (set.isEmpty()) {
                index.remove(key);
            }
        }
    }

    /**
     * Queues a marker of a completed placement whose chunk is not loaded, to be handed off once
     * when that chunk loads. A marker already handed off, or already queued, is not queued again.
     */
    public void queueHandoff(Placement placement, String marker, int chunkX, int chunkZ) {
        queueHandoff(placement, new PendingHandoff(marker, chunkX, chunkZ, null));
    }

    /** As {@link #queueHandoff(Placement, String, int, int)}, with the place of the marker in the world, so its template is not needed again. */
    public void queueHandoff(Placement placement, Marker placed) {
        queueHandoff(placement, new PendingHandoff(placed.name(), placed.x() >> 4, placed.z() >> 4,
                new int[] {placed.x(), placed.y(), placed.z(), placed.facingIndex()}));
    }

    private void queueHandoff(Placement placement, PendingHandoff handoff) {
        String marker = handoff.marker();
        if (placements.get(placement.id()) != placement) {
            throw new IllegalArgumentException("placement " + placement.id() + " is not in this ledger");
        }
        if (placement.state() != PlacementState.COMPLETED) {
            throw new IllegalStateException("placement " + placement.id() + " is " + placement.state() + "; markers are handed off only after"
                    + " completion");
        }
        if (placement.markersHandedOff().contains(marker)) {
            return;
        }
        for (PendingHandoff h : placement.pendingHandoffs()) {
            if (h.marker().equals(marker)) {
                return;
            }
        }
        placement.queueHandoff(handoff);
        handoffsByChunk.computeIfAbsent(Part.areaKey(handoff.chunkX(), handoff.chunkZ()), k -> new LinkedHashSet<>()).add(placement);
        recordChanged(placement);
    }

    /**
     * Claims a queued marker for its one handoff, as {@link #claimMarker} does, and takes it off
     * the queue in the same step: true the first time, false when it was handed off before.
     */
    public boolean claimQueuedMarker(Placement placement, String marker) {
        if (placements.get(placement.id()) != placement) {
            throw new IllegalArgumentException("placement " + placement.id() + " is not in this ledger");
        }
        if (placement.state() != PlacementState.COMPLETED) {
            throw new IllegalStateException("placement " + placement.id() + " is " + placement.state() + "; markers are handed off only after"
                    + " completion");
        }
        PendingHandoff queued = null;
        for (PendingHandoff h : placement.pendingHandoffs()) {
            if (h.marker().equals(marker)) {
                queued = h;
            }
        }
        boolean removed = placement.removeHandoff(marker);
        if (queued != null) {
            boolean more = false;
            for (PendingHandoff h : placement.pendingHandoffs()) {
                more |= h.chunkX() == queued.chunkX() && h.chunkZ() == queued.chunkZ();
            }
            if (!more) {
                unindex(handoffsByChunk, Part.areaKey(queued.chunkX(), queued.chunkZ()), placement);
            }
        }
        boolean claimed = claimMarker(placement, marker);
        if (removed && !claimed) {
            recordChanged(placement);
        }
        return claimed;
    }

    /**
     * Moves a placement to a new state; releasing goes through {@link #release} instead. The one
     * part of a placement built in one step follows: built when it is completed, failed when it
     * is suspended, pending otherwise. The parts of a placement built in parts change only
     * through {@link #setPartState}.
     */
    public void setState(Placement placement, PlacementState state, String reason) {
        if (placements.get(placement.id()) != placement) {
            throw new IllegalArgumentException("placement " + placement.id() + " is not in this ledger");
        }
        if (state == PlacementState.RELEASED) {
            throw new IllegalArgumentException("only an operator's release releases a placement; see release");
        }
        placement.setState(state, reason);
        if (state == PlacementState.COMPLETED && placement.request() != null) {
            placement.request().completed();
        }
        recordChanged(placement);
    }

    /**
     * Claims a completed placement's marker for its one handoff: true the first time, and the ledger
     * is marked changed so the claim is saved with it; false when it was claimed before, so its
     * handler is not called again. Claimed before the handler is called, so a handler that throws is
     * never called again. After a crash or a forced stop nothing is promised.
     */
    public boolean claimMarker(Placement placement, String marker) {
        if (placements.get(placement.id()) != placement) {
            throw new IllegalArgumentException("placement " + placement.id() + " is not in this ledger");
        }
        if (placement.state() != PlacementState.COMPLETED) {
            throw new IllegalStateException("placement " + placement.id() + " is " + placement.state() + "; markers are handed off only after"
                    + " completion");
        }
        if (placement.markersHandedOff().contains(marker)) {
            return false;
        }
        placement.markerHandedOff(marker);
        recordChanged(placement);
        return true;
    }

    /**
     * Records the build step a placement stopped at and the fingerprint of the blocks its remaining
     * steps will write over, so its construction can be checked and go on after a restart.
     */
    public void setProgress(Placement placement, String step, long fingerprint) {
        if (placements.get(placement.id()) != placement) {
            throw new IllegalArgumentException("placement " + placement.id() + " is not in this ledger");
        }
        placement.setProgress(step, fingerprint);
        recordChanged(placement);
    }

    /** Records the clash monitor's state for a completed placement, so a watch survives a restart. */
    public void setClash(Placement placement, ClashRecord clash) {
        if (placements.get(placement.id()) != placement) {
            throw new IllegalArgumentException("placement " + placement.id() + " is not in this ledger");
        }
        placement.setClash(clash);
        recordChanged(placement);
    }

    /**
     * An operator's release of a suspended placement: its space and its occurrence slot are free
     * again; its blocks stay as they are. The only way a count is lowered.
     */
    public void release(Placement placement) {
        if (placements.get(placement.id()) != placement) {
            throw new IllegalArgumentException("placement " + placement.id() + " is not in this ledger");
        }
        if (placement.state() != PlacementState.SUSPENDED) {
            throw new IllegalStateException("placement " + placement.id() + " is " + placement.state() + "; only a suspended placement is released");
        }
        if (placement.request() != null) {
            // Its slot is counted from the request records, so its state alone frees it.
            placement.request().released(placement.stateReason());
        } else if (takesSlot(placement)) {
            slots.release(dimension, placement.structureType());
            recordedSlots.merge(placement.structureType(), -1, Integer::sum);
        }
        placement.setState(PlacementState.RELEASED, "released by an operator");
        recordChanged(placement);
    }

    @Nullable
    public Placement get(long id) {
        return placements.get(id);
    }

    /** Every placement in this dimension, in the order they were recorded. */
    public Collection<Placement> all() {
        return Collections.unmodifiableCollection(placements.values());
    }

    /** Placements of one structure type, in the order they were recorded. */
    public List<Placement> ofType(ResourceLocation type) {
        List<Placement> result = new ArrayList<>();
        for (Placement p : placements.values()) {
            if (p.structureType().equals(type)) {
                result.add(p);
            }
        }
        return result;
    }

    /**
     * Records the sea floor that is really there under one part of an island, before the part is written:
     * the heights its fill starts at, and the space beyond the plan that a deeper floor needs. Refused,
     * changing nothing, when that space is taken, as {@link #extendFoundation} refuses it.
     *
     * @param real the heights of the part's columns
     * @return what is in the way, or null
     */
    @Nullable
    public String recordSeaFloor(Placement placement, IslandRecord real, VolumeSet extra) {
        String inTheWay = extra.isEmpty() ? null : inTheWay(placement, extra);
        if (inTheWay != null) {
            return inTheWay;
        }
        placement.extendTerrainChange(extra);
        placement.island().take(real);
        recordChanged(placement);
        return null;
    }

    /**
     * Records what one part really adds beside the template, before the part is written, in place of
     * what was planned for its columns. Refused, changing nothing, when a cell of it lies outside the
     * space the placement reserved for changes: such a cell is never written.
     *
     * @param columns the part's columns
     * @return the first stretch outside, or null
     */
    @Nullable
    public Box recordWork(Placement placement, Box columns, SiteWork real) {
        Box outside = real.outside(placement.terrainChangeSpace());
        if (outside == null) {
            placement.work().take(columns, real);
            recordChanged(placement);
        }
        return outside;
    }

    /**
     * Adds foundation cells to a placement built in parts, when the real ground under a part is
     * lower than planned but within the type's foundation depth, or under a trunk set into it: they join its foundation and
     * terrain-change space, so later candidates keep out of them. Refused, changing nothing, when
     * the cells meet another placement that holds space by the rules of {@link #between(Claim,
     * Claim)} that need a meeting (what it occupies, changes, protects or keeps solid
     * underground), or an external structure allowed to generate has one in its envelope or
     * entrance approaches.
     *
     * @return what is in the way, or null when the cells were added
     */
    @Nullable
    public String extendFoundation(Placement placement, VolumeSet extra) {
        if (extra.isEmpty()) {
            return null;
        }
        String inTheWay = inTheWay(placement, extra);
        if (inTheWay != null) {
            return inTheWay;
        }
        // Foundation cells lie in the placement's own columns, so its place in the index stays right.
        placement.extendFoundation(extra);
        recordChanged(placement);
        return null;
    }

    /** What keeps a placement from taking more cells in its own columns, or null when nothing does. */
    @Nullable
    private String inTheWay(Placement placement, VolumeSet extra) {
        if (placements.get(placement.id()) != placement || !placement.builtInParts()) {
            throw new IllegalArgumentException("placement " + placement.id() + " is not a placement built in parts in this ledger");
        }
        Claim cells = Claim.cells(extra);
        for (Placement other : placementIndex.near(RegionIndex.widen(extra.bounds(), widestShell))) {
            if (other != placement && other.holdsSpace() && meeting(cells, Claim.of(other)) != null) {
                return "placement #" + other.id();
            }
        }
        return externalIn(extra);
    }

    /**
     * The spaces near an area that something new may not touch, whatever it is: what every placement
     * that holds space occupies, changes, protects, keeps solid or keeps free, every column a sky structure is
     * over, and every external structure that was allowed to generate, with its margin and entrances.
     * A placement of the type at the anchor is left out: it is the one that is looked at, which may stand there already.
     */
    public List<Box> takenNear(Box area, ResourceLocation type, int anchorX, int anchorZ) {
        List<Box> taken = new ArrayList<>();
        for (Placement p : placementIndex.near(RegionIndex.widen(area, widestShell))) {
            if (!p.holdsSpace() || p.anchorX() == anchorX && p.anchorZ() == anchorZ && p.structureType().equals(type)) {
                continue;
            }
            taken.addAll(p.occupied().boxes());
            taken.addAll(p.accessProtection().boxes());
            taken.addAll(p.keptSolid().boxes());
            taken.addAll(p.keptFree().boxes());
            if (p.mode() == StructureTypeSpec.PlacementMode.SKY) {
                for (Box b : p.occupied().boxes()) {
                    taken.add(Box.between(b.minX(), 0, b.minZ(), b.maxX(), b.maxY(), b.maxZ()));
                }
            }
        }
        for (ExternalRecord e : externalIndex.near(RegionIndex.widen(area, EXTERNAL_MARGIN))) {
            if (e.holdsSpace()) {
                Box wide = RegionIndex.widen(e.envelope(), EXTERNAL_MARGIN);
                taken.add(Box.between(wide.minX(), 0, wide.minZ(), wide.maxX(), 255, wide.maxZ()));
                taken.addAll(e.entrances());
            }
        }
        return taken;
    }

    /** The box of a vanilla structure piece with the margin that is kept from it. */
    public static Box withMargin(Box piece) {
        return RegionIndex.widen(piece, EXTERNAL_MARGIN);
    }

    /**
     * The first external structure allowed to generate whose envelope or one of whose entrance
     * approaches meets the space, as {@code the external structure <adapter> <key>}; null when
     * there is none. No margin applies: this asks what the space would write into.
     */
    @Nullable
    public String externalIn(VolumeSet space) {
        if (space.isEmpty()) {
            return null;
        }
        for (ExternalRecord e : externalIndex.near(space.bounds())) {
            if (!e.holdsSpace()) {
                continue;
            }
            boolean meets = space.intersects(e.envelope());
            for (Box entrance : e.entrances()) {
                meets |= space.intersects(entrance);
            }
            if (meets) {
                return "the external structure " + e.adapter() + " " + e.key();
            }
        }
        return null;
    }

    /** Placements that hold space and whose occupied, changed or protected space meets the box. */
    public List<Placement> holdingIn(Box area) {
        List<Placement> result = new ArrayList<>();
        for (Placement p : placementIndex.near(area)) {
            if (p.holdsSpace() && p.everything().intersects(area)) {
                result.add(p);
            }
        }
        return result;
    }

    /**
     * The widest shell any underground placement in this ledger was approved with: a placement
     * whose shell meets an area holds space within that many blocks of it.
     */
    public int widestShell() {
        return widestShell;
    }

    /** Placements whose occupied, changed or protected space contains the block. */
    public List<Placement> at(int x, int y, int z) {
        List<Placement> result = new ArrayList<>();
        Box block = Box.between(x, y, z, x, y, z);
        for (Placement p : placementIndex.near(block)) {
            if (p.everything().intersects(block)) {
                result.add(p);
            }
        }
        return result;
    }

    /** Placements of the type that count against its limit, across the save or in this dimension. */
    int slotsTaken(ResourceLocation type, boolean saveWide) {
        return saveWide ? slots.taken(type) : slots.taken(dimension, type);
    }

    /**
     * The one rule for occurrence slots: every placement world generation made or a mod requested
     * takes one and keeps it whatever happens to its blocks, until an operator releases it; test
     * placements take none.
     */
    static boolean takesSlot(Placement placement) {
        return !placement.test() && placement.state() != PlacementState.RELEASED;
    }

    /**
     * Raises this dimension's counts to what its own records show, after they were read: records
     * saved before counts were kept, or a crash between the two files, never leave this
     * dimension's count lower than its placements. Loading never lowers a count, so slots of records
     * lost in a crash stay taken; only {@link #release} lowers one. Dimensions load on demand: until a dimension loads, the
     * save-wide count holds what the counts file says for it.
     */
    void syncSlots() {
        for (Map.Entry<ResourceLocation, Integer> e : recordedSlots.entrySet()) {
            slots.atLeast(dimension, e.getKey(), e.getValue());
        }
    }

    /** Adds a placement read from saved data. */
    void restore(Placement placement) {
        if (placements.containsKey(placement.id())) {
            throw new IllegalStateException("placement id " + placement.id() + " is in use twice");
        }
        add(placement);
    }

    /** Adds an external decision read from saved data. */
    void restoreExternal(ExternalRecord record) {
        addExternal(record);
    }

    private void addExternal(ExternalRecord record) {
        externals.put(ExternalRecord.id(record.adapter(), record.key()), record);
        externalIndex.add(record, record.bounds());
    }

    private void add(Placement placement) {
        placements.put(placement.id(), placement);
        if (placement.request() == null && takesSlot(placement)) {
            recordedSlots.merge(placement.structureType(), 1, Integer::sum);
        }
        largestClearance = Math.max(largestClearance, placement.spacing().clearance());
        if (placement.mode() == StructureTypeSpec.PlacementMode.UNDERGROUND) {
            widestShell = Math.max(widestShell, placement.planShell());
        }
        placementIndex.add(placement, placement.everything().bounds());
        if (placement.builtInParts()) {
            for (Part part : placement.parts()) {
                if (part.state() != PartState.BUILT) {
                    unbuiltByArea.computeIfAbsent(Part.areaKey(part.chunkX(), part.chunkZ()), k -> new LinkedHashSet<>()).add(placement);
                }
            }
        }
        for (PendingHandoff h : placement.pendingHandoffs()) {
            handoffsByChunk.computeIfAbsent(Part.areaKey(h.chunkX(), h.chunkZ()), k -> new LinkedHashSet<>()).add(placement);
        }
    }
}
