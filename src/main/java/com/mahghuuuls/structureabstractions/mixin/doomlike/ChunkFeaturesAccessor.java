package com.mahghuuuls.structureabstractions.mixin.doomlike;

import jaredbgreat.dldungeons.pieces.entrances.AbstractEntrance;
import jaredbgreat.dldungeons.planner.mapping.ChunkFeatures;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Reads the entrance a Doomlike Dungeons chunk plan holds, or null. */
@Mixin(value = ChunkFeatures.class, remap = false)
public interface ChunkFeaturesAccessor {

    @Accessor(value = "entrance", remap = false)
    AbstractEntrance getStructureAbstractionsEntrance();
}
