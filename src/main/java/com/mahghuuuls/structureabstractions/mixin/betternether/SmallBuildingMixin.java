package com.mahghuuuls.structureabstractions.mixin.betternether;

import net.minecraft.util.Rotation;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.mahghuuuls.structureabstractions.integration.betternether.BetterNetherHooks;

import paulevs.betternether.structures.StructureAltar;
import paulevs.betternether.structures.StructureBuilding;

/** BetterNether 0.1.9.4: asks the library before the first block of a small building or an altar. */
@Mixin(value = {StructureBuilding.class, StructureAltar.class}, remap = false)
public abstract class SmallBuildingMixin {

    @Inject(method = "generate", at = @At("HEAD"), cancellable = true, remap = false)
    private void structureabstractions$beforeBuilding(World world, BlockPos pos, Rotation rotation, CallbackInfo ci) {
        if (!BetterNetherHooks.active()) {
            return;
        }
        if (BetterNetherHooks.cancelBuilding(world, pos)) {
            ci.cancel();
        }
    }
}
