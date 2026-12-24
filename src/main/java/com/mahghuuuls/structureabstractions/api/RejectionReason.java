package com.mahghuuuls.structureabstractions.api;

import java.util.Locale;

/**
 * Why a candidate or a request was not placed. Each rejected candidate has exactly one primary reason: the
 * first check it failed.
 */
public enum RejectionReason {
    /** A biome filter failed. */
    BIOME,
    /** The dimension is not allowed for this structure type. */
    DIMENSION,
    /** The ground is too uneven or would need a foundation, clearing or excavation beyond the limits. */
    TERRAIN,
    /** The footprint touches water or lava that the type does not allow. */
    LIQUID,
    /**
     * No height of an underground type's range has its structure space, shell and cover in solid
     * ground: a cave, a ravine, air or a block that can fall is in the way.
     */
    CAVE,
    /**
     * An underground type that asks for a way in fits the rock at some height, but no way of a kind it
     * allows leads from one of its doors to a cave or to the surface there without water, lava or
     * something built in its course.
     */
    NO_WAY_IN,
    /** The rooms of a type with random rooms could not be arranged for this spot. */
    NO_LAYOUT,
    /** Part of the placement would lie in terrain generated before the library was active. */
    OLD_TERRAIN,
    /** Only for a request: part of the placement would lie in land that a player has seen. */
    VISITED,
    /** A vanilla structure is in the way or too close. */
    VANILLA,
    /** Only for a sky structure of world generation: too near the world spawn point, or the game has not chosen that point yet. */
    SPAWN,
    /** Only for a request: a block with saved data of its own, such as a chest or a spawner, stands where the placement would change blocks. */
    OCCUPIED,
    /** A recorded structure of a supported mod is in the way or too close. */
    EXTERNAL,
    /** Another placement already reserved the space. */
    RESERVED,
    /** Another placement is closer than the required spacing. */
    SPACING,
    /** The placement would block or undermine another placement's entrance. */
    ACCESS,
    /**
     * Only for a request: building it writes more blocks than one step may, which would stop the
     * server for too long; see {@link TypeStatus#tooBigForRequest()}.
     */
    TOO_BIG,
    /** The type's occurrence limit is reached. */
    LIMIT,
    /**
     * The candidate could not be checked: its template does not fit a population area, or a check
     * failed unexpectedly.
     */
    INVALID;

    /** Lower-case name used in logs and command output, such as {@code old terrain}. */
    public String displayName() {
        return name().toLowerCase(Locale.ROOT).replace('_', ' ');
    }
}
