package com.mahghuuuls.structureabstractions.mixin.chocolatequest;

import java.util.List;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import team.cqr.cqrepoured.world.structure.generation.generation.GeneratableDungeon;
import team.cqr.cqrepoured.world.structure.generation.generation.part.IDungeonPart;

/** Reads a prepared CQR structure's parts. */
@Mixin(value = GeneratableDungeon.class, remap = false)
public interface GeneratableDungeonAccessor {

    @Accessor(value = "parts", remap = false)
    List<IDungeonPart> getStructureAbstractionsParts();
}
