package com.mahghuuuls.structureabstractions.ledger;

/**
 * How many placements a structure type may have: at most {@code max}, counted across
 * the whole save or in one dimension. A limit counts every placement of the type that world
 * generation ever approved, whatever its state, so a slot is never freed. Test placements do
 * not count.
 */
public final class OccurrenceLimit {

    public static final OccurrenceLimit UNLIMITED = new OccurrenceLimit(0, true);

    private final int max;
    private final boolean saveWide;

    private OccurrenceLimit(int max, boolean saveWide) {
        this.max = max;
        this.saveWide = saveWide;
    }

    /**
     * @param max      the most placements allowed, or 0 for unlimited
     * @param saveWide true to count across the whole save, false to count in each dimension
     */
    public static OccurrenceLimit of(int max, boolean saveWide) {
        if (max < 0) {
            throw new IllegalArgumentException("an occurrence limit cannot be negative");
        }
        return max == 0 ? UNLIMITED : new OccurrenceLimit(max, saveWide);
    }

    public boolean limited() {
        return max > 0;
    }

    public int max() {
        return max;
    }

    public boolean saveWide() {
        return saveWide;
    }
}
