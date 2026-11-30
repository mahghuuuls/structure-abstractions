package com.mahghuuuls.structureabstractions.mixin.doomlike;

import com.mahghuuuls.structureabstractions.integration.doomlike.DoomlikeHooks;
import jaredbgreat.dldungeons.planner.Dungeon;
import jaredbgreat.dldungeons.planner.mapping.MapMatrix;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Doomlike Dungeons 1.14.17: asks the library before Doomlike Dungeons builds one chunk's part of
 * a planned dungeon, which is before that part's first block write, and skips the part when the
 * answer is cancel. Written for the verified build; another
 * build uses it only when it attaches ({@code HookCheck}).
 */
@Mixin(value = MapMatrix.class, remap = false)
public abstract class MapMatrixMixin {

    @Inject(method = "buildInChunk", at = @At("HEAD"), cancellable = true, remap = false)
    private void structureabstractions$beforeChunk(Dungeon dungeon, int chunkX, int chunkZ, CallbackInfo ci) {
        if (!DoomlikeHooks.active()) {
            return;
        }
        if (DoomlikeHooks.cancelChunk((MapMatrix) (Object) this, dungeon, chunkX, chunkZ,
                features -> ((ChunkFeaturesAccessor) features).getStructureAbstractionsEntrance())) {
            ci.cancel();
        }
    }
}
