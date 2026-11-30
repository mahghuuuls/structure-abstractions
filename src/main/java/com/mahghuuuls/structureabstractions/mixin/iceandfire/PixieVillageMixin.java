package com.mahghuuuls.structureabstractions.mixin.iceandfire;

import java.util.Random;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import com.github.alexthe666.iceandfire.world.village.MapGenPixieVillage;
import com.mahghuuuls.structureabstractions.integration.iceandfire.IceAndFireHooks;

import net.minecraft.world.World;
import net.minecraft.world.gen.structure.StructureBoundingBox;
import net.minecraft.world.gen.structure.StructureStart;

/**
 * Ice and Fire RotN 2.1.0 pixie villages: asks the library after the village's pieces are planned,
 * before they are built (its first block), and builds nothing when the answer is cancel. Written for the verified build; another
 * build uses it only when it attaches ({@code HookCheck}).
 */
@Mixin(MapGenPixieVillage.class)
public abstract class PixieVillageMixin {

    @Redirect(method = "generate",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/world/gen/structure/StructureStart;generateStructure(Lnet/minecraft/world/World;Ljava/util/Random;Lnet/minecraft/world/gen/structure/StructureBoundingBox;)V"))
    private void structureabstractions$buildUnlessCancelled(StructureStart start, World world, Random rand, StructureBoundingBox clip) {
        if (!IceAndFireHooks.active() || !IceAndFireHooks.cancelPixieVillage(world, start.getBoundingBox(), clip)) {
            start.generateStructure(world, rand, clip);
        }
    }
}
