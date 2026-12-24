package com.mahghuuuls.structureabstractions.ledger;

/**
 * The settings of its type that a placement with free space below it was approved with, in the sky
 * or under a ceiling, and that its parts are checked against: its range of heights, and the free
 * blocks between its lowest layer and what lies below. Immutable.
 */
public final class AirSettings {

    private final int minY;
    private final int maxY;
    private final int freeDistance;

    public AirSettings(int minY, int maxY, int freeDistance) {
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
