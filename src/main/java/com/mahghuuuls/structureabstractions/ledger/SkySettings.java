package com.mahghuuuls.structureabstractions.ledger;

/**
 * The settings of its type that a sky placement was approved with, and that its parts are checked
 * against: the range of heights for the lowest layer of its template, and the free blocks between
 * that layer and the highest ground or liquid below. Immutable.
 */
public final class SkySettings {

    private final int minY;
    private final int maxY;
    private final int freeDistance;

    public SkySettings(int minY, int maxY, int freeDistance) {
        this.minY = minY;
        this.maxY = maxY;
        this.freeDistance = freeDistance;
    }

    public int minY() {
        return minY;
    }

    public int maxY() {
        return maxY;
    }

    public int freeDistance() {
        return freeDistance;
    }

    @Override
    public String toString() {
        return "lowest layer y " + minY + " to " + maxY + ", free distance " + freeDistance;
    }
}
