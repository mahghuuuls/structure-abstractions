package com.mahghuuuls.structureabstractions.ledger;

import java.util.Collections;
import java.util.List;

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
    }

    private Candidate(Candidate c, VolumeSet foundation, long templateIdentity) {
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
    }

    /**
     * The same candidate with what its build needs to go on after a restart: its foundation boxes
     * (also part of the terrain-change space) and its template's identity.
     */
    public Candidate withBuildRecord(VolumeSet foundation, long templateIdentity) {
        return new Candidate(this, foundation, templateIdentity);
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
