package com.mahghuuuls.structureabstractions.mixin.endexpansion;

import java.util.Random;

import net.minecraft.world.World;
import net.minecraft.world.gen.structure.StructureBoundingBox;
import net.minecraft.world.gen.structure.StructureStart;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import com.example.structure.world.api.ashtower.WorldGenAshTower;
import com.example.structure.world.api.barrend_crypts.WorldGenBarrendCrypt;
import com.example.structure.world.api.lamentedIslands.WorldGenLamentedIslands;
import com.example.structure.world.api.mines.WorldGenMines;
import com.example.structure.world.api.structures.WorldGenKingFortress;
import com.example.structure.world.api.vaults.WorldGenEndVaults;
import com.mahghuuuls.structureabstractions.integration.endexpansion.EndExpansionHooks;

/**
 * End Expansion 1.3: each of its large structures lays out all its pieces and builds them with one
 * call. The library is asked at that call, before the first block.
 */
@Mixin({WorldGenAshTower.class,
        WorldGenBarrendCrypt.class,
        WorldGenLamentedIslands.class,
        WorldGenMines.class,
        WorldGenKingFortress.class,
        WorldGenEndVaults.class})
public abstract class LargeStructuresMixin {

    @Redirect(method = "generate",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/world/gen/structure/StructureStart;generateStructure(Lnet/minecraft/world/World;Ljava/util/Random;Lnet/minecraft/world/gen/structure/StructureBoundingBox;)V"))
    private void structureabstractions$buildUnlessCancelled(StructureStart start, World world, Random rand, StructureBoundingBox clip) {
        if (!EndExpansionHooks.active() || !EndExpansionHooks.cancelStructure(world, getClass().getSimpleName(), start)) {
            start.generateStructure(world, rand, clip);
        }
    }
}
