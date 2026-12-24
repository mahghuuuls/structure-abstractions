package com.mahghuuuls.structureabstractions.mixin.netherbackport;

import java.util.Random;

import net.minecraft.world.World;
import net.minecraft.world.gen.structure.StructureBoundingBox;
import net.minecraft.world.gen.structure.StructureStart;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.mahghuuuls.structureabstractions.integration.netherbackport.NetherBackportHooks;
import com.unseen.nb.common.world.bastion.WorldGenBastion;

/** Unseen's Nether Backport 0.9: asks the library when a bastion is laid out, before its first block. */
@Mixin(WorldGenBastion.Start.class)
public abstract class BastionMixin {

    @Inject(method = "generateStructure", at = @At("HEAD"), cancellable = true)
    private void structureabstractions$beforeBastion(World world, Random random, StructureBoundingBox box, CallbackInfo ci) {
        if (!NetherBackportHooks.active()) {
            return;
        }
        if (NetherBackportHooks.cancelBastion(world, (StructureStart) (Object) this)) {
            ci.cancel();
        }
    }
}
