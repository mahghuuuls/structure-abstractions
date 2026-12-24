package com.mahghuuuls.structureabstractions.mixin.natura;

import java.util.Random;

import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.mahghuuuls.structureabstractions.integration.natura.NaturaHooks;
import com.progwml6.natura.world.worldgen.trees.overworld.RedwoodTreeGenerator;

/**
 * Natura Legacy 4.6.2: asks the library once a redwood has found its ground, when it is about to
 * choose its height, which is before its first block, and plants nothing when the answer is
 * cancel. A tree that grows from a sapling is a player's own and is not asked about. Written for
 * the verified build; another build uses it only when it attaches ({@code HookCheck}).
 */
@Mixin(value = RedwoodTreeGenerator.class, remap = false)
public abstract class RedwoodTreeGeneratorMixin {

    @Shadow(remap = false)
    @Final
    public boolean isSapling;

    @Inject(method = "generateTree", at = @At(value = "INVOKE", target = "Ljava/util/Random;nextInt(I)I", ordinal = 0),
            cancellable = true, remap = false)
    private void structureabstractions$beforePlanting(Random random, World world, BlockPos pos, CallbackInfo ci) {
        if (!NaturaHooks.active()) {
            return;
        }
        if (NaturaHooks.cancelRedwood(world, pos, isSapling)) {
            ci.cancel();
        }
    }
}
