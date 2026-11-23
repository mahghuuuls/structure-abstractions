package com.mahghuuuls.structureabstractions.generation;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

import com.mahghuuuls.structureabstractions.definition.TemplateBlock;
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

    Foundation(List<Fill> fills) {
        this.fills = Collections.unmodifiableList(new ArrayList<>(fills));
    }

    List<Fill> fills() {
        return fills;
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
