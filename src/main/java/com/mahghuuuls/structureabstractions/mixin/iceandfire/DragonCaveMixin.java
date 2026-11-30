package com.mahghuuuls.structureabstractions.mixin.iceandfire;

import java.util.Random;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.github.alexthe666.iceandfire.world.gen.WorldGenFireDragonCave;
import com.github.alexthe666.iceandfire.world.gen.WorldGenIceDragonCave;
import com.github.alexthe666.iceandfire.world.gen.WorldGenLightningDragonCave;
import com.mahghuuuls.structureabstractions.integration.iceandfire.IceAndFireHooks;

import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

/**
 * Ice and Fire RotN 2.1.0 dragon dens: asks the library at the start of a den, before its first
 * block and before its dragon spawns, and builds nothing when the answer is cancel. Written for the verified build; another
 * build uses it only when it attaches ({@code HookCheck}).
 */
@Mixin({WorldGenFireDragonCave.class, WorldGenIceDragonCave.class, WorldGenLightningDragonCave.class})
public abstract class DragonCaveMixin {

    @Inject(method = "generate", at = @At("HEAD"), cancellable = true)
    private void structureabstractions$beforeDen(World world, Random rand, BlockPos position, CallbackInfoReturnable<Boolean> cir) {
        if (!IceAndFireHooks.active()) {
            return;
        }
        if (IceAndFireHooks.cancelDen(this, world, position)) {
            cir.setReturnValue(false);
        }
    }
}
