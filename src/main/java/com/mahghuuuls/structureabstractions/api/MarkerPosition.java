package com.mahghuuuls.structureabstractions.api;

import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;

/**
 * A marker's name, where it is and which way it faces: in the world for a {@link PlacementAnswer},
 * in the template for {@link StructureAbstractionsApi#templateMarkers}. Immutable.
 */
public final class MarkerPosition {

    private final String name;
    private final BlockPos pos;
    private final EnumFacing facing;

    public MarkerPosition(String name, BlockPos pos, EnumFacing facing) {
        this.name = name;
        this.pos = pos.toImmutable();
        this.facing = facing;
    }

    /** The marker's name as declared in the template. */
    public String name() {
        return name;
    }

    public BlockPos pos() {
        return pos;
    }

    /** Horizontal facing. */
    public EnumFacing facing() {
        return facing;
    }

    @Override
    public String toString() {
        return name + " at " + pos.getX() + " " + pos.getY() + " " + pos.getZ() + " facing " + facing.getName();
    }
}
