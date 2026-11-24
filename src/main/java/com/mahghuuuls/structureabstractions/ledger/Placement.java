package com.mahghuuuls.structureabstractions.ledger;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import javax.annotation.Nullable;

import com.mahghuuuls.structureabstractions.api.PlacementView;
import com.mahghuuuls.structureabstractions.definition.Rotations;
import com.mahghuuuls.structureabstractions.geometry.Box;
import com.mahghuuuls.structureabstractions.geometry.Rotation;
import com.mahghuuuls.structureabstractions.geometry.VolumeSet;

import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.BlockPos;

/**
 * One placement as the ledger records it: identity, where it is, its reserved spaces in world
 * positions, and its state. Only the ledger changes the state. The spaces are kept in world
 * positions so the reservation still holds when the structure type's definition is missing.
 */
public final class Placement implements PlacementView {

    private final long id;
    private final ResourceLocation type;
    private final ResourceLocation template;
    private final int dimension;
    private final int anchorX;
    private final int anchorY;
    private final int anchorZ;
    private final Rotation rotation;
    private final VolumeSet structureSpace;
    private final VolumeSet terrainChangeSpace;
    private final List<Box> accessRoutes;
    private final VolumeSet accessSupport;
    private final SpacingRule spacing;
    private final boolean test;
    private PlacementState state;
    private String stateReason;
    private final Set<String> markersHandedOff = new LinkedHashSet<>();
    private String progress = "";
    private long fingerprint;
    private VolumeSet foundation = VolumeSet.empty();
    private long templateIdentity;
    @Nullable
    private ClashRecord clash;

    Placement(long id, ResourceLocation type, ResourceLocation template, int dimension, int anchorX, int anchorY, int anchorZ,
              Rotation rotation, VolumeSet structureSpace, VolumeSet terrainChangeSpace, List<Box> accessRoutes,
              VolumeSet accessSupport, SpacingRule spacing, boolean test, PlacementState state, String stateReason) {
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
        this.state = state;
        this.stateReason = stateReason;
    }

    @Override
    public long id() {
        return id;
    }

    @Override
    public ResourceLocation structureType() {
        return type;
    }

    @Override
    public ResourceLocation template() {
        return template;
    }

    @Override
    public int dimension() {
        return dimension;
    }

    @Override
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

    @Override
    public net.minecraft.util.Rotation rotation() {
        return Rotations.toMinecraft(rotation);
    }

    @Override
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
    VolumeSet everything() {
        return occupied().union(accessProtection());
    }

    void setState(PlacementState newState, String reason) {
        this.state = newState;
        this.stateReason = reason == null ? "" : reason;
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

    void setClash(@Nullable ClashRecord clash) {
        this.clash = clash;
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
