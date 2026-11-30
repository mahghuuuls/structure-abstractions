package com.mahghuuuls.structureabstractions.mixin.iceandfire;

import java.util.Random;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.github.alexthe666.iceandfire.world.gen.WorldGenMausoleum;
import com.mahghuuuls.structureabstractions.integration.iceandfire.IceAndFireHooks;

import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

/**
 * Ice and Fire RotN 2.1.0 mausoleums: asks the library after a mausoleum chose its site, before its
 * template is placed (its first block), and builds nothing when the answer is cancel. At this
 * point the position argument holds the spot its site was chosen around. Written for the verified build; another
 * build uses it only when it attaches ({@code HookCheck}).
 */
@Mixin(WorldGenMausoleum.class)
public abstract class MausoleumMixin {

    @Inject(method = "generate",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/world/gen/structure/template/Template;addBlocksToWorld(Lnet/minecraft/world/World;Lnet/minecraft/util/math/BlockPos;Lnet/minecraft/world/gen/structure/template/ITemplateProcessor;Lnet/minecraft/world/gen/structure/template/PlacementSettings;I)V"),
            cancellable = true)
    private void structureabstractions$beforeTemplate(World world, Random rand, BlockPos position, CallbackInfoReturnable<Boolean> cir) {
        if (!IceAndFireHooks.active()) {
            return;
        }
        if (IceAndFireHooks.cancelMausoleum(world, position)) {
            cir.setReturnValue(false);
        }
    }
}
