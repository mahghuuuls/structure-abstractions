package com.mahghuuuls.structureabstractions.mixin.iceandfire;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import com.github.alexthe666.iceandfire.event.WorldGenEvents;
import com.github.alexthe666.iceandfire.world.gen.VillageAvoidance;
import com.mahghuuuls.structureabstractions.integration.iceandfire.IceAndFireHooks;

import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

/**
 * Ice and Fire RotN 2.1.0 graveyards: a graveyard's last site check, whether it meets a village,
 * is followed by its first block; the library is asked there too, and a cancel answers that the
 * site meets something, so the graveyard is not built. Written for the verified build; another
 * build uses it only when it attaches ({@code HookCheck}).
 */
@Mixin(value = WorldGenEvents.class, remap = false)
public abstract class WorldGenEventsMixin {

    @Redirect(method = "generate",
            at = @At(value = "INVOKE",
                    target = "Lcom/github/alexthe666/iceandfire/world/gen/VillageAvoidance;intersects(Lnet/minecraft/world/World;Lnet/minecraft/util/math/BlockPos;Lnet/minecraft/util/math/BlockPos;)Z"),
            remap = false)
    private boolean structureabstractions$graveyardSite(World world, BlockPos corner, BlockPos opposite) {
        return VillageAvoidance.intersects(world, corner, opposite) || IceAndFireHooks.active() && IceAndFireHooks.cancelGraveyard(world, corner, opposite);
    }
}
