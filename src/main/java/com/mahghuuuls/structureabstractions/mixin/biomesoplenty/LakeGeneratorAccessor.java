package com.mahghuuuls.structureabstractions.mixin.biomesoplenty;

import net.minecraft.block.state.IBlockState;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * Marks the generators of Biomes O' Plenty that dig a pit and fill it, whatever the liquid, and
 * those that other mods derive from them: Realistic Terrain Generation puts its own ponds in
 * place of the water lakes this way.
 */
@Pseudo
@Mixin(targets = "biomesoplenty.common.world.generator.GeneratorLakes", remap = false)
public interface LakeGeneratorAccessor {

    /**
     * The liquid the pit is filled with. The library never reads it: the accessor makes this
     * interface a marker the adapter's hook can test for without loading a class of the mod.
     */
    @Accessor(value = "liquid", remap = false)
    IBlockState getStructureAbstractionsLiquid();
}
