package com.mahghuuuls.structureabstractions.creatures;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.function.Consumer;

import javax.annotation.Nullable;

import net.minecraft.entity.EntityLiving;
import net.minecraft.entity.SharedMonsterAttributes;
import net.minecraft.entity.ai.attributes.IAttributeInstance;
import net.minecraft.inventory.EntityEquipmentSlot;
import net.minecraftforge.fml.common.Loader;

/**
 * The one special rule for a mod: Ice and Fire works the stats of a dragon out only up to an age
 * of 125 days, so an older one that is made ready keeps the numbers of a random younger age. Here
 * it gets the numbers of 125 days, which are the full ones of the mod's config, and keeps its age.
 * <p>
 * Nothing of that mod is needed: its class is looked up by name. When a later version no longer
 * has what the rule needs, the rule is off. The class is never searched for its methods, because
 * some of them name client classes that a dedicated server does not have.
 */
final class OldDragons {

    private static final String MOD = "iceandfire";
    private static final String DRAGON = "com.github.alexthe666.iceandfire.entity.EntityDragonBase";
    /** The last age, in ticks, at which the mod works stats out. */
    private static final int FULL_AGE = 125 * 24000;

    /** A base health that the mod never gives. */
    private static final double UNSET = -1;

    private final Consumer<String> warn;
    /** The mod's dragon, or null when the rule is off. */
    @Nullable
    private Class<?> dragon;
    private MethodHandle getAge;
    private MethodHandle setAge;

    /**
     * @param dragonClass the name of the mod's class, or null without the mod
     * @param warn        told once when the mod does not fit the rule, now or later
     */
    OldDragons(@Nullable String dragonClass, Consumer<String> warn) {
        this.warn = warn;
        if (dragonClass == null) {
            return;
        }
        try {
            Class<?> found = Class.forName(dragonClass, false, OldDragons.class.getClassLoader());
            getAge = MethodHandles.publicLookup().findVirtual(found, "getAgeInTicks", MethodType.methodType(int.class));
            setAge = MethodHandles.publicLookup().findVirtual(found, "setAgeInTicks", MethodType.methodType(void.class, int.class));
            dragon = found;
        } catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
            turnOff(e.toString());
        }
    }

    /** The rule for the mods that are loaded. */
    static OldDragons forLoadedMods(Consumer<String> warn) {
        return new OldDragons(Loader.isModLoaded(MOD) ? DRAGON : null, warn);
    }

    /** Whether the rule is on. */
    boolean isOn() {
        return dragon != null;
    }

    private void turnOff(String why) {
        dragon = null;
        warn.accept("This version of Ice and Fire is not known: its dragons older than 125 days keep the health that the mod gives them (" + why + ")");
    }

    /** Gives an old dragon its full stats; does nothing for any other creature. */
    void workOutStats(EntityLiving creature) {
        if (dragon == null || !dragon.isInstance(creature)) {
            return;
        }
        try {
            int age = (int) getAge.invoke(creature);
            if (age > FULL_AGE) {
                IAttributeInstance health = creature.getEntityAttribute(SharedMonsterAttributes.MAX_HEALTH);
                double before = health.getBaseValue();
                health.setBaseValue(UNSET);
                setAge.invoke(creature, FULL_AGE);
                // The mod works the stats out whenever an item is put into a slot.
                creature.setItemStackToSlot(EntityEquipmentSlot.HEAD, creature.getItemStackFromSlot(EntityEquipmentSlot.HEAD));
                setAge.invoke(creature, age);
                if (health.getBaseValue() == UNSET) {
                    health.setBaseValue(before);
                    turnOff("it does not work the stats out when an item is put into a slot");
                }
            }
        } catch (RuntimeException | Error e) {
            throw e;
        } catch (Throwable e) {
            throw new IllegalStateException("the stats of a dragon could not be worked out", e);
        }
    }
}
