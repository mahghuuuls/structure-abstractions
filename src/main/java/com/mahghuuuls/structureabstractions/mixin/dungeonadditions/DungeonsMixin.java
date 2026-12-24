package com.mahghuuuls.structureabstractions.mixin.dungeonadditions;

import java.util.Random;

import net.minecraft.world.World;
import net.minecraft.world.gen.structure.StructureBoundingBox;
import net.minecraft.world.gen.structure.StructureStart;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import com.dungeon_additions.da.world.aspect_forge.WorldGenAspectForge;
import com.dungeon_additions.da.world.blossom.WorldGenBlossomCave;
import com.dungeon_additions.da.world.dauntless.WorldGenDauntlessArena;
import com.dungeon_additions.da.world.forgotten_temple.WorldGenForgottenTemple;
import com.dungeon_additions.da.world.frozen_castle.WorldGenFrozenCastle;
import com.dungeon_additions.da.world.gaelon_sanctuary.WorldGenGaelonSanctuary;
import com.dungeon_additions.da.world.high_city.WorldGenHighCity;
import com.dungeon_additions.da.world.lich_tower.WorldGenLichTower;
import com.dungeon_additions.da.world.mysterious_trader.WorldGenMysteriousTraderPost;
import com.dungeon_additions.da.world.nether_arena.WorldGenNetherArena;
import com.dungeon_additions.da.world.obsidilith_arena.WorldGenObsidilithArena;
import com.dungeon_additions.da.world.outposts.WorldGenOutposts;
import com.dungeon_additions.da.world.rot_hold.WorldGenRotHold;
import com.mahghuuuls.structureabstractions.integration.dungeonadditions.DungeonAdditionsHooks;

/**
 * Unseen's Dungeon Additions 1.7.5: each of its structures lays out all its pieces and builds them
 * with one call; the outposts have one call for the End and one for the overworld. The library is
 * asked at that call, before the first block.
 */
@Mixin({WorldGenAspectForge.class,
        WorldGenBlossomCave.class,
        WorldGenDauntlessArena.class,
        WorldGenForgottenTemple.class,
        WorldGenFrozenCastle.class,
        WorldGenGaelonSanctuary.class,
        WorldGenHighCity.class,
        WorldGenLichTower.class,
        WorldGenMysteriousTraderPost.class,
        WorldGenNetherArena.class,
        WorldGenObsidilithArena.class,
        WorldGenOutposts.class,
        WorldGenRotHold.class})
public abstract class DungeonsMixin {

    @Redirect(method = "generate",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/world/gen/structure/StructureStart;generateStructure(Lnet/minecraft/world/World;Ljava/util/Random;Lnet/minecraft/world/gen/structure/StructureBoundingBox;)V"))
    private void structureabstractions$buildUnlessCancelled(StructureStart start, World world, Random rand, StructureBoundingBox clip) {
        if (!DungeonAdditionsHooks.active() || !DungeonAdditionsHooks.cancelStructure(world, getClass().getSimpleName(), start)) {
            start.generateStructure(world, rand, clip);
        }
    }
}
