package com.mahghuuuls.structureabstractions.creatures;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;

import javax.annotation.Nullable;

import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLiving;
import net.minecraft.entity.monster.IMob;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.SoundCategory;
import net.minecraft.util.SoundEvent;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.EnumDifficulty;
import net.minecraft.world.IWorldEventListener;
import net.minecraft.world.World;

/**
 * Follows the creatures of places that are loaded, and tells what becomes of them. The game tells
 * when a creature comes into a world and when it goes, but the second also for creatures whose
 * land only unloads, and it does not tell of a corpse that stays, such as a dragon's.
 */
final class CreatureWatch {

    /** Told of what happened, on the server thread. */
    interface News {
        /** A creature of a place came into a world. */
        void seen(EntityLiving creature, boolean lives);

        /** A creature of a place died or was removed; can come twice for one creature. */
        void gone(EntityLiving creature);

        /** Peaceful removed a creature of a place. */
        void taken(EntityLiving creature);
    }

    private final News news;
    private final Map<World, Set<EntityLiving>> loaded = new IdentityHashMap<>();

    CreatureWatch(News news) {
        this.news = news;
    }

    /** Must be called for each server world before its first chunk loads. */
    void watch(World world) {
        world.addEventListener(new Listener(world));
    }

    /** Must be called when a world unloads. */
    void forget(World world) {
        loaded.remove(world);
    }

    void clear() {
        loaded.clear();
    }

    /** Tells of creatures that lie dead in the world. To be called once a second. */
    void look() {
        for (Set<EntityLiving> here : loaded.values()) {
            for (EntityLiving creature : new ArrayList<>(here)) {
                if (creature.getHealth() <= 0) {
                    news.gone(creature);
                }
            }
        }
    }

    private void added(World world, Entity entity) {
        if (CreatureMark.isOn(entity)) {
            EntityLiving creature = (EntityLiving) entity;
            loaded.computeIfAbsent(world, w -> Collections.newSetFromMap(new IdentityHashMap<>())).add(creature);
            news.seen(creature, creature.getHealth() > 0);
        }
    }

    private void removed(World world, Entity entity) {
        if (CreatureMark.isOn(entity)) {
            EntityLiving creature = (EntityLiving) entity;
            loaded.getOrDefault(world, Collections.<EntityLiving>emptySet()).remove(creature);
            // Without this mark of the game only its land unloads.
            if (creature.isDead) {
                if (creature.getHealth() > 0 && creature instanceof IMob && world.getDifficulty() == EnumDifficulty.PEACEFUL) {
                    news.taken(creature);
                } else {
                    news.gone(creature);
                }
            }
        }
    }

    /** The game's own way to hear of entities; everything else it tells is left alone. */
    private final class Listener implements IWorldEventListener {
        private final World world;

        Listener(World world) {
            this.world = world;
        }

        @Override
        public void onEntityAdded(Entity entity) {
            added(world, entity);
        }

        @Override
        public void onEntityRemoved(Entity entity) {
            removed(world, entity);
        }

        @Override
        public void notifyBlockUpdate(World w, BlockPos pos, IBlockState before, IBlockState after, int flags) {
        }

        @Override
        public void notifyLightSet(BlockPos pos) {
        }

        @Override
        public void markBlockRangeForRenderUpdate(int x1, int y1, int z1, int x2, int y2, int z2) {
        }

        @Override
        public void playSoundToAllNearExcept(@Nullable EntityPlayer player, SoundEvent sound, SoundCategory category, double x, double y, double z, float volume, float pitch) {
        }

        @Override
        public void playRecord(SoundEvent sound, BlockPos pos) {
        }

        @Override
        public void spawnParticle(int id, boolean ignoreRange, double x, double y, double z, double xSpeed, double ySpeed, double zSpeed, int... parameters) {
        }

        @Override
        public void spawnParticle(int id, boolean ignoreRange, boolean minimiseLevel, double x, double y, double z, double xSpeed, double ySpeed, double zSpeed,
                int... parameters) {
        }

        @Override
        public void broadcastSound(int sound, BlockPos pos, int data) {
        }

        @Override
        public void playEvent(EntityPlayer player, int type, BlockPos pos, int data) {
        }

        @Override
        public void sendBlockBreakProgress(int breaker, BlockPos pos, int progress) {
        }
    }
}
