package com.mahghuuuls.structureabstractions.definition;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

import javax.annotation.Nullable;

import com.mahghuuuls.structureabstractions.geometry.Box;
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

    /** The kinds of declared space, by the names the sidecar and the commands use. */
    public enum Space {
        STRUCTURE_SPACE, CLEAR, PRESERVE, TERRAIN_CHANGE;

        /** The sidecar key: {@code structure_space}, {@code clear}, {@code preserve} or {@code terrain_change}. */
        public String key() {
            return name().toLowerCase(Locale.ROOT);
        }

        /** The kind with this sidecar key, or null. */
        @Nullable
        public static Space byKey(String key) {
            for (Space s : values()) {
                if (s.key().equals(key)) {
                    return s;
                }
            }
            return null;
        }
    }

    /** The declared boxes of one kind of space. */
    public VolumeSet space(Space kind) {
        switch (kind) {
            case STRUCTURE_SPACE:
                return structureSpace;
            case CLEAR:
                return clear;
            case PRESERVE:
                return preserve;
            default:
                return terrainChange;
        }
    }

    /** These declarations with that kind of space replaced. */
    private Declarations withSpaceSet(Space kind, VolumeSet set) {
        return new Declarations(groundLevel, kind == Space.STRUCTURE_SPACE ? set : structureSpace, markers, access,
                kind == Space.CLEAR ? set : clear, kind == Space.PRESERVE ? set : preserve, kind == Space.TERRAIN_CHANGE ? set : terrainChange);
    }

    /** These declarations with one more box of that kind of space, listed last. */
    public Declarations withSpace(Space kind, Box box) {
        return withSpaceSet(kind, space(kind).union(VolumeSet.of(box)));
    }

    /**
     * These declarations without the box of that kind at the given position in its list (from 0),
     * or null when there is no such box.
     */
    @Nullable
    public Declarations withoutSpace(Space kind, int index) {
        List<Box> boxes = new ArrayList<>(space(kind).boxes());
        if (index < 0 || index >= boxes.size()) {
            return null;
        }
        boxes.remove(index);
        return withSpaceSet(kind, VolumeSet.of(boxes));
    }

    /** These declarations with the marker added, or replacing the marker of the same name in its place. */
    public Declarations withMarker(Marker marker) {
        List<Marker> list = new ArrayList<>(markers);
        int at = markerIndex(marker.name());
        if (at >= 0) {
            list.set(at, marker);
        } else {
            list.add(marker);
        }
        return new Declarations(groundLevel, structureSpace, list, access, clear, preserve, terrainChange);
    }

    /** These declarations without the marker of that name, or null when there is none. */
    @Nullable
    public Declarations withoutMarker(String name) {
        int at = markerIndex(name);
        if (at < 0) {
            return null;
        }
        List<Marker> list = new ArrayList<>(markers);
        list.remove(at);
        return new Declarations(groundLevel, structureSpace, list, access, clear, preserve, terrainChange);
    }

    /** Whether a marker of that name is declared. */
    public boolean hasMarker(String name) {
        return markerIndex(name) >= 0;
    }

    private int markerIndex(String name) {
        for (int i = 0; i < markers.size(); i++) {
            if (markers.get(i).name().equals(name)) {
                return i;
            }
        }
        return -1;
    }

    /** These declarations with one more access volume, listed last. */
    public Declarations withAccess(AccessVolume volume) {
        List<AccessVolume> list = new ArrayList<>(access);
        list.add(volume);
        return new Declarations(groundLevel, structureSpace, markers, list, clear, preserve, terrainChange);
    }

    /** These declarations without the access volume at that position in the list (from 0), or null when there is none. */
    @Nullable
    public Declarations withoutAccess(int index) {
        if (index < 0 || index >= access.size()) {
            return null;
        }
        List<AccessVolume> list = new ArrayList<>(access);
        list.remove(index);
        return new Declarations(groundLevel, structureSpace, markers, list, clear, preserve, terrainChange);
    }

    public Declarations withGroundLevel(int level) {
        return new Declarations(level, structureSpace, markers, access, clear, preserve, terrainChange);
    }
}
