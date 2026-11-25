package com.mahghuuuls.structureabstractions.mixin.chocolatequest;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import team.cqr.cqrepoured.world.structure.generation.generation.part.PlateauDungeonPart;

/** Reads a CQR plateau part's wall size. */
@Mixin(value = PlateauDungeonPart.class, remap = false)
public interface PlateauDungeonPartAccessor {

    @Accessor(value = "wallSize", remap = false)
    int getStructureAbstractionsWallSize();
}
