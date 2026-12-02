package com.mahghuuuls.structureabstractions.api;

import net.minecraft.util.ResourceLocation;
import net.minecraft.util.Rotation;
import net.minecraft.util.math.BlockPos;

/** Read-only facts about one placement. */
public interface PlacementView {

    /** Library id of the placement, unique within the save. */
    long id();

    ResourceLocation structureType();

    ResourceLocation template();

    int dimension();

    /** World position of the rotated template's minimum corner at template height 0. */
    BlockPos anchor();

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
