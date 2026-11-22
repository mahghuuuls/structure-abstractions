package com.mahghuuuls.structureabstractions.definition;

import com.mahghuuuls.structureabstractions.geometry.Box;
import com.mahghuuuls.structureabstractions.geometry.VolumeSet;

/**
 * An entrance route: the space a player walks through, which generation must keep free, and the
 * blocks the player walks on, which generation must not remove. In template positions. Immutable.
 */
public final class AccessVolume {

    private final Box route;
    private final VolumeSet support;

    public AccessVolume(Box route, VolumeSet support) {
        this.route = route;
        this.support = support;
    }

    public Box route() {
        return route;
    }

    public VolumeSet support() {
        return support;
    }
}
