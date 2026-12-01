package com.mahghuuuls.structureabstractions.ledger;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

import net.minecraft.util.ResourceLocation;

/**
 * The candidates of one dimension already decided, approved or rejected, so none is decided
 * twice whatever order players explore in. A candidate is named by its structure type and the
 * chunk whose seeded choices made it. Kept per type and region of 32 by 32 chunks as a set of
 * 1024 bits. Only the ledger changes it.
 */
public final class DecidedAnchors {

    /** Chunks per region side. */
    static final int REGION_CHUNKS = 32;
    /** Ints in one region's bit set. */
    static final int REGION_INTS = REGION_CHUNKS * REGION_CHUNKS / 32;

    /** One region of one type. Immutable. */
    static final class Key {
        final ResourceLocation type;
        final int regionX;
        final int regionZ;

        Key(ResourceLocation type, int regionX, int regionZ) {
            this.type = type;
            this.regionX = regionX;
            this.regionZ = regionZ;
        }

        @Override
        public boolean equals(Object o) {
            if (!(o instanceof Key)) {
                return false;
            }
            Key k = (Key) o;
            return regionX == k.regionX && regionZ == k.regionZ && type.equals(k.type);
        }

        @Override
        public int hashCode() {
            return Objects.hash(type, regionX, regionZ);
        }
    }

    private final Map<Key, int[]> regions = new LinkedHashMap<>();

    /** True when the type's candidate of that chunk was decided. */
    public boolean decided(ResourceLocation type, int chunkX, int chunkZ) {
        int[] bits = regions.get(key(type, chunkX, chunkZ));
        if (bits == null) {
            return false;
        }
        int i = index(chunkX, chunkZ);
        return (bits[i >>> 5] & (1 << (i & 31))) != 0;
    }

    /** Records the type's candidate of that chunk as decided; false when it was decided before. */
    boolean mark(ResourceLocation type, int chunkX, int chunkZ) {
        int[] bits = regions.computeIfAbsent(key(type, chunkX, chunkZ), k -> new int[REGION_INTS]);
        int i = index(chunkX, chunkZ);
        int mask = 1 << (i & 31);
        if ((bits[i >>> 5] & mask) != 0) {
            return false;
        }
        bits[i >>> 5] |= mask;
        return true;
    }

    /** Every region with at least one decided candidate, for saving; the arrays are not copied. */
    Map<Key, int[]> regions() {
        return Collections.unmodifiableMap(regions);
    }

    /** Adds a region read from saved data. */
    void restore(Key key, int[] bits) {
        if (bits.length != REGION_INTS) {
            throw new IllegalArgumentException("a region of decided candidates has " + bits.length + " ints, not " + REGION_INTS);
        }
        regions.put(key, bits.clone());
    }

    /** How many candidates were decided, over every type and region. */
    public int count() {
        int n = 0;
        for (int[] bits : regions.values()) {
            for (int b : bits) {
                n += Integer.bitCount(b);
            }
        }
        return n;
    }

    private static Key key(ResourceLocation type, int chunkX, int chunkZ) {
        return new Key(type, Math.floorDiv(chunkX, REGION_CHUNKS), Math.floorDiv(chunkZ, REGION_CHUNKS));
    }

    private static int index(int chunkX, int chunkZ) {
        return Math.floorMod(chunkX, REGION_CHUNKS) * REGION_CHUNKS + Math.floorMod(chunkZ, REGION_CHUNKS);
    }
}
