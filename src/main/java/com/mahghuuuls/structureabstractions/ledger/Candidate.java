package com.mahghuuuls.structureabstractions.ledger;

import java.util.Collections;
import java.util.List;

import com.mahghuuuls.structureabstractions.api.StructureTypeSpec;
import com.mahghuuuls.structureabstractions.geometry.Box;
import com.mahghuuuls.structureabstractions.geometry.Rotation;
import com.mahghuuuls.structureabstractions.geometry.VolumeSet;

import net.minecraft.util.ResourceLocation;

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
    /** The terrain settings a placement built in parts keeps: ground variation, foundation depth, hillside excavation, water. */
    final int planVariation;
    final int planDepth;
    final boolean planHillside;
    final boolean planWater;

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
        this.planVariation = 0;
        this.planDepth = 0;
        this.planHillside = false;
        this.planWater = false;
    }

    private Candidate(Candidate c, VolumeSet foundation, long templateIdentity, StructureTypeSpec.PlacementMode mode, boolean builtInParts) {
        this(c, foundation, templateIdentity, mode, builtInParts, c.planVariation, c.planDepth, c.planHillside, c.planWater);
    }

    private Candidate(Candidate c, VolumeSet foundation, long templateIdentity, StructureTypeSpec.PlacementMode mode, boolean builtInParts,
                      int planVariation, int planDepth, boolean planHillside, boolean planWater) {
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
        // Every underground placement is built in parts.
        this.builtInParts = builtInParts || mode == StructureTypeSpec.PlacementMode.UNDERGROUND;
        this.planVariation = planVariation;
        this.planDepth = planDepth;
        this.planHillside = planHillside;
        this.planWater = planWater;
    }

    /**
     * The same candidate with the terrain settings its type has now, which a placement built in
     * parts keeps: each later part is checked against them, as approved.
     */
    public Candidate withPlanSettings(int groundVariation, int foundationDepth, boolean hillsideExcavation, boolean allowWater) {
        return new Candidate(this, foundation, templateIdentity, mode, builtInParts, groundVariation, foundationDepth, hillsideExcavation, allowWater);
    }

    /**
     * The same candidate with what its build needs to go on after a restart: its foundation boxes
     * (also part of the terrain-change space) and its template's identity.
     */
    public Candidate withBuildRecord(VolumeSet foundation, long templateIdentity) {
        return new Candidate(this, foundation, templateIdentity, mode, builtInParts);
    }

    /**
     * The same candidate placed in the given mode; a candidate is on the ground surface unless it
     * says otherwise. An underground candidate is always built in parts.
     */
    public Candidate withMode(StructureTypeSpec.PlacementMode mode) {
        return new Candidate(this, foundation, templateIdentity, mode, builtInParts);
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
        return builtInParts ? Part.covering(occupied()) : Collections.singletonList(Part.whole(occupied(), PartState.PENDING));
    }

    /** Everything the candidate occupies or changes. */
    VolumeSet occupied() {
        return structureSpace.union(terrainChangeSpace);
    }

    /** The entrance routes and the blocks they stand on, which must stay as they are. */
    VolumeSet accessProtection() {
        return VolumeSet.of(accessRoutes).union(accessSupport);
    }
}
