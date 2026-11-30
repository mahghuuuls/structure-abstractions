package com.mahghuuuls.structureabstractions.mixin.ancientwarfare;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.mahghuuuls.structureabstractions.integration.ancientwarfare.AncientWarfareHooks;

import net.minecraft.world.World;
import net.shadowmage.ancientwarfare.structure.town.TownBoundingArea;
import net.shadowmage.ancientwarfare.structure.town.TownTemplate;
import net.shadowmage.ancientwarfare.structure.town.WorldTownGenerator;
import net.shadowmage.ancientwarfare.structure.worldgen.Territory;

/**
 * Ancient Warfare 2 2.9.20: asks the library when world generation has chosen a town's area and
 * template, before the town is recorded and built, and skips the town when the answer is
 * cancel. The hook sits in world generation's own step (the lambda that calls {@code generate}
 * and then adds the town to its territory's budget), so a skipped town leaves the budget as it
 * was, and a town built with Ancient Warfare 2's own item is not asked about.
 */
@Mixin(value = WorldTownGenerator.class, remap = false)
public abstract class WorldTownGeneratorMixin {

    @Inject(method = "lambda$selectTemplateAndShrinkToMax$2",
            at = @At(value = "INVOKE",
                    target = "Lnet/shadowmage/ancientwarfare/structure/town/WorldTownGenerator;generate(Lnet/minecraft/world/World;Lnet/shadowmage/ancientwarfare/structure/town/TownBoundingArea;Lnet/shadowmage/ancientwarfare/structure/town/TownTemplate;)V"),
            cancellable = true, remap = false)
    private void structureabstractions$beforeTown(TownBoundingArea area, World world, Territory territory, TownTemplate template, CallbackInfo ci) {
        if (!AncientWarfareHooks.active()) {
            return;
        }
        if (AncientWarfareHooks.cancelTown(world, area, template)) {
            ci.cancel();
        }
    }
}
