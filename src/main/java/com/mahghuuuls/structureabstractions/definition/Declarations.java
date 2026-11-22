package com.mahghuuuls.structureabstractions.definition;

import java.util.Collections;
import java.util.List;

import com.mahghuuuls.structureabstractions.geometry.VolumeSet;

/**
 * What a template's author declares besides its blocks, in template positions: markers, entrance
 * routes, spaces to clear or preserve, extra terrain-change space, the structure space, and the
 * template layer that sits on the ground surface. Read from the template's sidecar file. Immutable.
 */
public final class Declarations {

    private final int groundLevel;
    private final VolumeSet structureSpace;
    private final List<Marker> markers;
    private final List<AccessVolume> access;
    private final VolumeSet clear;
    private final VolumeSet preserve;
    private final VolumeSet terrainChange;

    /**
     * @param groundLevel    template layer placed at the ground surface block
     * @param structureSpace declared structure space, or an empty set for the whole template
     */
    public Declarations(int groundLevel, VolumeSet structureSpace, List<Marker> markers, List<AccessVolume> access,
                        VolumeSet clear, VolumeSet preserve, VolumeSet terrainChange) {
        this.groundLevel = groundLevel;
        this.structureSpace = structureSpace;
        this.markers = Collections.unmodifiableList(markers);
        this.access = Collections.unmodifiableList(access);
        this.clear = clear;
        this.preserve = preserve;
        this.terrainChange = terrainChange;
    }

    /** Declarations of a template without a sidecar file. */
    public static Declarations none() {
        return new Declarations(0, VolumeSet.empty(), Collections.<Marker>emptyList(), Collections.<AccessVolume>emptyList(),
                VolumeSet.empty(), VolumeSet.empty(), VolumeSet.empty());
    }

    public int groundLevel() {
        return groundLevel;
    }

    /** The declared structure space; empty means the whole template. */
    public VolumeSet structureSpace() {
        return structureSpace;
    }

    public List<Marker> markers() {
        return markers;
    }

    public List<AccessVolume> access() {
        return access;
    }

    public VolumeSet clear() {
        return clear;
    }

    public VolumeSet preserve() {
        return preserve;
    }

    public VolumeSet terrainChange() {
        return terrainChange;
    }
}
