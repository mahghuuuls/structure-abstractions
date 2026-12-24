package com.mahghuuuls.structureabstractions.ledger;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import javax.annotation.Nullable;

import com.mahghuuuls.structureabstractions.api.StructureTypeSpec;
import com.mahghuuuls.structureabstractions.definition.Assembly;
import com.mahghuuuls.structureabstractions.definition.Marker;
import com.mahghuuuls.structureabstractions.definition.Rotations;
import com.mahghuuuls.structureabstractions.geometry.Box;
import com.mahghuuuls.structureabstractions.geometry.Rotation;
import com.mahghuuuls.structureabstractions.geometry.VolumeSet;

import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.BlockPos;

/**
 * One placement as the ledger records it: identity, where it is, its reserved spaces in world
 * positions, its state, and its parts, one for each population area it writes into. Only the
 * ledger changes the state. The spaces are kept in world positions so the reservation still
 * holds when the structure type's definition is missing.
 */
public final class Placement {

    private final long id;
    private final ResourceLocation type;
    private final ResourceLocation template;
    private final int dimension;
    private final int anchorX;
    private final int anchorY;
    private final int anchorZ;
    private final Rotation rotation;
    private final VolumeSet structureSpace;
    private VolumeSet terrainChangeSpace;
    private final List<Box> accessRoutes;
    private final VolumeSet accessSupport;
    private final SpacingRule spacing;
    private final boolean test;
    private final StructureTypeSpec.PlacementMode mode;
    private final boolean builtInParts;
    private final List<Part> parts;
    private final List<PendingHandoff> pendingHandoffs = new ArrayList<>();
    /** The terrain settings it was approved with, for a placement built in parts: variation, depth, hillside (1), water (1). */
    private int[] plan = new int[PLAN_SIZE];
    private boolean noSkyLight;
    private int slope;
    @Nullable
    private AirSettings air;
    @Nullable
    private IslandRecord island;
    private SiteWork work = new SiteWork();
    @Nullable
    private WayIn way;
    private Assembly assembly = Assembly.PLAIN;
    private PlacementState state;
    private String stateReason;
    private final Set<String> markersHandedOff = new LinkedHashSet<>();
    private String progress = "";
    private long fingerprint;
    private VolumeSet foundation = VolumeSet.empty();
    private long templateIdentity;
    @Nullable
    private ClashRecord clash;
    @Nullable
    private RequestRecord request;

    Placement(long id, ResourceLocation type, ResourceLocation template, int dimension, int anchorX, int anchorY, int anchorZ,
              Rotation rotation, VolumeSet structureSpace, VolumeSet terrainChangeSpace, List<Box> accessRoutes,
              VolumeSet accessSupport, SpacingRule spacing, boolean test, StructureTypeSpec.PlacementMode mode, boolean builtInParts,
              List<Part> parts, PlacementState state, String stateReason) {
        if (parts.isEmpty()) {
            throw new IllegalArgumentException("placement " + id + " has no part");
        }
        if (!builtInParts && parts.size() != 1) {
            throw new IllegalArgumentException("placement " + id + " is built in one step but has " + parts.size() + " parts");
        }
        if (!builtInParts && mode != StructureTypeSpec.PlacementMode.SURFACE) {
            throw new IllegalArgumentException("placement " + id + " is " + mode + "; only a placement on the ground surface is built in one step");
        }
        this.id = id;
        this.type = type;
        this.template = template;
        this.dimension = dimension;
        this.anchorX = anchorX;
        this.anchorY = anchorY;
        this.anchorZ = anchorZ;
        this.rotation = rotation;
        this.structureSpace = structureSpace;
        this.terrainChangeSpace = terrainChangeSpace;
        this.accessRoutes = Collections.unmodifiableList(accessRoutes);
        this.accessSupport = accessSupport;
        this.spacing = spacing;
        this.test = test;
        this.mode = mode;
        this.builtInParts = builtInParts;
        this.parts = Collections.unmodifiableList(new ArrayList<>(parts));
        this.state = state;
        this.stateReason = stateReason;
    }

    public long id() {
        return id;
    }

    public ResourceLocation structureType() {
        return type;
    }

    public ResourceLocation template() {
        return template;
    }

    public int dimension() {
        return dimension;
    }

    public BlockPos anchor() {
        return new BlockPos(anchorX, anchorY, anchorZ);
    }

    public int anchorX() {
        return anchorX;
    }

    public int anchorY() {
        return anchorY;
    }

    public int anchorZ() {
        return anchorZ;
    }

    /** The rotation in the library's terms. */
    public Rotation libraryRotation() {
        return rotation;
    }

    public net.minecraft.util.Rotation rotation() {
        return Rotations.toMinecraft(rotation);
    }

    public boolean completed() {
        return state == PlacementState.COMPLETED;
    }

    public VolumeSet structureSpace() {
        return structureSpace;
    }

    public VolumeSet terrainChangeSpace() {
        return terrainChangeSpace;
    }

    public List<Box> accessRoutes() {
        return accessRoutes;
    }

    public VolumeSet accessSupport() {
        return accessSupport;
    }

    /** How far this placement keeps others away, as its structure type declared it. */
    public SpacingRule spacing() {
        return spacing;
    }

    /** True when an operator command placed it; it takes no occurrence slot. */
    public boolean test() {
        return test;
    }

    public PlacementState state() {
        return state;
    }

    /** The places of the settings in {@link #plan()}. */
    static final int PLAN_VARIATION = 0;
    static final int PLAN_DEPTH = 1;
    static final int PLAN_HILLSIDE = 2;
    static final int PLAN_WATER = 3;
    static final int PLAN_SHELL = 4;
    static final int PLAN_COVER = 5;
    static final int PLAN_SIZE = 6;

    /** The ground variation a placement built in parts was approved with. */
    public int planGroundVariation() {
        return plan[PLAN_VARIATION];
    }

    /** The foundation depth a placement built in parts was approved with. */
    public int planFoundationDepth() {
        return plan[PLAN_DEPTH];
    }

    /** The lowest depth of the water that its type asked for when a ship was approved; a ship has no foundation, so it stands in that place. */
    public int planWaterDepth() {
        return plan[PLAN_DEPTH];
    }

    /** Whether hillside excavation was on when a placement built in parts was approved. */
    public boolean planHillsideExcavation() {
        return plan[PLAN_HILLSIDE] != 0;
    }

    /** Whether water was allowed when a placement built in parts was approved. */
    public boolean planAllowWater() {
        return plan[PLAN_WATER] != 0;
    }

    /** The solid blocks around and below its structure space an underground placement was approved with. */
    public int planShell() {
        return plan[PLAN_SHELL];
    }

    /** The solid blocks above its structure space an underground placement was approved with. */
    public int planCover() {
        return plan[PLAN_COVER];
    }

    /**
     * The settings a placement built in parts was approved with: ground variation, foundation
     * depth, hillside excavation (1 or 0) and water (1 or 0) for the surface; shell and cover
     * underground (0 on the surface). A ship has the water depth in the place of the foundation depth.
     */
    int[] plan() {
        return plan.clone();
    }

    void setPlan(int[] values) {
        if (values.length != PLAN_SIZE) {
            throw new IllegalArgumentException("a plan has " + PLAN_SIZE + " values, not " + values.length);
        }
        plan = values.clone();
    }

    /** The settings a placement in the sky or under a ceiling was approved with; null for any other placement. */
    @Nullable
    public AirSettings air() {
        return air;
    }

    /** The settings of {@link #air()} for an operator: a range under a ceiling holds the whole structure, one in the sky its lowest layer. */
    public String airText() {
        return mode == StructureTypeSpec.PlacementMode.CEILING ? "y " + air.minY() + " to " + air.maxY() + ", free distance " + air.freeDistance()
                : String.valueOf(air);
    }

    void setAir(@Nullable AirSettings settings) {
        air = settings;
    }

    /** What an island placement keeps of its type and of the sea floor; null for any other placement. */
    @Nullable
    public IslandRecord island() {
        return island;
    }

    void setIsland(@Nullable IslandRecord record) {
        island = record;
    }

    /** What its build digs and adds beside the template; empty for most placements. */
    public SiteWork work() {
        return work;
    }

    void setWork(SiteWork record) {
        work = record;
    }

    /** The way that leads into it, or null. */
    @Nullable
    public WayIn way() {
        return way;
    }

    void setWay(@Nullable WayIn record) {
        way = record;
    }

    /** What its template was made of; plain when it is the template of a file as it is. */
    public Assembly assembly() {
        return assembly;
    }

    /** What the author calls a marker of this placement, by its name in the template and in the saved records. */
    public Assembly.MarkerName markerName(String saved) {
        return assembly.markerName(saved, template());
    }

    void setAssembly(Assembly made) {
        assembly = made;
    }

    /**
     * True when its dimension has no sky light, as the Nether. Release 1.3.0 never placed anything
     * there and would check its later parts by the wrong rules, so its record needs a newer format;
     * the record says it because a saved file knows only the number of its dimension.
     */
    public boolean noSkyLight() {
        return noSkyLight;
    }

    /** How many columns wide the slope beside it may be; 0 for a placement without one. What it adds is part of {@link #work()}. */
    public int slope() {
        return slope;
    }

    void setSlope(int width) {
        slope = width;
    }

    void setNoSkyLight(boolean without) {
        noSkyLight = without;
    }

    /** Where the placement goes: on the ground surface, underground, in the sky or in the sea. */
    public StructureTypeSpec.PlacementMode mode() {
        return mode;
    }

    /**
     * True when it is planned once and built one part per population area; false when it is
     * built in one step, as one part.
     */
    public boolean builtInParts() {
        return builtInParts;
    }

    /**
     * Its parts: for a placement built in parts, one for each population area it writes into,
     * ordered by chunk x then chunk z; for one built in one step, its one part.
     */
    public List<Part> parts() {
        return parts;
    }

    public int partsBuilt() {
        return countParts(PartState.BUILT);
    }

    public int partsPending() {
        return countParts(PartState.PENDING);
    }

    /** The part named by that chunk's population area, or null when the placement has none there. */
    @Nullable
    public Part part(int chunkX, int chunkZ) {
        for (Part p : parts) {
            if (p.chunkX() == chunkX && p.chunkZ() == chunkZ) {
                return p;
            }
        }
        return null;
    }

    /** Its parts in the given state. */
    public int countParts(PartState wanted) {
        int n = 0;
        for (Part p : parts) {
            if (p.state() == wanted) {
                n++;
            }
        }
        return n;
    }

    /** The markers that wait for their chunk to load before they are handed off, in the order they were queued. */
    public List<PendingHandoff> pendingHandoffs() {
        return Collections.unmodifiableList(pendingHandoffs);
    }

    void queueHandoff(PendingHandoff handoff) {
        pendingHandoffs.add(handoff);
    }

    boolean removeHandoff(String marker) {
        return pendingHandoffs.removeIf(h -> h.marker().equals(marker));
    }

    /** Why the placement is in its state, for suspended placements; otherwise empty. */
    public String stateReason() {
        return stateReason;
    }

    /** True while the placement holds its space. */
    public boolean holdsSpace() {
        return state != PlacementState.RELEASED;
    }

    /** What the placement occupies or changes: its structure space and terrain-change space. */
    VolumeSet occupied() {
        return structureSpace.union(terrainChangeSpace);
    }

    /** Its entrance routes and the blocks they stand on. */
    VolumeSet accessProtection() {
        return VolumeSet.of(accessRoutes).union(accessSupport);
    }

    /** Everything the placement occupies, changes or protects. */
    public VolumeSet everything() {
        return occupied().union(accessProtection());
    }

    /**
     * The rock an underground placement keeps solid around its structure space: its shell and
     * cover. Empty on the surface.
     */
    public VolumeSet keptSolid() {
        return keptSolid(mode, structureSpace, plan[PLAN_SHELL], plan[PLAN_COVER]);
    }

    /** The space below a structure that hangs from a ceiling, down to its free distance. Empty for any other. */
    VolumeSet keptFree() {
        return keptFree(mode, structureSpace, air);
    }

    /** The space kept free below a structure space in world positions, for its mode and settings. */
    static VolumeSet keptFree(StructureTypeSpec.PlacementMode mode, VolumeSet structureSpace, @Nullable AirSettings air) {
        if (mode != StructureTypeSpec.PlacementMode.CEILING || air == null) {
            return VolumeSet.empty();
        }
        int lowest = structureSpace.bounds().minY();
        List<Box> out = new ArrayList<>();
        for (Box b : structureSpace.boxes()) {
            out.add(Box.between(b.minX(), lowest - air.freeDistance(), b.minZ(), b.maxX(), b.maxY(), b.maxZ()));
        }
        return VolumeSet.of(out);
    }

    /** The rock kept solid around a structure space in world positions, for its mode, shell and cover. */
    static VolumeSet keptSolid(StructureTypeSpec.PlacementMode mode, VolumeSet structureSpace, int shell, int cover) {
        if (mode != StructureTypeSpec.PlacementMode.UNDERGROUND) {
            return VolumeSet.empty();
        }
        return VolumeSet.of(shellAndCover(structureSpace.boxes(), 0, shell, cover));
    }

    /**
     * The boxes an underground structure keeps solid for its structure-space boxes (given at
     * anchor height 0) at an anchor height: each grown by the shell on every side and below, and
     * by the cover above.
     */
    public static List<Box> shellAndCover(List<Box> spaceAtZero, int anchorY, int shell, int cover) {
        List<Box> out = new ArrayList<>();
        for (Box b : spaceAtZero) {
            out.add(Box.between(b.minX() - shell, b.minY() + anchorY - shell, b.minZ() - shell, b.maxX() + shell, b.maxY() + anchorY + cover,
                    b.maxZ() + shell));
        }
        return out;
    }

    /** The one part of a placement built in one step follows its state. */
    void setState(PlacementState newState, String reason) {
        this.state = newState;
        this.stateReason = reason == null ? "" : reason;
        if (!builtInParts) {
            parts.get(0).setState(partStateOf(newState));
        }
    }

    /** The saved world was found to hold the finished build: every part is there, and its markers were handed off as it completed. */
    void foundFinished() {
        for (Part p : parts) {
            p.setState(PartState.BUILT);
        }
        for (Marker m : request.markers()) {
            markersHandedOff.add(m.name());
        }
        pendingHandoffs.clear();
        request.foundSaved();
        setState(PlacementState.COMPLETED, "");
    }

    /**
     * The state of the one part of a placement built in one step, in the given placement state:
     * built when it is completed, failed when it is suspended or released after a suspension,
     * pending while it is approved or under construction.
     */
    static PartState partStateOf(PlacementState state) {
        switch (state) {
            case COMPLETED:
                return PartState.BUILT;
            case SUSPENDED:
            case RELEASED:
                return PartState.FAILED;
            default:
                return PartState.PENDING;
        }
    }

    /** The markers already handed to their handlers, in the order they were handed off. */
    public Set<String> markersHandedOff() {
        return Collections.unmodifiableSet(markersHandedOff);
    }

    void markerHandedOff(String marker) {
        markersHandedOff.add(marker);
    }

    /**
     * The build step the placement's construction last stopped at, by name, or empty when none was
     * recorded: a build that finished in one step, or was cut off without stopping.
     */
    public String progress() {
        return progress;
    }

    /** A fingerprint of the blocks the remaining build steps will write over, taken when it stopped. */
    public long fingerprint() {
        return fingerprint;
    }

    /** The foundation boxes the planner worked out; they are also part of the terrain-change space. */
    public VolumeSet foundation() {
        return foundation;
    }

    /** The identity of the template the placement was planned with, or 0 when none was recorded. */
    public long templateIdentity() {
        return templateIdentity;
    }

    /** The clash monitor's record of this placement, or null when it was never watched. */
    @Nullable
    public ClashRecord clash() {
        return clash;
    }

    /** What a placement made on a mod's request keeps of that request, or null for every other placement. */
    @Nullable
    public RequestRecord request() {
        return request;
    }

    void setRequest(RequestRecord request) {
        this.request = request;
    }

    void setClash(@Nullable ClashRecord clash) {
        this.clash = clash;
    }

    /** Adds foundation cells to the foundation and to the terrain-change space. */
    void extendFoundation(VolumeSet extra) {
        foundation = foundation.union(extra);
        terrainChangeSpace = terrainChangeSpace.union(extra);
    }

    /** Adds cells to the terrain-change space only. */
    void extendTerrainChange(VolumeSet extra) {
        terrainChangeSpace = terrainChangeSpace.union(extra);
    }

    void setBuildRecord(VolumeSet foundation, long templateIdentity) {
        this.foundation = foundation;
        this.templateIdentity = templateIdentity;
    }

    void setProgress(String step, long fingerprint) {
        this.progress = step == null ? "" : step;
        this.fingerprint = fingerprint;
    }
}
