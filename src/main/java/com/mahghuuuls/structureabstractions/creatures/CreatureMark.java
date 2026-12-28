package com.mahghuuuls.structureabstractions.creatures;

import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLiving;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraftforge.common.util.Constants;

/** What a creature carries in its own mod data to say which place it came from, and as which arrival. Immutable. */
final class CreatureMark {

    /** Key in the creature's mod data. Owned here. */
    static final String KEY = "StructureAbstractionsCreature";

    final int dimension;
    final long placement;
    final String place;
    /** The chunk of its place. */
    final int chunkX;
    final int chunkZ;
    /** The number of its arrival, counted by its place from 0. */
    final int number;
    final int group;
    /** Which creature of the group it is. */
    final int creature;

    private CreatureMark(int dimension, long placement, String place, int chunkX, int chunkZ, int number, int group, int creature) {
        this.dimension = dimension;
        this.placement = placement;
        this.place = place;
        this.chunkX = chunkX;
        this.chunkZ = chunkZ;
        this.number = number;
        this.group = group;
        this.creature = creature;
    }

    static CreatureMark of(int dimension, SavedPlace place, int number, int group, int creature) {
        return new CreatureMark(dimension, place.placement, place.name, place.x >> 4, place.z >> 4, number, group, creature);
    }

    static boolean isOn(Entity entity) {
        return entity instanceof EntityLiving && entity.getEntityData().hasKey(KEY, Constants.NBT.TAG_COMPOUND);
    }

    void putOn(EntityLiving entity) {
        entity.getEntityData().setTag(KEY, write());
    }

    NBTTagCompound write() {
        NBTTagCompound t = new NBTTagCompound();
        t.setInteger("dimension", dimension);
        t.setLong("placement", placement);
        t.setString("place", place);
        t.setIntArray("chunk", new int[] { chunkX, chunkZ });
        t.setInteger("number", number);
        t.setInteger("group", group);
        t.setInteger("creature", creature);
        return t;
    }

    static CreatureMark read(EntityLiving entity) {
        return read(entity.getEntityData().getCompoundTag(KEY));
    }

    static CreatureMark read(NBTTagCompound t) {
        int[] chunk = t.getIntArray("chunk");
        return new CreatureMark(t.getInteger("dimension"), t.getLong("placement"), t.getString("place"), chunk.length == 2 ? chunk[0] : 0, chunk.length == 2 ? chunk[1] : 0,
                t.getInteger("number"), t.getInteger("group"), t.getInteger("creature"));
    }
}
