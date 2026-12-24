package com.mahghuuuls.structureabstractions.api;

import javax.annotation.Nullable;

import net.minecraft.util.EnumFacing;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

/** Where a marker landed in the world. Valid only during the {@link MarkerHandler} call. */
public final class MarkerContext {

    private final World world;
    private final BlockPos pos;
    private final EnumFacing facing;
    private final String marker;
    private final ResourceLocation structureType;
    private final long placementId;
    @Nullable
    private final ResourceLocation piece;
    private final int copy;

    public MarkerContext(World world, BlockPos pos, EnumFacing facing, String marker, ResourceLocation structureType, long placementId) {
        this(world, pos, facing, marker, structureType, placementId, null, 0);
    }

    /** Made by the library. */
    public MarkerContext(World world, BlockPos pos, EnumFacing facing, String marker, ResourceLocation structureType, long placementId,
                         @Nullable ResourceLocation piece, int copy) {
        this.piece = piece;
        this.copy = copy;
        this.world = world;
        this.pos = pos;
        this.facing = facing;
        this.marker = marker;
        this.structureType = structureType;
        this.placementId = placementId;
    }

    public World world() {
        return world;
    }

    /** World position of the marker. */
    public BlockPos pos() {
        return pos;
    }

    /** Horizontal facing of the marker after the placement's rotation. */
    public EnumFacing facing() {
        return facing;
    }

    /** The marker's name as declared in the template. */
    public String marker() {
        return marker;
    }

    public ResourceLocation structureType() {
        return structureType;
    }

    /** Library id of the placement, unique within the save. */
    public long placementId() {
        return placementId;
    }

    /**
     * The template that declares the marker: for a structure made of pieces, such as a bridge, the
     * piece it lies in. Null only in a context that a mod made itself without naming one.
     */
    @Nullable
    public ResourceLocation piece() {
        return piece;
    }

    /**
     * Which of the structure's pieces with that template it is, from 0; 0 for a structure that is not made of pieces.
     * A template in a mod's jar and a pack template of the same name are counted together.
     */
    public int copy() {
        return copy;
    }
}
