package com.mahghuuuls.structureabstractions.mixin.rexs;

import java.util.Random;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import org.spongepowered.asm.mixin.injection.callback.LocalCapture;

import com.mahghuuuls.structureabstractions.integration.rexs.RexsHooks;

import net.minecraft.server.MinecraftServer;
import net.minecraft.util.Rotation;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraft.world.WorldServer;
import net.minecraft.world.gen.structure.template.PlacementSettings;
import net.minecraft.world.gen.structure.template.Template;
import net.minecraft.world.gen.structure.template.TemplateManager;
import xxrexraptorxx.additionalstructures.world.StructureGenerator;

/**
 * Rex's Additional Structures 2.5.0: asks the library before the template is placed, which is
 * the structure's first block write, and stops the whole generation when the answer is cancel.
 * Written for the verified build, whose local variables at this point are known; on a build
 * whose local variables differ, Mixin skips it and the adapter stays off ({@code HookCheck}).
 */
@Mixin(StructureGenerator.class)
public abstract class StructureGeneratorMixin {

    @Shadow(remap = false)
    private String structureName;

    @Inject(method = "generate",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/world/gen/structure/template/Template;addBlocksToWorld(Lnet/minecraft/world/World;Lnet/minecraft/util/math/BlockPos;Lnet/minecraft/world/gen/structure/template/PlacementSettings;)V"),
            cancellable = true, locals = LocalCapture.CAPTURE_FAILSOFT)
    private void structureabstractions$beforePlacement(World world, Random random, BlockPos position, CallbackInfoReturnable<Boolean> cir,
                                                     WorldServer worldServer, MinecraftServer server, TemplateManager manager,
                                                     Template template, int variation, Rotation rotation, PlacementSettings settings) {
        if (!RexsHooks.active()) {
            return;
        }
        if (RexsHooks.cancelBeforePlacement(world, position, template, settings, structureName)) {
            cir.setReturnValue(false);
        }
    }
}
