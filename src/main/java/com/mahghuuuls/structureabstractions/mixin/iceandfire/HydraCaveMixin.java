package com.mahghuuuls.structureabstractions.mixin.iceandfire;

import java.util.Random;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.github.alexthe666.iceandfire.world.gen.WorldGenHydraCave;
import com.mahghuuuls.structureabstractions.integration.iceandfire.IceAndFireHooks;

import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

/**
 * Ice and Fire RotN 2.1.0 hydra caves: asks the library after the cave's site check passed (at
 * its first random roll, before its first block), and builds nothing when the answer is cancel.
 * Written for the verified build; another
 * build uses it only when it attaches ({@code HookCheck}).
 */
@Mixin(WorldGenHydraCave.class)
public abstract class HydraCaveMixin {

    @Inject(method = "generate", at = @At(value = "INVOKE", target = "Ljava/util/Random;nextInt(I)I", ordinal = 0, remap = false),
            cancellable = true)
    private void structureabstractions$beforeCave(World world, Random rand, BlockPos position, CallbackInfoReturnable<Boolean> cir) {
        if (!IceAndFireHooks.active()) {
            return;
        }
        if (IceAndFireHooks.cancelHydraCave(world, position)) {
            cir.setReturnValue(false);
        }
    }
}
