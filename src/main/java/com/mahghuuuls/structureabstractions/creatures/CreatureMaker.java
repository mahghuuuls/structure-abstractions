package com.mahghuuuls.structureabstractions.creatures;

import java.util.function.Predicate;

import javax.annotation.Nullable;

import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityList;
import net.minecraft.entity.EntityLiving;
import net.minecraft.inventory.EntityEquipmentSlot;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraftforge.common.util.Constants;
import net.minecraftforge.event.ForgeEventFactory;

import com.mahghuuuls.structureabstractions.api.CreatureEntry;
import com.mahghuuuls.structureabstractions.definition.CreatureContents;

/**
 * Makes one creature ready to join the world. The order of the steps is what gives it the stats
 * of the pack: other mods work stats out at the special spawn event, in the creature's normal
 * start, when an item is put into a slot, when it joins, or at its first tick, and each of these
 * must see the author's data or come after it. So nothing is written on a creature after it
 * joined, and the author's data is not read a second time. Partners that its normal start put into
 * the world itself are only told to stay.
 */
final class CreatureMaker {

    /** Key in the creature's own mod data that says which place it came from. Owned here. */
    static final String MARK = "StructureAbstractionsCreature";

    private static final String HEALTH = "Health";

    private CreatureMaker() {
    }

    /**
     * Makes the next creature of a place, not yet in the world.
     *
     * @param fits   asked with the creature on its spot before its normal start, which can already put a partner into the world
     * @param number the number of this arrival
     * @return the creature, or null when it does not fit
     */
    @Nullable
    static EntityLiving make(World world, SavedPlace place, CreatureContents.Creature what, int group, int index, int number, Predicate<EntityLiving> fits) {
        CreatureEntry entry = what.entry();
        Entity made = EntityList.createEntityByIDFromName(entry.id(), world);
        if (!(made instanceof EntityLiving)) {
            throw new IllegalStateException("the game made " + made + " for " + entry.id());
        }
        EntityLiving creature = (EntityLiving) made;
        float yaw = place.facing * 90;
        creature.setLocationAndAngles(place.x + 0.5, place.y, place.z + 0.5, yaw, 0);
        if (!fits.test(creature)) {
            return null;
        }
        if (!ForgeEventFactory.doSpecialSpawn(creature, world, (float) creature.posX, (float) creature.posY, (float) creature.posZ, null) && entry.hasExtras()) {
            creature.onInitialSpawn(world.getDifficultyForLocation(new BlockPos(creature)), null);
        }
        NBTTagCompound data = what.data();
        if (!data.isEmpty()) {
            NBTTagCompound all = creature.writeToNBT(new NBTTagCompound());
            all.merge(data);
            creature.readFromNBT(all);
        }
        // Looks useless, but mods such as Ice and Fire work out stats at the moment an item is put into a slot.
        for (EntityEquipmentSlot slot : EntityEquipmentSlot.values()) {
            creature.setItemStackToSlot(slot, creature.getItemStackFromSlot(slot));
        }
        creature.setHealth(data.hasKey(HEALTH, Constants.NBT.TAG_ANY_NUMERIC) ? data.getFloat(HEALTH) : creature.getMaxHealth());
        creature.rotationYaw = yaw;
        creature.prevRotationYaw = yaw;
        creature.setRotationYawHead(yaw);
        creature.setRenderYawOffset(yaw);
        // The normal start can add a partner, such as the chicken below a zombie or the skeleton on a spider.
        Entity lowest = creature.getLowestRidingEntity();
        stay(lowest);
        lowest.getRecursivePassengers().forEach(CreatureMaker::stay);
        creature.getEntityData().setTag(MARK, mark(world, place, group, index, number));
        return creature;
    }

    private static void stay(Entity entity) {
        if (entity instanceof EntityLiving) {
            ((EntityLiving) entity).enablePersistence();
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
