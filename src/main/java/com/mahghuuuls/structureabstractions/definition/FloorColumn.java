package com.mahghuuuls.structureabstractions.definition;

/**
 * A template column that stands on the ground: its lowest non-air block lies at or below the
 * template's ground layer. A foundation may fill the gap between that block and the ground.
 * Positions are turned and relative to the anchor, as in {@link TemplateView}. Immutable.
 */
public final class FloorColumn {

    private final int x;
    private final int z;
    private final int bottomY;
    private final TemplateBlock bottom;

    FloorColumn(int x, int z, int bottomY, TemplateBlock bottom) {
        this.x = x;
        this.z = z;
        this.bottomY = bottomY;
        this.bottom = bottom;
    }

    public int x() {
        return x;
    }

    public int z() {
        return z;
    }

    /** Height of the column's lowest non-air block, relative to the anchor. */
    public int bottomY() {
        return bottomY;
    }

    /** The column's lowest non-air block, not turned. */
    public TemplateBlock bottom() {
        return bottom;
    }
}
