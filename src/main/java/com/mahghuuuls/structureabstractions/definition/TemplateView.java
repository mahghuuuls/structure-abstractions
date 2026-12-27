package com.mahghuuuls.structureabstractions.definition;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import com.mahghuuuls.structureabstractions.geometry.Box;
import com.mahghuuuls.structureabstractions.geometry.Rotation;
import com.mahghuuuls.structureabstractions.geometry.TemplateTransform;
import com.mahghuuuls.structureabstractions.geometry.VolumeSet;

/**
 * A template turned by one rotation, with every declared space, entrance and marker already
 * turned, relative to an anchor at the world origin. {@link Template} makes the four views once
 * when it is loaded; planner, builder and commands move them to an anchor with plain offsets, so
 * the rotation is worked out once per template. All turning goes through {@link TemplateTransform}.
 * Immutable.
 */
public final class TemplateView {

    private final Box whole;
    private final Box extent;
    private final VolumeSet structureSpace;
    private final VolumeSet terrainChangeSpace;
    private final VolumeSet clear;
    private final VolumeSet preserve;
    private final List<Box> accessRoutes;
    private final VolumeSet accessSupport;
    private final List<Marker> markers;
    private final List<Door> doors;
    private final List<CreaturePlace> creatures;
    private final int front;
    private final List<FloorColumn> floorColumns;
    private final List<HighestColumn> highestLayer;

    TemplateView(Template template, Rotation rotation) {
        TemplateTransform t = TemplateTransform.atOrigin(template.sizeX(), template.sizeY(), template.sizeZ(), rotation);
        Declarations d = template.declarations();
        this.whole = t.toWorld(Box.ofSize(0, 0, 0, template.sizeX(), template.sizeY(), template.sizeZ()));
        this.extent = t.toWorld(template.extent());
        this.structureSpace = t.toWorld(template.structureSpace());
        this.terrainChangeSpace = t.toWorld(template.terrainChangeSpace());
        this.clear = t.toWorld(d.clear());
        this.preserve = t.toWorld(d.preserve());
        List<Box> routes = new ArrayList<>();
        VolumeSet support = VolumeSet.empty();
        for (AccessVolume a : d.access()) {
            routes.add(t.toWorld(a.route()));
            support = support.union(t.toWorld(a.support()));
        }
        this.accessRoutes = Collections.unmodifiableList(routes);
        this.accessSupport = support;
        List<Marker> turned = new ArrayList<>();
        for (Marker m : d.markers()) {
            turned.add(new Marker(m.name(), t.worldX(m.x(), m.z()), t.worldY(m.y()), t.worldZ(m.x(), m.z()), t.facing(m.facingIndex())));
        }
        this.markers = Collections.unmodifiableList(turned);
        List<Door> turnedDoors = new ArrayList<>();
        for (Door door : d.doors()) {
            turnedDoors.add(door.moved(door.name(), t));
        }
        this.doors = Collections.unmodifiableList(turnedDoors);
        List<CreaturePlace> turnedCreatures = new ArrayList<>();
        for (CreaturePlace p : d.creatures()) {
            turnedCreatures.add(p.moved(p.name(), t));
        }
        this.creatures = Collections.unmodifiableList(turnedCreatures);
        this.front = d.front() == Declarations.NO_FRONT ? Declarations.NO_FRONT : t.facing(d.front());
        List<FloorColumn> floor = new ArrayList<>();
        for (TemplateBlock b : template.lowestBlocks()) {
            if (b.y() <= d.groundLevel()) {
                floor.add(new FloorColumn(t.worldX(b.x(), b.z()), t.worldZ(b.x(), b.z()), t.worldY(b.y()), b));
            }
        }
        this.floorColumns = Collections.unmodifiableList(floor);
        List<HighestColumn> highest = new ArrayList<>();
        for (TemplateBlock b : template.highestLayer()) {
            highest.add(new HighestColumn(t.worldX(b.x(), b.z()), t.worldZ(b.x(), b.z()), b));
        }
        this.highestLayer = Collections.unmodifiableList(highest);
    }

    /**
     * The template's columns that stand on the ground, turned, relative to the anchor: those whose
     * lowest non-air block lies at or below the ground layer. Columns whose lowest block is higher
     * are overhangs and get no foundation.
     */
    public List<FloorColumn> floorColumns() {
        return floorColumns;
    }

    /** A column with a block other than air in the highest layer that has one, turned, relative to the anchor. */
    public static final class HighestColumn {
        public final int x;
        public final int z;
        /** That block, not turned. */
        public final TemplateBlock block;

        private HighestColumn(int x, int z, TemplateBlock block) {
            this.x = x;
            this.z = z;
            this.block = block;
        }
    }

    /** The creature places, turned, relative to the anchor. */
    public List<CreaturePlace> creatures() {
        return creatures;
    }

    /** Every column with a block in the highest layer that has one. */
    public List<HighestColumn> highestLayer() {
        return highestLayer;
    }

    /** The side the marked front faces after the turn, as a horizontal facing index, or {@link Declarations#NO_FRONT}. */
    public int front() {
        return front;
    }

    /** The third of the extent's columns that lies at the marked front, rounded down but at least one column deep, relative to the anchor. */
    public Box frontThird() {
        return atSide(front, third(front));
    }

    /** As {@link #frontThird}, on the opposite side. */
    public Box backThird() {
        int back = (front + 2) % 4;
        return atSide(back, third(back));
    }

    /** The extent's columns at the marked front, so many deep or as deep as the extent is, relative to the anchor. */
    public Box frontColumns(int deep) {
        return atSide(front, Math.min(deep, depth(front)));
    }

    private int third(int side) {
        return Math.max(1, depth(side) / 3);
    }

    private int depth(int side) {
        return side == 1 || side == 3 ? extent.sizeX() : extent.sizeZ();
    }

    private Box atSide(int side, int deep) {
        if (front == Declarations.NO_FRONT) {
            throw new IllegalStateException("the template has no marked front");
        }
        return Box.between(side == 3 ? extent.maxX() - deep + 1 : extent.minX(), extent.minY(), side == 0 ? extent.maxZ() - deep + 1 : extent.minZ(),
                side == 1 ? extent.minX() + deep - 1 : extent.maxX(), extent.maxY(), side == 2 ? extent.minZ() + deep - 1 : extent.maxZ());
    }

    /** The whole template turned, its empty space included, relative to the anchor. */
    public Box whole() {
        return whole;
    }

    /** The template's extent ({@link Template#extent()}) turned, relative to the anchor. */
    public Box extent() {
        return extent;
    }

    public VolumeSet structureSpace() {
        return structureSpace;
    }

    public VolumeSet terrainChangeSpace() {
        return terrainChangeSpace;
    }

    public VolumeSet clear() {
        return clear;
    }

    public VolumeSet preserve() {
        return preserve;
    }

    /** One box per declared entrance, in declaration order. */
    public List<Box> accessRoutes() {
        return accessRoutes;
    }

    public VolumeSet accessSupport() {
        return accessSupport;
    }

    /** Markers with turned positions (relative to the anchor) and turned facings. */
    public List<Marker> markers() {
        return markers;
    }

    /** The doors turned, relative to the anchor, in the order of the file. */
    public List<Door> doors() {
        return doors;
    }

    /** The markers moved to an anchor. */
    public List<Marker> markersAt(int anchorX, int anchorY, int anchorZ) {
        List<Marker> moved = new ArrayList<>(markers.size());
        for (Marker m : markers) {
            moved.add(new Marker(m.name(), anchorX + m.x(), anchorY + m.y(), anchorZ + m.z(), m.facingIndex()));
        }
        return moved;
    }

    /** The entrance routes moved to an anchor. */
    public List<Box> accessRoutesAt(int anchorX, int anchorY, int anchorZ) {
        List<Box> moved = new ArrayList<>(accessRoutes.size());
        for (Box b : accessRoutes) {
            moved.add(b.offset(anchorX, anchorY, anchorZ));
        }
        return moved;
    }
}
