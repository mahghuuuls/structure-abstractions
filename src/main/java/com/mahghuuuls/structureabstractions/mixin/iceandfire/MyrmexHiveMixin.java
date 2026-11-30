package com.mahghuuuls.structureabstractions.mixin.iceandfire;

import java.util.Random;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.github.alexthe666.iceandfire.entity.MyrmexHive;
import com.github.alexthe666.iceandfire.world.gen.WorldGenMyrmexHive;
import com.mahghuuuls.structureabstractions.integration.iceandfire.IceAndFireHooks;

import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

/**
 * Ice and Fire RotN 2.1.0 myrmex hives: has the library decide a hive on its largest size before
 * its first block, and builds nothing when the answer is cancel; after the hive is built, has its
 * recorded envelope replaced by its real extent. Written for the verified build; another
 * build uses it only when it attaches ({@code HookCheck}).
 */
@Mixin(WorldGenMyrmexHive.class)
public abstract class MyrmexHiveMixin {

    @Shadow(remap = false)
    public MyrmexHive hive;

    @Inject(method = "generate", at = @At("HEAD"), cancellable = true)
    private void structureabstractions$beforeHive(World world, Random rand, BlockPos position, CallbackInfoReturnable<Boolean> cir) {
        if (!IceAndFireHooks.active()) {
            return;
        }
        if (IceAndFireHooks.cancelHive(world, position)) {
            cir.setReturnValue(false);
        }
    }

    @Inject(method = "generate", at = @At("RETURN"))
    private void structureabstractions$afterHive(World world, Random rand, BlockPos position, CallbackInfoReturnable<Boolean> cir) {
        if (!IceAndFireHooks.active()) {
            return;
        }
        IceAndFireHooks.builtHive(world, position, hive);
    }
}
