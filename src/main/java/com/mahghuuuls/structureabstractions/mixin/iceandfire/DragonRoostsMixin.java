package com.mahghuuuls.structureabstractions.mixin.iceandfire;

import java.util.List;
import java.util.Random;
import java.util.function.Predicate;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.github.alexthe666.iceandfire.world.gen.WorldGenFireDragonRoosts;
import com.github.alexthe666.iceandfire.world.gen.WorldGenIceDragonRoosts;
import com.github.alexthe666.iceandfire.world.gen.WorldGenLightningDragonRoosts;
import com.mahghuuuls.structureabstractions.integration.iceandfire.IceAndFireHooks;

import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

/**
 * Ice and Fire RotN 2.1.0 dragon roosts: asks the library after a roost chose its site, before its
 * ruins are built and its dragon spawns, and builds nothing when the answer is cancel. At this
 * point the position argument holds the chosen site. Written for the verified build; another
 * build uses it only when it attaches ({@code HookCheck}).
 */
@Mixin({WorldGenFireDragonRoosts.class, WorldGenIceDragonRoosts.class, WorldGenLightningDragonRoosts.class})
public abstract class DragonRoostsMixin {

    @Inject(method = "generate(Lnet/minecraft/world/World;Ljava/util/Random;Lnet/minecraft/util/math/BlockPos;Ljava/util/function/Predicate;Ljava/util/List;)Z",
            at = @At(value = "INVOKE",
                    target = "Lcom/github/alexthe666/iceandfire/world/gen/DragonRoostRuins;generate(Lnet/minecraft/world/World;Ljava/util/Random;Lcom/github/alexthe666/iceandfire/world/gen/DragonRoostTerrain$Site;Lcom/github/alexthe666/iceandfire/world/gen/DragonRoostRuins$Palette;Z)V"),
            cancellable = true, remap = false)
    private void structureabstractions$beforeRuins(World world, Random rand, BlockPos site, Predicate<BlockPos> allowed, List<BlockPos> nearbySites,
                                                 CallbackInfoReturnable<Boolean> cir) {
        if (!IceAndFireHooks.active()) {
            return;
        }
        if (IceAndFireHooks.cancelRoost(this, world, site)) {
            cir.setReturnValue(false);
        }
    }
}
