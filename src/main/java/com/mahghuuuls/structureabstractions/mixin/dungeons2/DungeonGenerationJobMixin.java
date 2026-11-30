package com.mahghuuuls.structureabstractions.mixin.dungeons2;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.mahghuuuls.structureabstractions.integration.dungeons2.DungeonsHooks;
import com.someguyssoftware.dungeons2.generator.DungeonGenerationJob;
import com.someguyssoftware.gottschcore.positional.ICoords;

import net.minecraft.world.World;

/**
 * Dungeons2 2.1.0: asks the library when a dungeon has been planned, which is before its first
 * block write, and drops the plan when the answer is cancel. Dungeons2 then forgets the site.
 * Written for the verified build; another
 * build uses it only when it attaches ({@code HookCheck}).
 */
@Mixin(value = DungeonGenerationJob.class, remap = false)
public abstract class DungeonGenerationJobMixin {

    @Inject(method = "plan", at = @At("RETURN"), cancellable = true, remap = false)
    private static void structureabstractions$afterPlan(World world, ICoords site, CallbackInfoReturnable<DungeonGenerationJob> cir) {
        if (!DungeonsHooks.active()) {
            return;
        }
        DungeonGenerationJob job = cir.getReturnValue();
        if (job != null && DungeonsHooks.cancelPlan(world, site, ((DungeonGenerationJobAccessor) (Object) job).getStructureAbstractionsDungeon())) {
            cir.setReturnValue(null);
        }
    }
}
