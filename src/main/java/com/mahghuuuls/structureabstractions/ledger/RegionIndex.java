package com.mahghuuuls.structureabstractions.ledger;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.mahghuuuls.structureabstractions.geometry.Box;

/**
 * Finds the entries near an area without looking at every entry: each entry is filed under the
 * 512 by 512 block regions its bounds touch, at any height. A search returns every entry filed
 * under a region the area touches, in the order they were added; the caller still checks each.
 */
final class RegionIndex<T> {

    private static final int REGION_SHIFT = 9; // 512 by 512 block regions

    private final Map<Long, List<T>> regions = new HashMap<>();

    void add(T entry, Box bounds) {
        for (long key : keys(bounds)) {
            regions.computeIfAbsent(key, k -> new ArrayList<>()).add(entry);
        }
    }

    /** Takes the entry out of every region the same bounds filed it under. */
    void remove(T entry, Box bounds) {
        for (long key : keys(bounds)) {
            List<T> list = regions.get(key);
            if (list != null) {
                list.removeIf(e -> e == entry);
            }
        }
    }

    Collection<T> near(Box area) {
        Set<T> result = new LinkedHashSet<>();
        for (long key : keys(area)) {
            List<T> list = regions.get(key);
            if (list != null) {
                result.addAll(list);
            }
        }
        return result;
    }

    /** The box grown by the given number of columns on every horizontal side. */
    static Box widen(Box b, int columns) {
        return Box.between(b.minX() - columns, b.minY(), b.minZ() - columns, b.maxX() + columns, b.maxY(), b.maxZ() + columns);
    }

    private static List<Long> keys(Box box) {
        List<Long> keys = new ArrayList<>();
        for (int rx = box.minX() >> REGION_SHIFT; rx <= box.maxX() >> REGION_SHIFT; rx++) {
            for (int rz = box.minZ() >> REGION_SHIFT; rz <= box.maxZ() >> REGION_SHIFT; rz++) {
                keys.add(((long) rx << 32) ^ (rz & 0xFFFFFFFFL));
            }
        }
        return keys;
    }
}
