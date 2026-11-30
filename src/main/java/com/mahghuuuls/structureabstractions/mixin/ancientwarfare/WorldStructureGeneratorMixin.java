package com.mahghuuuls.structureabstractions.mixin.ancientwarfare;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.mahghuuuls.structureabstractions.integration.ancientwarfare.AncientWarfareHooks;

import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.shadowmage.ancientwarfare.structure.gamedata.StructureMap;
import net.shadowmage.ancientwarfare.structure.template.StructureTemplate;
import net.shadowmage.ancientwarfare.structure.worldgen.WorldStructureGenerator;

/**
 * Ancient Warfare 2 2.9.20: asks the library once a structure is chosen, placed and validated,
 * before Ancient Warfare 2 records it and queues its build, and makes the attempt fail when the
 * answer is cancel. The position is the one Ancient Warfare 2 has already moved to its height.
 */
@Mixin(value = WorldStructureGenerator.class, remap = false)
public abstract class WorldStructureGeneratorMixin {

    @Inject(method = "attemptStructureGenerationAt",
            at = @At(value = "INVOKE",
                    target = "Lnet/shadowmage/ancientwarfare/structure/worldgen/WorldStructureGenerator;generateStructureAt(Lnet/minecraft/world/World;Lnet/minecraft/util/math/BlockPos;Lnet/minecraft/util/EnumFacing;Lnet/shadowmage/ancientwarfare/structure/template/StructureTemplate;Lnet/shadowmage/ancientwarfare/structure/gamedata/StructureMap;)V"),
            cancellable = true, remap = false)
    private void structureabstractions$beforeGenerate(World world, BlockPos pos, EnumFacing face, StructureTemplate template, StructureMap map,
                                                    CallbackInfoReturnable<Boolean> cir) {
        if (!AncientWarfareHooks.active()) {
            return;
        }
        if (AncientWarfareHooks.cancelStructure(world, pos, face, template)) {
            cir.setReturnValue(false);
        }
    }
}
