package com.mahghuuuls.structureabstractions.mixin.betternether;

import net.minecraft.world.World;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.mahghuuuls.structureabstractions.integration.betternether.BetterNetherHooks;

import paulevs.betternether.structures.big.BigStructure;
import paulevs.betternether.structures.city.BigStructureCity;

/**
 * BetterNether 0.1.9.4: asks the library before a city writes into a chunk, and writes nothing
 * when the answer is cancel. It extends the city's own parent to read the fields kept there.
 */
@Mixin(value = BigStructureCity.class, remap = false)
public abstract class BigStructureCityMixin extends BigStructure {

    private BigStructureCityMixin() {
        super(null, 0, 0);
    }

    @Inject(method = "setChunk", at = @At("HEAD"), cancellable = true, remap = false)
    private void structureabstractions$beforeChunk(World world, int chunkX, int chunkZ, CallbackInfoReturnable<Boolean> cir) {
        if (!BetterNetherHooks.active()) {
            return;
        }
        if (BetterNetherHooks.cancelCity(world, (BigStructureCity) (Object) this,
                new int[] {chunkMinX, chunkMinZ, chunkMaxX, chunkMaxZ}, chunksGenerated > 0)) {
            cir.setReturnValue(false);
        }
    }
}
