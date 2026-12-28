package com.mahghuuuls.structureabstractions.creatures;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.UUID;

import javax.annotation.Nullable;

import com.mahghuuuls.structureabstractions.ledger.LoadedChunks;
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
import net.minecraft.world.chunk.Chunk;

/**
 * Follows the creatures of places that are loaded, and tells what becomes of them. The game tells
 * when a creature comes into a world and when it goes, but the second also for creatures whose
 * land only unloads, and it does not tell of a corpse that stays, such as a dragon's. Of two
 * creatures with one id, which a crash can leave, or land that loads while the game still writes
 * it, it lets only the first stay.
 */
final class CreatureWatch {

    /** Told of what happened, on the server thread. */
    interface News {
        /** Something happened to a creature of a place in the dimension of that place. Can come twice. */
        void happened(EntityLiving creature, CreatureMark mark, CreatureBook.Event event);

        /** A second creature with the id of a loaded one came, and was taken out again. */
        void cameTwice(EntityLiving creature, CreatureMark mark);
    }

    private static final class Marked {
        final EntityLiving creature;
        final CreatureMark mark;

        Marked(EntityLiving creature, CreatureMark mark) {
            this.creature = creature;
            this.mark = mark;
        }
    }

    private final News news;
    /** The loaded creatures of places of each world, in the dimension of their place. */
    private final Map<World, Map<UUID, Marked>> loaded = new IdentityHashMap<>();

    CreatureWatch(News news) {
        this.news = news;
    }

    /** Must be called once for each server world, as early as the game tells of it. */
    void watch(World world) {
        loaded.put(world, new HashMap<>());
        world.addEventListener(new Listener(world));
        // Forge has already loaded land here when another mod keeps some loaded.
        for (Entity entity : new ArrayList<>(world.loadedEntityList)) {
            added(world, entity);
        }
    }

    /** Must be called when a world unloads. */
    void forget(World world) {
        loaded.remove(world);
    }

    void clear() {
        loaded.clear();
    }

    /** Whether this creature is loaded in the dimension of its place. */
    boolean knows(World world, UUID id) {
        return in(world).containsKey(id);
    }

    /** Notes where all are, and tells of creatures that lie dead in the world. To be called once a second, and before the last save. */
    void look() {
        loaded.forEach((world, here) -> {
            for (Marked m : new ArrayList<>(here.values())) {
                if (m.creature.getHealth() <= 0) {
                    CreatureBook.of(world).forget(m.creature.getUniqueID());
                    news.happened(m.creature, m.mark, CreatureBook.Event.GONE);
                } else {
                    CreatureBook.of(world).isAt(m.creature.getUniqueID(), m.mark, m.creature.chunkCoordX, m.creature.chunkCoordZ);
                }
            }
        });
    }

    private Map<UUID, Marked> in(World world) {
        return loaded.getOrDefault(world, Collections.<UUID, Marked>emptyMap());
    }

    private void added(World world, Entity entity) {
        CreatureMark mark = CreatureMark.isOn(entity) ? CreatureMark.read((EntityLiving) entity) : null;
        if (mark != null && mark.dimension == world.provider.getDimension() && loaded.containsKey(world)) {
            EntityLiving creature = (EntityLiving) entity;
            Marked known = in(world).get(creature.getUniqueID());
            if (known != null && known.creature != creature && isStillThere(world, known.creature)) {
                // A creature can be saved in two chunks. The game lets the second one in when it has forgotten the first.
                creature.setDead();
                news.cameTwice(creature, mark);
                return;
            }
            in(world).put(creature.getUniqueID(), new Marked(creature, mark));
            news.happened(creature, mark, creature.getHealth() > 0 ? CreatureBook.Event.SEEN : CreatureBook.Event.SEEN_DEAD);
        }
    }

    /** Whether a loaded creature stays loaded: the game takes one out of its lists only some time after its death or after its land unloaded. */
    private static boolean isStillThere(World world, Entity entity) {
        if (entity.isDead) {
            return false;
        }
        if (!entity.addedToChunk) {
            return true; // It went where no land is loaded.
        }
        Chunk chunk = LoadedChunks.get(world, entity.chunkCoordX, entity.chunkCoordZ);
        return chunk != null && chunk.getEntityLists()[entity.chunkCoordY].contains(entity);
    }

    private void removed(World world, Entity entity) {
        Marked m = in(world).get(entity.getUniqueID());
        // Land that comes back before its creatures were taken out: the game takes the old object out as dead, then the new one joins and counts again.
        if (m == null || m.creature != entity) {
            return;
        }
        in(world).remove(entity.getUniqueID());
        CreatureBook book = CreatureBook.of(world);
        if (!entity.isDead && m.creature.getHealth() > 0) {
            // Only its land unloads.
            book.isAt(entity.getUniqueID(), m.mark, entity.chunkCoordX, entity.chunkCoordZ);
            return;
        }
        book.forget(entity.getUniqueID());
        boolean taken = m.creature.getHealth() > 0 && entity instanceof IMob && world.getDifficulty() == EnumDifficulty.PEACEFUL;
        news.happened(m.creature, m.mark, taken ? CreatureBook.Event.TAKEN : CreatureBook.Event.GONE);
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
