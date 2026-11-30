package com.mahghuuuls.structureabstractions.mixin.chocolatequest;

import com.mahghuuuls.structureabstractions.integration.chocolatequest.ChocolateQuestHooks;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import team.cqr.cqrepoured.world.structure.generation.DungeonDataManager;
import team.cqr.cqrepoured.world.structure.generation.dungeons.DungeonBase;
import team.cqr.cqrepoured.world.structure.generation.generation.DungeonGenerationManager;
import team.cqr.cqrepoured.world.structure.generation.generation.GeneratableDungeon;

/**
 * Chocolate Quest Repoured 2.8.0B: asks the library before CQR records and builds a structure
 * it prepared during world generation (dungeons and Wall pieces alike), which is before its first
 * block write, and returns without either when the answer is cancel; a structure a player places
 * with CQR's dungeon placer item or import command is not asked about. Reserves the Wall band
 * once a world is set up.
 * Written for the verified build; another
 * build uses it only when it attaches ({@code HookCheck}).
 */
@Mixin(value = DungeonGenerationManager.class, remap = false)
public abstract class DungeonGenerationManagerMixin {

    @Inject(method = "generate(Lnet/minecraft/world/World;Lteam/cqr/cqrepoured/world/structure/generation/generation/GeneratableDungeon;"
            + "Lteam/cqr/cqrepoured/world/structure/generation/dungeons/DungeonBase;"
            + "Lteam/cqr/cqrepoured/world/structure/generation/DungeonDataManager$DungeonSpawnType;)V",
            at = @At("HEAD"), cancellable = true, remap = false)
    private static void structureabstractions$beforeGenerate(World world, GeneratableDungeon dungeon, DungeonBase base,
                                                             DungeonDataManager.DungeonSpawnType spawnType, CallbackInfo ci) {
        if (!ChocolateQuestHooks.active()) {
            return;
        }
        if (ChocolateQuestHooks.cancelStructure(world, dungeon, spawnType, () -> ((GeneratableDungeonAccessor) dungeon).getStructureAbstractionsParts(),
                part -> ((PlateauDungeonPartAccessor) part).getStructureAbstractionsWallSize())) {
            ci.cancel();
        }
    }

    @Inject(method = "onWorldLoad", at = @At("TAIL"), remap = false)
    private static void structureabstractions$afterWorldLoad(World world, CallbackInfo ci) {
        if (!ChocolateQuestHooks.active()) {
            return;
        }
        ChocolateQuestHooks.reserveWall(world);
    }
}
