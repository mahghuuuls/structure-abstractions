package com.mahghuuuls.structureabstractions.mixin.netherbackport;

import java.util.Random;

import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.mahghuuuls.structureabstractions.integration.netherbackport.NetherBackportHooks;
import com.unseen.nb.common.world.structures.WorldGenNetherPortal;

/** Unseen's Nether Backport 0.9: asks the library before the first block of a ruined portal in the Nether. */
@Mixin(WorldGenNetherPortal.class)
public abstract class NetherPortalMixin {

    @Inject(method = "generate", at = @At("HEAD"), cancellable = true)
    private void structureabstractions$beforePortal(World world, Random random, BlockPos pos, CallbackInfoReturnable<Boolean> cir) {
        if (!NetherBackportHooks.active()) {
            return;
        }
        if (NetherBackportHooks.cancelPortal(world, pos)) {
            cir.setReturnValue(false);
        }
    }
}
