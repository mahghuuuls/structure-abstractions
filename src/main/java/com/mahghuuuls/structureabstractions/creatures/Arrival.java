package com.mahghuuuls.structureabstractions.creatures;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;

import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLiving;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

/**
 * One creature on its way into the world, with all that comes along: its riders, and the partners
 * that normal starts put into the world on their own, such as the chicken below a small zombie or
 * the kittens of an ocelot. Without the creature nothing of it stays. A rider that the game or
 * another mod refuses is left out alone; {@link #isWhole} tells that.
 */
final class Arrival {

    /** A height without blocks, where the game never asks for a chunk. */
    private static final double BELOW_THE_WORLD = -1000;

    final World world;
    private final double middleX;
    private final double middleZ;
    private EntityLiving creature;
    /** What joined the world while this arrival was made. */
    private final Set<Entity> partners = Collections.newSetFromMap(new IdentityHashMap<>());
    private boolean whole = true;

    Arrival(World world, SavedPlace place) {
        this.world = world;
        this.middleX = (place.x & ~15) + 8;
        this.middleZ = (place.z & ~15) + 8;
    }

    /** The creature that the author named. */
    EntityLiving creature() {
        return creature;
    }

    void creature(EntityLiving made) {
        creature = made;
    }

    /** Told of each entity that joins a world. */
    void joined(Entity entity) {
        // What comes with its saved land is in a chunk already. Another mod can load land while it makes or refuses a creature.
        if (entity.world == world && !entity.addedToChunk) {
            partners.add(entity);
        }
    }

    /** Gets the creature down from a mount that was in the world before: a normal start can seat a small zombie on any chicken nearby. */
    void leaveStranger() {
        Entity mount = creature.getRidingEntity();
        if (mount != null && mount.addedToChunk && !partners.contains(mount)) {
            letDown(creature);
        }
    }

    /**
     * Gets an entity down from what it rides; it stays where it sat. The game itself looks for a
     * free place beside the mount, which can load land, and puts the rider into that chunk, also
     * when it never joined the world; it would be saved there and count as arrived. So both are
     * below the middle of the place's chunk for that moment: that chunk is loaded, and there is
     * nothing to look at. Listeners of the mount event see them there.
     */
    private void letDown(Entity rider) {
        Entity mount = rider.getRidingEntity();
        if (mount == null) {
            return;
        }
        boolean there = rider.addedToChunk;
        double x = rider.posX;
        double y = rider.posY;
        double z = rider.posZ;
        double mountX = mount.posX;
        double mountY = mount.posY;
        double mountZ = mount.posZ;
        try {
            mount.setPosition(middleX, BELOW_THE_WORLD, middleZ);
            rider.setPosition(middleX, BELOW_THE_WORLD, middleZ);
            rider.dismountRidingEntity();
        } finally {
            mount.setPosition(mountX, mountY, mountZ);
            rider.setPosition(x, y, z);
            if (!there && rider.addedToChunk) {
                world.getChunk(rider.chunkCoordX, rider.chunkCoordZ).removeEntity(rider);
                rider.addedToChunk = false;
            }
        }
    }

    boolean has(Entity entity) {
        return partners.contains(entity) || entity.isRidingSameEntity(creature);
    }

    /** What stands on the ground: the creature, or what it rides. */
    Entity lowest() {
        return creature.getLowestRidingEntity();
    }

    /** The creature with what it rides and all riders, the lowest first. */
    List<Entity> bodies() {
        List<Entity> all = new ArrayList<>();
        all.add(lowest());
        all.addAll(lowest().getRecursivePassengers());
        return all;
    }

    /** Puts everything on the middle of the spot, each rider on its seat. */
    void moveTo(BlockPos spot) {
        Entity lowest = lowest();
        lowest.setLocationAndAngles(spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5, lowest.rotationYaw, lowest.rotationPitch);
        seat(lowest());
    }

    /** Puts each rider on its seat, where the game puts it only at the next tick. */
    private static void seat(Entity mount) {
        for (Entity rider : mount.getPassengers()) {
            mount.updatePassenger(rider);
            rider.setLocationAndAngles(rider.posX, rider.posY, rider.posZ, rider.rotationYaw, rider.rotationPitch);
            seat(rider);
        }
    }

    /** Lets everything join that has not joined yet; what the game or another mod refuses is let down and left out. */
    void join() {
        // Partners belong to the structure too; only their staying is touched after they joined.
        partners.forEach(Arrival::stay);
        bodies().forEach(Arrival::stay);
        if (world.spawnEntity(creature)) {
            for (Entity rider : creature.getRecursivePassengers()) {
                if (!rider.addedToChunk) {
                    world.spawnEntity(rider);
                }
            }
        }
    }

    /** Lets down everything that did not get into the world, and when the creature is not there, takes out all that came along. */
    void settleUp() {
        boolean settled = false;
        try {
            if (isThere()) {
                leaveRefused();
                settled = true;
            }
        } finally {
            if (!settled) {
                giveUp();
            }
        }
    }

    /** Takes the riders that the game or another mod refused from their mounts. */
    private void leaveRefused() {
        for (Entity body : bodies()) {
            if (!isIn(body)) {
                whole = false;
                body.setDead(); // first, so that the game never adds it with its mount when another mod keeps it seated
                new ArrayList<>(body.getPassengers()).forEach(this::letDown);
                letDown(body);
            }
        }
    }

    /**
     * Nothing of this arrival stays. Also when a rider cannot be let down: on a living mount the
     * game would try that again in the next tick, and an error there stops the server.
     */
    private void giveUp() {
        // First of all, so that none stays when another mod fails at one of the next steps.
        partners.forEach(Entity::setDead);
        if (creature != null) {
            creature.setDead();
            bodies().forEach(this::letDown);
        }
        takeOut(partners);
    }

    /** Whether the creature is in the world and lives. */
    boolean isThere() {
        return creature != null && isIn(creature);
    }

    /** Another mod can also take a creature out while it joins, without refusing it; the game then still adds it and forgets it a tick later. */
    private static boolean isIn(Entity entity) {
        return entity.addedToChunk && !entity.isDead;
    }

    /** Whether every rider that the author wanted came too. Says so only after {@link #settleUp}. */
    boolean isWhole() {
        return whole;
    }

    /** To be called when a rider of the author could not get on. */
    void leftOneOut() {
        whole = false;
    }

    /** Gets a rider down from the mount that its own normal start gave it, and takes this mount out again. */
    void leave(Entity rider) {
        Entity mount = rider.getRidingEntity();
        letDown(rider);
        if (partners.remove(mount)) {
            world.removeEntity(mount);
        }
    }

    /** Lets these down with their riders, and takes those of them that are partners out of the world again. */
    void takeOut(Collection<? extends Entity> some) {
        for (Entity entity : new ArrayList<>(some)) {
            new ArrayList<>(entity.getPassengers()).forEach(this::letDown);
            letDown(entity);
            if (partners.remove(entity)) {
                world.removeEntity(entity);
            }
        }
    }

    private static void stay(Entity entity) {
        if (entity instanceof EntityLiving) {
            ((EntityLiving) entity).enablePersistence();
        }
    }
}
