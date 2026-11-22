package com.mahghuuuls.structureabstractions.api;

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

    public MarkerContext(World world, BlockPos pos, EnumFacing facing, String marker, ResourceLocation structureType, long placementId) {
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
}
