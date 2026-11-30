package com.mahghuuuls.structureabstractions.mixin.castle;

import com.mahghuuuls.structureabstractions.integration.castle.CastleHooks;
import java.util.Random;
import net.puffish.castle.builder.Coord;
import net.puffish.castle.builder.Generator;
import net.puffish.castle.builder.Measure;
import net.puffish.castle.builder.WorldEditor;
import net.puffish.castle.generator.Castle;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.LocalCapture;

/**
 * Castle Dungeons 2.2p1: asks the library once a castle is laid out and its ground measured,
 * just before the builder is made, which is before its first block write, and returns without
 * building when the answer is cancel. Written for the verified build; on a build whose local
 * variables differ, Mixin skips it and the adapter stays off ({@code HookCheck}).
 */
@Mixin(value = Generator.class, remap = false)
public abstract class GeneratorMixin {

    @Shadow(remap = false)
    private int MAX_FOUNDATION_THICKNESS;

    @Inject(method = "generate", at = @At(value = "NEW", target = "net/puffish/castle/builder/Builder"),
            cancellable = true, locals = LocalCapture.CAPTURE_FAILSOFT, remap = false)
    private void structureabstractions$beforeBuild(Random random, int chunkX, int chunkZ, long worldSeed, WorldEditor editor, CallbackInfo ci,
                                                  int x, int z, int w, int h, Coord coord, Castle castle, Measure measure, int[] y2,
                                                  int minY, int maxY, Coord buildCoord) {
        if (!CastleHooks.active()) {
            return;
        }
        if (CastleHooks.cancelCastle(editor, chunkX, chunkZ, castle, buildCoord, MAX_FOUNDATION_THICKNESS)) {
            ci.cancel();
        }
    }
}
