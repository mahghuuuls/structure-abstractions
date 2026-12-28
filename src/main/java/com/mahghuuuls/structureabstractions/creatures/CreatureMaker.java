package com.mahghuuuls.structureabstractions.creatures;

import java.util.HashSet;
import java.util.Set;
import java.util.function.Predicate;

import javax.annotation.Nullable;

import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityList;
import net.minecraft.entity.EntityLiving;
import net.minecraft.entity.SharedMonsterAttributes;
import net.minecraft.entity.ai.attributes.AttributeModifier;
import net.minecraft.entity.ai.attributes.IAttributeInstance;
import net.minecraft.inventory.EntityEquipmentSlot;
import net.minecraft.nbt.NBTBase;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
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
 * must see the author's data or come after it. So the author's numbers are written twice, before
 * the event and at the end with what the event made of them, and nothing is written on a creature
 * after it joined. Partners that its normal start put into
 * the world itself are only told to stay.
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
     * Makes the next creature of a place, not yet in the world.
     *
     * @param fits   asked with the creature on its spot before its normal start, which can already put a partner into the world
     * @param number the number of this arrival
     * @return the creature, or null when it does not fit
     */
    @Nullable
    EntityLiving make(World world, SavedPlace place, CreatureContents.Creature what, int group, int index, int number, Predicate<EntityLiving> fits) {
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
        NBTTagCompound data = what.data();
        // Some mods multiply the stats here, so the author's numbers must be there already.
        NBTTagList numbers = known(creature, data.getTagList(ATTRIBUTES, Constants.NBT.TAG_COMPOUND));
        SharedMonsterAttributes.setAttributeModifiers(creature.getAttributeMap(), numbers);
        boolean taken = ForgeEventFactory.doSpecialSpawn(creature, world, (float) creature.posX, (float) creature.posY, (float) creature.posZ, null);
        numbers = asTheyAre(creature, numbers);
        if (!taken && entry.hasExtras()) {
            Set<AttributeModifier> wanted = bonuses(creature, numbers);
            creature.onInitialSpawn(world.getDifficultyForLocation(new BlockPos(creature)), null);
            keepOnly(creature, numbers, wanted); // not later: reading the data gives a small zombie its own speed bonus
        }
        if (!data.isEmpty()) {
            NBTTagCompound all = creature.writeToNBT(new NBTTagCompound());
            all.merge(data);
            creature.readFromNBT(all);
        }
        // Looks useless, but mods such as Ice and Fire work out stats at the moment an item is put into a slot.
        for (EntityEquipmentSlot slot : EntityEquipmentSlot.values()) {
            creature.setItemStackToSlot(slot, creature.getItemStackFromSlot(slot));
        }
        oldDragons.workOutStats(creature);
        // All of the above can have replaced the author's numbers and what the mods made of them.
        SharedMonsterAttributes.setAttributeModifiers(creature.getAttributeMap(), numbers);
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
