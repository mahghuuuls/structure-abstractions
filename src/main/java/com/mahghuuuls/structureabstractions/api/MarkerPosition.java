package com.mahghuuuls.structureabstractions.api;

import javax.annotation.Nullable;

import net.minecraft.util.EnumFacing;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.BlockPos;

/**
 * A marker's name, where it is and which way it faces: in the world for a {@link PlacementAnswer},
 * in the template for {@link StructureAbstractionsApi#templateMarkers}. Immutable.
 */
public final class MarkerPosition {

    private final String name;
    private final BlockPos pos;
    private final EnumFacing facing;
    @Nullable
    private final ResourceLocation piece;
    private final int copy;

    public MarkerPosition(String name, BlockPos pos, EnumFacing facing) {
        this(name, pos, facing, null, 0);
    }

    /** Made by the library. */
    public MarkerPosition(String name, BlockPos pos, EnumFacing facing, @Nullable ResourceLocation piece, int copy) {
        this.piece = piece;
        this.copy = copy;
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

    /** The template that declares the marker, as {@link MarkerContext#piece()}. */
    @Nullable
    public ResourceLocation piece() {
        return piece;
    }

    /** Which of the structure's pieces with that template it is, from 0, as {@link MarkerContext#copy()}. */
    public int copy() {
        return copy;
    }

    @Override
    public String toString() {
        return name + " at " + pos.getX() + " " + pos.getY() + " " + pos.getZ() + " facing " + facing.getName();
    }
}
