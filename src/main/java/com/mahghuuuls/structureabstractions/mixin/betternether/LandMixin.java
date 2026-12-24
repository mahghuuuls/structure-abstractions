package com.mahghuuuls.structureabstractions.mixin.betternether;

import java.util.Random;

import net.minecraft.block.state.IBlockState;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import com.mahghuuuls.structureabstractions.integration.betternether.BetterNetherHooks;

import paulevs.betternether.biomes.NetherBiome;
import paulevs.betternether.world.BNWorldGenerator;

/**
 * BetterNether 0.1.9.4 shapes the land of a chunk twice. Before the chunk populates it removes every
 * block of rock that has air on two opposite sides, and a block beside the finished part of a
 * structure can look like that. After it, it lays the surface of its biomes, such as loose gravel.
 * Both would spoil the ground that the next part of a structure counts on, so both leave it alone.
 */
@Mixin(value = BNWorldGenerator.class, remap = false)
public abstract class LandMixin {

    @Redirect(method = "smoothChunk", remap = false,
            at = @At(value = "INVOKE", remap = true,
                    target = "Lnet/minecraft/world/World;setBlockState(Lnet/minecraft/util/math/BlockPos;Lnet/minecraft/block/state/IBlockState;)Z"))
    private static boolean structureabstractions$smoothUnlessHeld(World world, BlockPos pos, IBlockState air) {
        if (BetterNetherHooks.active() && BetterNetherHooks.keepBlock(world, pos)) {
            return false;
        }
        return world.setBlockState(pos, air);
    }

    @Redirect(method = "generate", remap = false,
            at = @At(value = "INVOKE", remap = false,
                    target = "Lpaulevs/betternether/biomes/NetherBiome;genSurfColumn(Lnet/minecraft/world/World;Lnet/minecraft/util/math/BlockPos;Ljava/util/Random;)V"))
    private static void structureabstractions$surfaceUnlessHeld(NetherBiome biome, World world, BlockPos pos, Random random) {
        if (BetterNetherHooks.active() && BetterNetherHooks.keepSurface(world, pos)) {
            return;
        }
        biome.genSurfColumn(world, pos, random);
    }
}
