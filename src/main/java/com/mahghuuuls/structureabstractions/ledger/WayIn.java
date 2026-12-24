package com.mahghuuuls.structureabstractions.ledger;

import java.util.Locale;

import javax.annotation.Nullable;

import net.minecraft.block.state.IBlockState;
import net.minecraft.util.EnumFacing;

/**
 * The way that leads into a placement from outside: where it comes from, the door of the template
 * it starts at and the direction it runs in from there. Which cells were dug for it, step by step
 * from the door on, is in the placement's {@link SiteWork}. Immutable.
 */
public final class WayIn {

    /** What a way leads to. */
    public enum Kind {
        /** An open space below the land. */
        CAVE,
        /** The open air above the land. */
        SURFACE
    }

    private final Kind kind;
    private final String door;
    private final EnumFacing direction;
    @Nullable
    private final IBlockState lining;

    /**
     * @param direction the horizontal direction from the door outward
     * @param lining    the block of its floor, walls and roof, or null to leave the rock as it is
     */
    public WayIn(Kind kind, String door, EnumFacing direction, @Nullable IBlockState lining) {
        this.kind = kind;
        this.door = door;
        this.direction = direction;
        this.lining = lining;
    }

    public Kind kind() {
        return kind;
    }

    /** The name of the door it starts at. */
    public String door() {
        return door;
    }

    public EnumFacing direction() {
        return direction;
    }

    @Nullable
    public IBlockState lining() {
        return lining;
    }

    @Override
    public String toString() {
        return kind.name().toLowerCase(Locale.ROOT) + " path from door " + door + " to the " + direction.getName();
    }
}
