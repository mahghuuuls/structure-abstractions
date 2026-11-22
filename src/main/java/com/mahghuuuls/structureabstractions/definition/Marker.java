package com.mahghuuuls.structureabstractions.definition;

/**
 * A named position and horizontal facing: in template positions as declared, or turned and
 * relative to the anchor in a {@link TemplateView}. Immutable.
 */
public final class Marker {

    private final String name;
    private final int x;
    private final int y;
    private final int z;
    private final int facingIndex;

    /**
     * @param facingIndex horizontal facing in Minecraft's order: south 0, west 1, north 2, east 3
     */
    public Marker(String name, int x, int y, int z, int facingIndex) {
        this.name = name;
        this.x = x;
        this.y = y;
        this.z = z;
        this.facingIndex = facingIndex;
    }

    public String name() {
        return name;
    }

    public int x() {
        return x;
    }

    public int y() {
        return y;
    }

    public int z() {
        return z;
    }

    public int facingIndex() {
        return facingIndex;
    }
}
