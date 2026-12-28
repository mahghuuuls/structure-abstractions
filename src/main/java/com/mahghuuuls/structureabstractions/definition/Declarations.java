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
 * routes, spaces to clear or preserve, extra terrain-change space, the structure space, the
 * template layer that sits on the ground surface, doors that can be opened, and places where
 * creatures arrive. Read from the template's sidecar file. Immutable.
 */
public final class Declarations {

    private final int groundLevel;
    private final VolumeSet structureSpace;
    private final List<Marker> markers;
    private final List<AccessVolume> access;
    private final VolumeSet clear;
    private final VolumeSet preserve;
    private final VolumeSet terrainChange;
    private final List<Door> doors;
    private final List<CreaturePlace> creatures;
    /** The side that faces the water or the open air, as a horizontal facing index, or {@link #NO_FRONT}. */
    private final int front;

    /** The front of a template without a marked one. */
    public static final int NO_FRONT = -1;

    /**
     * @param groundLevel    template layer placed at the ground surface block
     * @param structureSpace declared structure space, or an empty set for the whole template
     */
    public Declarations(int groundLevel, VolumeSet structureSpace, List<Marker> markers, List<AccessVolume> access,
                        VolumeSet clear, VolumeSet preserve, VolumeSet terrainChange) {
        this(groundLevel, structureSpace, markers, access, clear, preserve, terrainChange, Collections.<Door>emptyList(), NO_FRONT, Collections.<CreaturePlace>emptyList());
    }

    private Declarations(int groundLevel, VolumeSet structureSpace, List<Marker> markers, List<AccessVolume> access,
                         VolumeSet clear, VolumeSet preserve, VolumeSet terrainChange, List<Door> doors, int front, List<CreaturePlace> creatures) {
        this.groundLevel = groundLevel;
        this.structureSpace = structureSpace;
        this.markers = Collections.unmodifiableList(markers);
        this.access = Collections.unmodifiableList(access);
        this.clear = clear;
        this.preserve = preserve;
        this.terrainChange = terrainChange;
        this.doors = Collections.unmodifiableList(doors);
        this.front = front;
        this.creatures = Collections.unmodifiableList(creatures);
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

    /** The doors, in the order of the file. */
    public List<Door> doors() {
        return doors;
    }

    /** The door of that name, or null. */
    @Nullable
    public Door door(String name) {
        for (Door d : doors) {
            if (d.name().equals(name)) {
                return d;
            }
        }
        return null;
    }

    /** These declarations with exactly these doors. */
    public Declarations withDoors(List<Door> all) {
        return new Declarations(groundLevel, structureSpace, markers, access, clear, preserve, terrainChange, new ArrayList<>(all), front, creatures);
    }

    /** These declarations with the door added, or replacing the door of the same name in its place. */
    public Declarations withDoor(Door door) {
        List<Door> list = new ArrayList<>(doors);
        Door old = door(door.name());
        if (old == null) {
            list.add(door);
        } else {
            list.set(list.indexOf(old), door);
        }
        return withDoors(list);
    }

    /** These declarations without the door of that name, or null when there is none. */
    @Nullable
    public Declarations withoutDoor(String name) {
        Door old = door(name);
        if (old == null) {
            return null;
        }
        List<Door> list = new ArrayList<>(doors);
        list.remove(old);
        return withDoors(list);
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
                kind == Space.CLEAR ? set : clear, kind == Space.PRESERVE ? set : preserve, kind == Space.TERRAIN_CHANGE ? set : terrainChange, doors, front, creatures);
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
        return new Declarations(groundLevel, structureSpace, list, access, clear, preserve, terrainChange, doors, front, creatures);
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
        return new Declarations(groundLevel, structureSpace, list, access, clear, preserve, terrainChange, doors, front, creatures);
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
        return new Declarations(groundLevel, structureSpace, markers, list, clear, preserve, terrainChange, doors, front, creatures);
    }

    /** These declarations without the access volume at that position in the list (from 0), or null when there is none. */
    @Nullable
    public Declarations withoutAccess(int index) {
        if (index < 0 || index >= access.size()) {
            return null;
        }
        List<AccessVolume> list = new ArrayList<>(access);
        list.remove(index);
        return new Declarations(groundLevel, structureSpace, markers, list, clear, preserve, terrainChange, doors, front, creatures);
    }

    public Declarations withGroundLevel(int level) {
        return new Declarations(level, structureSpace, markers, access, clear, preserve, terrainChange, doors, front, creatures);
    }

    /** The side marked as the front, in Minecraft's order of facings (south 0, west 1, north 2, east 3), or {@link #NO_FRONT}. */
    public int front() {
        return front;
    }

    /** These declarations with that side as the front, or with none for {@link #NO_FRONT}. */
    public Declarations withFront(int side) {
        return new Declarations(groundLevel, structureSpace, markers, access, clear, preserve, terrainChange, doors, side, creatures);
    }

    /** The places where creatures arrive, in the order of the file. They are no part of {@link Template#identity()}. */
    public List<CreaturePlace> creatures() {
        return creatures;
    }

    /** With one more creature place; it takes the spot in the list of an earlier one of its name. */
    public Declarations withCreature(CreaturePlace place) {
        List<CreaturePlace> all = new ArrayList<>(creatures);
        int before = indexOfCreature(place.name());
        if (before < 0) {
            all.add(place);
        } else {
            all.set(before, place);
        }
        return withCreatures(all);
    }

    /** Without the creature place of this name, or null when there is none. */
    @Nullable
    public Declarations withoutCreature(String name) {
        int at = indexOfCreature(name);
        if (at < 0) {
            return null;
        }
        List<CreaturePlace> all = new ArrayList<>(creatures);
        all.remove(at);
        return withCreatures(all);
    }

    public boolean hasCreature(String name) {
        return indexOfCreature(name) >= 0;
    }

    private int indexOfCreature(String name) {
        for (int i = 0; i < creatures.size(); i++) {
            if (creatures.get(i).name().equals(name)) {
                return i;
            }
        }
        return -1;
    }

    /** These declarations with exactly these creature places. */
    public Declarations withCreatures(List<CreaturePlace> all) {
        return new Declarations(groundLevel, structureSpace, markers, access, clear, preserve, terrainChange, doors, front, new ArrayList<>(all));
    }
}
