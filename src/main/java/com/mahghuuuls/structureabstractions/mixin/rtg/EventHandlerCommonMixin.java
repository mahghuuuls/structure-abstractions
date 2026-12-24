package com.mahghuuuls.structureabstractions.mixin.rtg;

import java.util.Random;

import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.World;
import net.minecraftforge.event.terraingen.DecorateBiomeEvent;
import net.minecraftforge.event.terraingen.PopulateChunkEvent;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.mahghuuuls.structureabstractions.integration.rtg.RtgHooks;

/**
 * Realistic Terrain Generation 9.0.4: on its land it answers the event of the game's springs with
 * a denial and makes springs of its own, whatever another mod answered, so the library's denial
 * near a placement would be lost. On the land of other world types it does the same with the
 * game's lakes and digs ponds of its own. This asks the library again before the first of them,
 * and leaves a lake event it must not take over to the library's own answer. Written
 * for the verified build; another build uses it only when it attaches ({@code HookCheck}). The mod
 * is not on the compile path, so the target is marked as one that may be missing.
 */
@Pseudo
@Mixin(targets = "rtg.event.EventHandlerCommon", remap = false)
public abstract class EventHandlerCommonMixin {

    @Inject(method = "generateFalls", at = @At("HEAD"), cancellable = true, remap = false)
    private static void structureabstractions$beforeSprings(World world, Random random, ChunkPos chunk,
                                                            DecorateBiomeEvent.Decorate.EventType type, CallbackInfo ci) {
        if (!RtgHooks.active()) {
            return;
        }
        if (RtgHooks.cancelSprings(world, chunk)) {
            ci.cancel();
        }
    }

    /** Reached only for a lake on land that RTG did not make: on its own land RTG heeds the event. */
    @Inject(method = "replaceSurfacePools", at = @At(value = "INVOKE", target = "Lrtg/RTGConfig;lakesInNonRTGWorlds()Z"),
            cancellable = true, remap = false)
    private static void structureabstractions$beforePonds(PopulateChunkEvent.Populate event, CallbackInfo ci) {
        if (!RtgHooks.active()) {
            return;
        }
        if (RtgHooks.cancelPonds(event.getWorld(), event.getChunkX(), event.getChunkZ())) {
            ci.cancel();
        }
    }
}
