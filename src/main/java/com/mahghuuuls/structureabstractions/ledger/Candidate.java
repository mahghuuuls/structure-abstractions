package com.mahghuuuls.structureabstractions.ledger;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import javax.annotation.Nullable;

import com.mahghuuuls.structureabstractions.api.StructureTypeSpec;
import com.mahghuuuls.structureabstractions.definition.Assembly;
import com.mahghuuuls.structureabstractions.definition.Marker;
import com.mahghuuuls.structureabstractions.geometry.Box;
import com.mahghuuuls.structureabstractions.geometry.Rotation;
import com.mahghuuuls.structureabstractions.geometry.VolumeSet;

import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.BlockPos;

/**
 * A proposed placement, in world positions, as the planner hands it to the ledger. The ledger
 * decides whether it may be reserved. Immutable.
 */
public final class Candidate {

    final ResourceLocation type;
    final ResourceLocation template;
    final int dimension;
    final int anchorX;
    final int anchorY;
    final int anchorZ;
    final Rotation rotation;
    final VolumeSet structureSpace;
    final VolumeSet terrainChangeSpace;
    final List<Box> accessRoutes;
    final VolumeSet accessSupport;
    final SpacingRule spacing;
    final boolean test;
    final OccurrenceLimit limit;
    final VolumeSet foundation;
    final long templateIdentity;
    final StructureTypeSpec.PlacementMode mode;
    final boolean builtInParts;
    /**
     * The settings a placement built in parts keeps, as {@link Placement#plan()} lists them: ground
     * variation, foundation depth, hillside excavation and water for the surface, shell and cover
     * underground, the water depth asked for a ship in the place of the foundation depth.
     */
    private final int[] plan;
    /** The settings of a candidate in the sky or under a ceiling; null for any other. */
    @Nullable
    final AirSettings air;
    /** What an island placement made from this keeps; null for any other. */
    @Nullable
    final IslandRecord island;
    /** What its build adds beside the template; not to be changed once it is set, by {@link #withWork}. */
    private SiteWork work = new SiteWork();
    /** The way that leads into it, or null; set once, by {@link #withWork}. */
    @Nullable
    private WayIn way;
    /** What its template was made of; set once, by {@link #withAssembly}. */
    private Assembly assembly = Assembly.PLAIN;
    /** See {@link Placement#slope()}; set once, by {@link #withSlope}. */
    private int slope;
    /** See {@link Placement#noSkyLight()}; set once, by {@link #withoutSkyLight}. */
    private boolean noSkyLight;
    /** The key of the mod's request this candidate answers, or null. */
    @Nullable
    final String requestKey;
    /** For a requested candidate, its template's markers in world positions. */
    final List<Marker> requestMarkers;
    /** For a requested candidate, the maximum corner of its turned template in the world, otherwise null. */
    @Nullable
    final BlockPos requestHighestCorner;

    /**
     * @param structureSpace     world structure space
     * @param terrainChangeSpace world terrain-change space (clear spaces, declared terrain change, foundations)
     * @param accessRoutes       world entrance routes, which must stay free
     * @param accessSupport      world blocks the entrance routes stand on
     * @param spacing            how far the placement keeps others away, from its structure type
     * @param test               placed by an operator command rather than by world generation
     */
    Candidate(ResourceLocation type, ResourceLocation template, int dimension, int anchorX, int anchorY, int anchorZ,
              Rotation rotation, VolumeSet structureSpace, VolumeSet terrainChangeSpace, List<Box> accessRoutes,
              VolumeSet accessSupport, SpacingRule spacing, boolean test) {
        this(type, template, dimension, anchorX, anchorY, anchorZ, rotation, structureSpace, terrainChangeSpace, accessRoutes,
                accessSupport, spacing, test, OccurrenceLimit.UNLIMITED);
    }

    /**
     * @param limit the structure type's occurrence limit; a test candidate is never limited
     */
    public Candidate(ResourceLocation type, ResourceLocation template, int dimension, int anchorX, int anchorY, int anchorZ,
                     Rotation rotation, VolumeSet structureSpace, VolumeSet terrainChangeSpace, List<Box> accessRoutes,
                     VolumeSet accessSupport, SpacingRule spacing, boolean test, OccurrenceLimit limit) {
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
        this.limit = limit;
        this.foundation = VolumeSet.empty();
        this.templateIdentity = 0L;
        this.mode = StructureTypeSpec.PlacementMode.SURFACE;
        this.builtInParts = false;
        this.plan = new int[Placement.PLAN_SIZE];
        this.air = null;
        this.island = null;
        this.requestKey = null;
        this.requestMarkers = Collections.emptyList();
        this.requestHighestCorner = null;
    }

    private Candidate(Candidate c, VolumeSet foundation, long templateIdentity, StructureTypeSpec.PlacementMode mode, boolean builtInParts) {
        this(c, foundation, templateIdentity, mode, builtInParts, c.plan, c.air, c.island, c.requestKey, c.requestMarkers, c.requestHighestCorner);
    }

    private Candidate(Candidate c, VolumeSet foundation, long templateIdentity, StructureTypeSpec.PlacementMode mode, boolean builtInParts,
                      int[] plan, @Nullable AirSettings air, @Nullable IslandRecord island, @Nullable String requestKey, List<Marker> requestMarkers,
                      @Nullable BlockPos requestHighestCorner) {
        this.type = c.type;
        this.template = c.template;
        this.dimension = c.dimension;
        this.anchorX = c.anchorX;
        this.anchorY = c.anchorY;
        this.anchorZ = c.anchorZ;
        this.rotation = c.rotation;
        this.structureSpace = c.structureSpace;
        this.terrainChangeSpace = c.terrainChangeSpace;
        this.accessRoutes = c.accessRoutes;
        this.accessSupport = c.accessSupport;
        this.spacing = c.spacing;
        this.test = c.test;
        this.limit = c.limit;
        this.foundation = foundation;
        this.templateIdentity = templateIdentity;
        this.mode = mode;
        // Only a placement on the ground surface may be built in one step.
        this.builtInParts = builtInParts || mode != StructureTypeSpec.PlacementMode.SURFACE;
        this.plan = plan.clone();
        this.noSkyLight = c.noSkyLight;
        this.slope = c.slope;
        this.work = c.work;
        this.way = c.way;
        this.assembly = c.assembly;
        this.air = air;
        this.island = island;
        this.requestKey = requestKey;
        this.requestMarkers = requestMarkers;
        this.requestHighestCorner = requestHighestCorner;
    }

    /** The same candidate in a dimension without sky light. */
    public Candidate withoutSkyLight() {
        Candidate same = new Candidate(this, foundation, templateIdentity, mode, builtInParts);
        same.noSkyLight = true;
        return same;
    }

    /**
     * The same candidate with what its build digs and adds beside the template, as planned.
     *
     * @param in the way that is dug, or null
     */
    public Candidate withWork(SiteWork planned, @Nullable WayIn in) {
        Candidate same = new Candidate(this, foundation, templateIdentity, mode, builtInParts);
        same.work = planned;
        same.way = in;
        return same;
    }

    /** The same candidate with what its template was made of. */
    public Candidate withAssembly(Assembly made) {
        Candidate same = new Candidate(this, foundation, templateIdentity, mode, builtInParts);
        same.assembly = made;
        return same;
    }

    Assembly assembly() {
        return assembly;
    }

    @Nullable
    WayIn way() {
        return way;
    }

    SiteWork work() {
        return work;
    }

    /** The same candidate with a slope so many columns wide beside it; 0 for none. */
    public Candidate withSlope(int width) {
        Candidate same = new Candidate(this, foundation, templateIdentity, mode, builtInParts);
        same.slope = width;
        return same;
    }

    int slope() {
        return slope;
    }

    boolean noSkyLight() {
        return noSkyLight;
    }

    /**
     * The same candidate as the answer to a mod's request under a key not used before in its
     * dimension; a placement made from it is saved before it is reserved.
     *
     * @param markers       the template's markers, turned and in world positions
     * @param highestCorner the maximum corner of the turned template in the world
     */
    public Candidate requested(String key, List<Marker> markers, BlockPos highestCorner) {
        return new Candidate(this, foundation, templateIdentity, mode, builtInParts, plan, air, island, key, markers, highestCorner);
    }

    /**
     * The same candidate with the terrain settings its type has now, which a placement built in
     * parts keeps: each later part is checked against them, as approved.
     */
    public Candidate withPlanSettings(int groundVariation, int foundationDepth, boolean hillsideExcavation, boolean allowWater) {
        int[] values = plan.clone();
        values[Placement.PLAN_VARIATION] = groundVariation;
        values[Placement.PLAN_DEPTH] = foundationDepth;
        values[Placement.PLAN_HILLSIDE] = hillsideExcavation ? 1 : 0;
        values[Placement.PLAN_WATER] = allowWater ? 1 : 0;
        return new Candidate(this, foundation, templateIdentity, mode, builtInParts, values, air, island, requestKey, requestMarkers, requestHighestCorner);
    }

    /**
     * The same candidate with what its build needs to go on after a restart: its foundation boxes
     * (also part of the terrain-change space) and its template's identity.
     */
    public Candidate withBuildRecord(VolumeSet foundation, long templateIdentity) {
        return new Candidate(this, foundation, templateIdentity, mode, builtInParts);
    }

    /**
     * The same candidate placed underground, with the shell and cover its type has now, which the
     * placement keeps: each part is checked, and later decoration kept out, against them as
     * approved. A candidate is on the ground surface unless it says otherwise. An underground
     * candidate is always built in parts.
     */
    public Candidate underground(int shell, int cover) {
        int[] values = plan.clone();
        values[Placement.PLAN_SHELL] = shell;
        values[Placement.PLAN_COVER] = cover;
        return new Candidate(this, foundation, templateIdentity, StructureTypeSpec.PlacementMode.UNDERGROUND, builtInParts, values, null, null,
                requestKey, requestMarkers, requestHighestCorner);
    }

    /** The same candidate placed on the floor of a cave. It is always built in parts. */
    public Candidate caveFloor() {
        return new Candidate(this, foundation, templateIdentity, StructureTypeSpec.PlacementMode.CAVE_FLOOR, builtInParts, plan, null, null, requestKey,
                requestMarkers, requestHighestCorner);
    }

    /** The same candidate placed in the sky, with the settings its type has now, which the placement keeps. It is always built in parts. */
    public Candidate sky(AirSettings settings) {
        return new Candidate(this, foundation, templateIdentity, StructureTypeSpec.PlacementMode.SKY, builtInParts, plan, settings, null, requestKey,
                requestMarkers, requestHighestCorner);
    }

    /** The same candidate hung from the ceiling of a cave, with the settings its type has now, which the placement keeps. It is always built in parts. */
    public Candidate ceiling(AirSettings settings) {
        return new Candidate(this, foundation, templateIdentity, StructureTypeSpec.PlacementMode.CEILING, builtInParts, plan, settings, null, requestKey,
                requestMarkers, requestHighestCorner);
    }

    /** The same candidate placed in the sea, with what its placement keeps of its type and of the sea floor. It is always built in parts. */
    public Candidate island(IslandRecord record) {
        return new Candidate(this, foundation, templateIdentity, StructureTypeSpec.PlacementMode.ISLAND, builtInParts, plan, null, record, requestKey,
                requestMarkers, requestHighestCorner);
    }

    /**
     * The same candidate floating in the sea. It is always built in parts.
     *
     * @param waterDepth the lowest depth of the water that its type asks for, which the placement keeps
     */
    public Candidate ship(int waterDepth) {
        int[] values = plan.clone();
        values[Placement.PLAN_DEPTH] = waterDepth;
        return new Candidate(this, foundation, templateIdentity, StructureTypeSpec.PlacementMode.SHIP, builtInParts, values, null, null, requestKey,
                requestMarkers, requestHighestCorner);
    }

    /** The same candidate on a coast. It is always built in parts. */
    public Candidate coast() {
        return new Candidate(this, foundation, templateIdentity, StructureTypeSpec.PlacementMode.COAST, builtInParts, plan, null, null, requestKey,
                requestMarkers, requestHighestCorner);
    }

    /** The same candidate in the side of a mountain. It is always built in parts. */
    public Candidate mountainSide() {
        return new Candidate(this, foundation, templateIdentity, StructureTypeSpec.PlacementMode.MOUNTAIN_SIDE, builtInParts, plan, null, null, requestKey,
                requestMarkers, requestHighestCorner);
    }

    /** The same candidate as a bridge over a gap. It is always built in parts. */
    public Candidate bridge() {
        return new Candidate(this, foundation, templateIdentity, StructureTypeSpec.PlacementMode.BRIDGE, builtInParts, plan, null, null, requestKey,
                requestMarkers, requestHighestCorner);
    }

    /** The settings a placement made from this candidate keeps. */
    int[] plan() {
        return plan.clone();
    }

    /**
     * The same candidate built in parts, one for each population area its written space meets; a
     * candidate is built in one step, as one part, unless it says otherwise.
     */
    public Candidate inParts() {
        return new Candidate(this, foundation, templateIdentity, mode, true);
    }

    /** The parts of a placement made from this candidate, all pending. */
    List<Part> parts() {
        return builtInParts ? Part.covering(checked()) : Collections.singletonList(Part.whole(occupied(), PartState.PENDING));
    }

    /**
     * What the parts of a placement built in parts cover: everything it occupies or changes, and
     * for an underground candidate the columns of its shell too, so each population area whose
     * rock the shell needs is checked before the placement goes on there.
     */
    VolumeSet checked() {
        int shell = plan[Placement.PLAN_SHELL];
        if (mode != StructureTypeSpec.PlacementMode.UNDERGROUND || shell == 0) {
            return occupied();
        }
        List<Box> grown = new ArrayList<>();
        for (Box b : structureSpace.boxes()) {
            grown.add(Box.between(b.minX() - shell, b.minY(), b.minZ() - shell, b.maxX() + shell, b.maxY(), b.maxZ() + shell));
        }
        return occupied().union(VolumeSet.of(grown));
    }

    /** Everything the candidate occupies or changes. */
    public VolumeSet occupied() {
        return structureSpace.union(terrainChangeSpace);
    }

    /** The entrance routes and the blocks they stand on, which must stay as they are. */
    VolumeSet accessProtection() {
        return VolumeSet.of(accessRoutes).union(accessSupport);
    }

    /** The rock an underground candidate keeps solid around its structure space: its shell and cover. Empty on the surface. */
    VolumeSet keptSolid() {
        return Placement.keptSolid(mode, structureSpace, plan[Placement.PLAN_SHELL], plan[Placement.PLAN_COVER]);
    }

    /** The space a candidate under a ceiling keeps free below it. Empty for any other. */
    VolumeSet keptFree() {
        return Placement.keptFree(mode, structureSpace, air);
    }
}
