package com.mahghuuuls.structureabstractions.mixin.dungeons2;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import com.someguyssoftware.dungeons2.generator.DungeonGenerationJob;
import com.someguyssoftware.dungeons2.model.Dungeon;

/** Reads the dungeon a Dungeons2 2.1.0 job holds, which the job keeps private. */
@Mixin(value = DungeonGenerationJob.class, remap = false)
public interface DungeonGenerationJobAccessor {

    @Accessor(value = "dungeon", remap = false)
    Dungeon getStructureAbstractionsDungeon();
}
