package com.mahghuuuls.structureabstractions.generation;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

import com.mahghuuuls.structureabstractions.definition.TemplateBlock;
import com.mahghuuuls.structureabstractions.definition.TemplateView;
import com.mahghuuuls.structureabstractions.geometry.Box;
import com.mahghuuuls.structureabstractions.geometry.VolumeSet;

/**
 * The foundation the planner worked out for one placement: for each column that stands above the
 * ground, the world positions between the ground and the column's lowest template block, with
 * that block. The planner adds the boxes to the placement's terrain-change space; the builder
 * fills them. Immutable.
 */
final class Foundation {

    /** One filled stretch of a column, in world positions. */
    static final class Fill {
        final Box box;
        final TemplateBlock bottom;

        Fill(Box box, TemplateBlock bottom) {
            this.box = box;
            this.bottom = bottom;
        }
    }

    static final Foundation NONE = new Foundation(Collections.<Fill>emptyList());

    private final List<Fill> fills;
    private final int deepest;

    Foundation(List<Fill> fills) {
        this(fills, 0);
    }

    /**
     * @param deepest the largest distance from a floor column's lowest template block down to the
     *                ground under it, minus one: the deepest gap the foundation fills, also where
     *                a preserve space keeps part of it open
     */
    Foundation(List<Fill> fills, int deepest) {
        this.fills = Collections.unmodifiableList(new ArrayList<>(fills));
        this.deepest = deepest;
    }

    List<Fill> fills() {
        return fills;
    }

    /** The deepest gap under a floor column, in blocks; 0 when every column stands on the ground. */
    int deepest() {
        return deepest;
    }

    /**
     * The foundation of a recorded placement, rebuilt from the foundation boxes saved with it: each
     * cell is filled with the block of the floor column above it, as the planner made it.
     *
     * @param columns only the part in the columns of this box, in world positions
     */
    static Foundation fromRecord(VolumeSet recordedFoundation, TemplateView view, int anchorX, int anchorZ, Box columns) {
        java.util.Map<Long, TemplateBlock> bottoms = new java.util.HashMap<>();
        for (com.mahghuuuls.structureabstractions.definition.FloorColumn c : view.floorColumns()) {
            int x = anchorX + c.x();
            int z = anchorZ + c.z();
            if (x >= columns.minX() && x <= columns.maxX() && z >= columns.minZ() && z <= columns.maxZ()) {
                bottoms.put(column(x, z), c.bottom());
            }
        }
        // Each column's cells, lowest first, so stretches of consecutive cells become one fill.
        java.util.Map<Long, java.util.TreeSet<Integer>> cells = new java.util.LinkedHashMap<>();
        for (Box recorded : recordedFoundation.boxes()) {
            Box b = recorded.withinColumns(columns);
            if (b == null) {
                continue;
            }
            for (int x = b.minX(); x <= b.maxX(); x++) {
                for (int z = b.minZ(); z <= b.maxZ(); z++) {
                    for (int y = b.minY(); y <= b.maxY(); y++) {
                        if (bottoms.containsKey(column(x, z))) {
                            cells.computeIfAbsent(column(x, z), k -> new java.util.TreeSet<>()).add(y);
                        }
                    }
                }
            }
        }
        List<Fill> fills = new ArrayList<>();
        for (java.util.Map.Entry<Long, java.util.TreeSet<Integer>> e : cells.entrySet()) {
            int x = (int) (e.getKey() >> 32);
            int z = (int) (long) e.getKey();
            Integer start = null;
            Integer last = null;
            for (int y : e.getValue()) {
                if (start != null && y != last + 1) {
                    fills.add(new Fill(Box.between(x, start, z, x, last, z), bottoms.get(e.getKey())));
                    start = null;
                }
                if (start == null) {
                    start = y;
                }
                last = y;
            }
            fills.add(new Fill(Box.between(x, start, z, x, last, z), bottoms.get(e.getKey())));
        }
        return fills.isEmpty() ? NONE : new Foundation(fills);
    }

    private static long column(int x, int z) {
        return ((long) x << 32) | (z & 0xFFFFFFFFL);
    }

    /**
     * Every filled position, as boxes. Stretches of neighbouring columns along Z with the same
     * heights share one box, so the saved record stays small.
     */
    VolumeSet volume() {
        List<Box> sorted = new ArrayList<>(fills.size());
        for (Fill f : fills) {
            sorted.add(f.box);
        }
        return merged(sorted);
    }

    /** Boxes of one column each as a volume; neighbours along Z with the same heights share one box. */
    static VolumeSet merged(List<Box> sorted) {
        sorted.sort(Comparator.comparingInt(Box::minX).thenComparingInt(Box::minY).thenComparingInt(Box::maxY).thenComparingInt(Box::minZ));
        List<Box> merged = new ArrayList<>();
        for (Box b : sorted) {
            int last = merged.size() - 1;
            Box prev = last >= 0 ? merged.get(last) : null;
            if (prev != null && prev.minX() == b.minX() && prev.minY() == b.minY() && prev.maxY() == b.maxY() && prev.maxZ() + 1 == b.minZ()) {
                merged.set(last, prev.union(b));
            } else {
                merged.add(b);
            }
        }
        return VolumeSet.of(merged);
    }
}
