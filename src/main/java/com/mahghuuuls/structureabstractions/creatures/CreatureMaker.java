package com.mahghuuuls.structureabstractions.creatures;

import java.util.HashSet;
import java.util.Set;

import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityAgeable;
import net.minecraft.entity.EntityList;
import net.minecraft.entity.EntityLiving;
import net.minecraft.entity.SharedMonsterAttributes;
import net.minecraft.entity.ai.attributes.AttributeModifier;
import net.minecraft.entity.ai.attributes.IAttributeInstance;
import net.minecraft.inventory.EntityEquipmentSlot;
import net.minecraft.nbt.NBTBase;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraftforge.common.util.Constants;
import net.minecraftforge.event.ForgeEventFactory;

import com.mahghuuuls.structureabstractions.definition.CreatureBody;
import com.mahghuuuls.structureabstractions.definition.CreatureContents;

/**
 * Makes one creature ready to join the world. The order of the steps is what gives it the stats
 * of the pack: other mods work stats out at the special spawn event, in the creature's normal
 * start, when an item is put into a slot, when it joins, or at its first tick, and each of these
 * must see the author's data or come after it. So the author's numbers are written twice, before
 * the event and at the end with what the event made of them, and nothing is written on a creature
 * after it joined.
 */
final class CreatureMaker {

    /** Key in the creature's own mod data that says which place it came from. Owned here. */
    static final String MARK = "StructureAbstractionsCreature";

    private static final String HEALTH = "Health";

    private static final String ATTRIBUTES = "Attributes";

    private final OldDragons oldDragons;

    CreatureMaker(OldDragons oldDragons) {
        this.oldDragons = oldDragons;
    }

    /**
     * Makes the next creature of a place with its riders, not yet in the world.
     *
     * @param arrival gets the creature; what its normal start puts into the world must be told to it
     * @param number  the number of this arrival
     * @return false when there is no room for it
     */
    boolean make(Arrival arrival, SavedPlace place, CreatureContents.Creature what, int group, int index, int number, RoomFinder room) {
        World world = arrival.world;
        CreatureBody body = what.body();
        // Asked before its normal start, which can already put partners into the world.
        Arrival sample = new Arrival(world, place);
        EntityLiving measured = create(world, body.id());
        measured.setPosition(place.x + 0.5, place.y, place.z + 0.5);
        // Also without data: a slime has no size of its own before it was read once.
        readWith(measured, body.data());
        fitAge(measured);
        sample.creature(measured);
        BlockPos spot = room.settle(sample);
        if (spot == null) {
            return false;
        }
        EntityLiving creature = create(world, body.id());
        arrival.creature(creature);
        makeReady(creature, measured.posX, measured.posY, measured.posZ, place.facing * 90, body.data(), what.entry().hasExtras());
        arrival.leaveStranger();
        addRiders(arrival, creature, body, what.entry().hasExtras());
        // A creature that grew in its normal start is not on the middle of its spot any more. It keeps that spot when it can, because some remember their first one.
        arrival.moveTo(spot);
        if (!room.isGood(arrival) && room.settle(arrival) == null) {
            return false;
        }
        creature.getEntityData().setTag(MARK, mark(world, place, group, index, number));
        return true;
    }

    private static EntityLiving create(World world, ResourceLocation id) {
        Entity made = EntityList.createEntityByIDFromName(id, world);
        if (!(made instanceof EntityLiving)) {
            throw new IllegalStateException("the game made " + made + " for " + id);
        }
        return (EntityLiving) made;
    }

    private void makeReady(EntityLiving creature, double x, double y, double z, float yaw, NBTTagCompound data, boolean extras) {
        World world = creature.world;
        creature.setLocationAndAngles(x, y, z, yaw, 0);
        // Some mods multiply the stats here, so the author's numbers must be there already.
        NBTTagList numbers = known(creature, data.getTagList(ATTRIBUTES, Constants.NBT.TAG_COMPOUND));
        SharedMonsterAttributes.setAttributeModifiers(creature.getAttributeMap(), numbers);
        boolean taken = ForgeEventFactory.doSpecialSpawn(creature, world, (float) creature.posX, (float) creature.posY, (float) creature.posZ, null);
        numbers = asTheyAre(creature, numbers);
        if (!taken && extras) {
            Set<AttributeModifier> wanted = bonuses(creature, numbers);
            creature.onInitialSpawn(world.getDifficultyForLocation(new BlockPos(creature)), null);
            keepOnly(creature, numbers, wanted); // not later: reading the data gives a small zombie its own speed bonus
        }
        addData(creature, data);
        // Looks useless, but mods such as Ice and Fire work out stats at the moment an item is put into a slot.
        for (EntityEquipmentSlot slot : EntityEquipmentSlot.values()) {
            creature.setItemStackToSlot(slot, creature.getItemStackFromSlot(slot));
        }
        oldDragons.workOutStats(creature);
        // All of the above can have replaced the author's numbers and what the mods made of them.
        SharedMonsterAttributes.setAttributeModifiers(creature.getAttributeMap(), numbers);
        creature.setHealth(data.hasKey(HEALTH, Constants.NBT.TAG_ANY_NUMERIC) ? data.getFloat(HEALTH) : creature.getMaxHealth());
        fitAge(creature);
        creature.rotationYaw = yaw;
        creature.prevRotationYaw = yaw;
        creature.setRotationYawHead(yaw);
        creature.setRenderYawOffset(yaw);
    }

    /** The author's numbers that this kind of creature has. */
    private static NBTTagList known(EntityLiving creature, NBTTagList written) {
        NBTTagList out = new NBTTagList();
        for (int i = 0; i < written.tagCount(); i++) {
            if (creature.getAttributeMap().getAttributeInstanceByName(written.getCompoundTagAt(i).getString("Name")) != null) {
                out.appendTag(written.getCompoundTagAt(i));
            }
        }
        return out;
    }

    /** The same numbers with the values that the creature has now. */
    private static NBTTagList asTheyAre(EntityLiving creature, NBTTagList numbers) {
        Set<String> names = new HashSet<>();
        numbers.forEach(n -> names.add(((NBTTagCompound) n).getString("Name")));
        NBTTagList out = new NBTTagList();
        SharedMonsterAttributes.writeBaseAttributeMapToNBT(creature.getAttributeMap()).forEach(n -> {
            if (names.contains(((NBTTagCompound) n).getString("Name"))) {
                out.appendTag(n);
            }
        });
        return out;
    }

    /** What is added to the author's numbers now. */
    private static Set<AttributeModifier> bonuses(EntityLiving creature, NBTTagList numbers) {
        Set<AttributeModifier> out = new HashSet<>();
        numbers.forEach(n -> out.addAll(numberOf(creature, n).getModifiers()));
        return out;
    }

    /** Takes everything else away that was added to the author's numbers: some zombies are leaders by chance, with up to five times the health. */
    private static void keepOnly(EntityLiving creature, NBTTagList numbers, Set<AttributeModifier> wanted) {
        for (AttributeModifier bonus : bonuses(creature, numbers)) {
            if (!wanted.contains(bonus)) {
                numbers.forEach(n -> numberOf(creature, n).removeModifier(bonus));
            }
        }
    }

    private static IAttributeInstance numberOf(EntityLiving creature, NBTBase number) {
        return creature.getAttributeMap().getAttributeInstanceByName(((NBTTagCompound) number).getString("Name"));
    }

    private static void addData(EntityLiving creature, NBTTagCompound data) {
        if (!data.isEmpty()) {
            readWith(creature, data);
        }
    }

    private static void readWith(EntityLiving creature, NBTTagCompound data) {
        NBTTagCompound all = creature.writeToNBT(new NBTTagCompound());
        all.merge(data);
        creature.readFromNBT(all);
    }

    /** Gives a creature that grows its size now; some, such as the dragons of Ice and Fire, take it only when they already live. */
    private static void fitAge(EntityLiving creature) {
        if (creature instanceof EntityAgeable) {
            ((EntityAgeable) creature).setScaleForAge(creature.isChild());
        }
    }

    /** Seats the author's riders, each made like the creature itself. They take the place of what a normal start seated there. */
    private void addRiders(Arrival arrival, EntityLiving mount, CreatureBody body, boolean extras) {
        if (body.riders().isEmpty()) {
            return;
        }
        arrival.takeOut(mount.getPassengers());
        for (CreatureBody seated : body.riders()) {
            EntityLiving rider = create(arrival.world, seated.id());
            makeReady(rider, mount.posX, mount.posY, mount.posZ, mount.rotationYaw, seated.data(), extras);
            if (rider.isRiding()) {
                arrival.leave(rider);
            }
            if (rider.startRiding(mount, true)) {
                addRiders(arrival, rider, seated, extras);
            } else {
                arrival.leftOneOut();
            }
        }
    }

    private static NBTTagCompound mark(World world, SavedPlace place, int group, int index, int number) {
        NBTTagCompound t = new NBTTagCompound();
        t.setInteger("dimension", world.provider.getDimension());
        t.setLong("placement", place.placement);
        t.setString("place", place.name);
        t.setIntArray("chunk", new int[] { place.x >> 4, place.z >> 4 });
        t.setInteger("number", number);
        t.setInteger("group", group);
        t.setInteger("creature", index);
        return t;
    }
}
