package com.mahghuuuls.structureabstractions.api;

import net.minecraft.util.ResourceLocation;
import net.minecraft.util.Rotation;
import net.minecraft.util.math.BlockPos;

/** Read-only facts about one placement. */
public interface PlacementView {

    /** Library id of the placement, unique within the save. */
    long id();

    ResourceLocation structureType();

    /** The template it was built from; for a structure made of pieces, that of its first piece. */
    ResourceLocation template();

    int dimension();

    /** World position of the rotated template's minimum corner at template height 0. */
    BlockPos anchor();

    /**
     * World position of the rotated template's maximum corner. With {@link #anchor()} it spans the
     * whole template, its empty space included, both corners included. Foundations and other
     * changes to the ground can lie outside. Saved with the placement, so a template changed later
     * does not change it.
     */
    BlockPos highestCorner();

    Rotation rotation();

    /** True when every block is built and the placement is in use. */
    boolean completed();

    /**
     * Its parts already written. A placement built in parts has one part for each population area
     * (the 16 by 16 columns one chunk's population writes into) it writes into; one built in one
     * step has one part.
     */
    int partsBuilt();

    /** Its parts not written yet. */
    int partsPending();
}
