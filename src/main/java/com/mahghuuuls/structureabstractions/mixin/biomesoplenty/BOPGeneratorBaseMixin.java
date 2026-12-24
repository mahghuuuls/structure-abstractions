package com.mahghuuuls.structureabstractions.mixin.biomesoplenty;

import java.util.Random;

import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.mahghuuuls.structureabstractions.integration.biomesoplenty.BiomesOPlentyHooks;

/**
 * Biomes O' Plenty 7.0.1.2445 makes the lakes of its biomes, and the quicksand of the game's
 * deserts, while the sand of a chunk is decorated and posts no event for them, so the library's
 * denial of lakes near a placement does not reach them. This asks before a generator starts in a
 * chunk. Written for the verified build; another build uses it only when it attaches
 * ({@code HookCheck}). The mod is not on the compile path, so the target is marked as one that
 * may be missing.
 */
@Pseudo
@Mixin(targets = "biomesoplenty.api.generation.BOPGeneratorBase", remap = false)
public abstract class BOPGeneratorBaseMixin {

    @Inject(method = "scatter", at = @At("HEAD"), cancellable = true, remap = false)
    private void structureabstractions$beforeScatter(World world, Random random, BlockPos corner, CallbackInfo ci) {
        if (!BiomesOPlentyHooks.active()) {
            return;
        }
        if ((Object) this instanceof LakeGeneratorAccessor && BiomesOPlentyHooks.cancelLakes(world, corner)) {
            ci.cancel();
        }
    }
}
