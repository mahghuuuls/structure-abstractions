package com.mahghuuuls.structureabstractions.geometry;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * A union of boxes, such as a structure space made of several rooms or an access route made of a
 * door and a staircase. Boxes may overlap. Immutable.
 */
public final class VolumeSet {

    private static final VolumeSet EMPTY = new VolumeSet(Collections.<Box>emptyList());

    private final List<Box> boxes;

    private VolumeSet(List<Box> boxes) {
        this.boxes = boxes;
    }

    public static VolumeSet empty() {
        return EMPTY;
    }

    public static VolumeSet of(Box... boxes) {
        return of(Arrays.asList(boxes));
    }

    public static VolumeSet of(List<Box> boxes) {
        if (boxes.isEmpty()) {
            return EMPTY;
        }
        for (Box box : boxes) {
            if (box == null) {
                throw new IllegalArgumentException("a volume set cannot hold a null box");
            }
        }
        return new VolumeSet(Collections.unmodifiableList(new ArrayList<>(boxes)));
    }

    public boolean isEmpty() {
        return boxes.isEmpty();
    }

    public List<Box> boxes() {
        return boxes;
    }

    /** The smallest box around every box in the set. Not defined for an empty set. */
    public Box bounds() {
        if (boxes.isEmpty()) {
            throw new IllegalStateException("an empty volume set has no bounds");
        }
        Box result = boxes.get(0);
        for (int i = 1; i < boxes.size(); i++) {
            result = result.union(boxes.get(i));
        }
        return result;
    }

    /** True when any box of the set holds the position. */
    public boolean contains(int x, int y, int z) {
        for (Box box : boxes) {
            if (box.contains(x, y, z)) {
                return true;
            }
        }
        return false;
    }

    public boolean intersects(Box other) {
        for (Box box : boxes) {
            if (box.intersects(other)) {
                return true;
            }
        }
        return false;
    }

    public boolean intersects(VolumeSet other) {
        for (Box box : other.boxes) {
            if (intersects(box)) {
                return true;
            }
        }
        return false;
    }

    /**
     * The smallest horizontal gap between any box of this set and any box of the other set, as
     * defined by {@link Box#horizontalGap(Box)}. Not defined when either set is empty.
     */
    public int horizontalGap(VolumeSet other) {
        if (boxes.isEmpty() || other.boxes.isEmpty()) {
            throw new IllegalStateException("the gap to or from an empty volume set is not defined");
        }
        int smallest = Integer.MAX_VALUE;
        for (Box a : boxes) {
            for (Box b : other.boxes) {
                smallest = Math.min(smallest, a.horizontalGap(b));
            }
        }
        return smallest;
    }

    public VolumeSet union(VolumeSet other) {
        if (other.isEmpty()) {
            return this;
        }
        if (isEmpty()) {
            return other;
        }
        List<Box> all = new ArrayList<>(boxes);
        all.addAll(other.boxes);
        return new VolumeSet(Collections.unmodifiableList(all));
    }

    /** True when any box of this set stands over a column of any box of the other, at any heights. */
    public boolean sharesColumnsWith(VolumeSet other) {
        for (Box a : boxes) {
            for (Box b : other.boxes) {
                if (a.sharesColumnsWith(b)) {
                    return true;
                }
            }
        }
        return false;
    }

    /** The same boxes moved by the given amounts. */
    public VolumeSet offset(int dx, int dy, int dz) {
        if (isEmpty() || (dx == 0 && dy == 0 && dz == 0)) {
            return this;
        }
        List<Box> moved = new ArrayList<>(boxes.size());
        for (Box b : boxes) {
            moved.add(b.offset(dx, dy, dz));
        }
        return new VolumeSet(Collections.unmodifiableList(moved));
    }

    /** Equal when both sets hold the same boxes in the same order. */
    @Override
    public boolean equals(Object o) {
        return o instanceof VolumeSet && boxes.equals(((VolumeSet) o).boxes);
    }

    @Override
    public int hashCode() {
        return boxes.hashCode();
    }

    @Override
    public String toString() {
        return boxes.toString();
    }
}
