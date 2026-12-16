package com.mahghuuuls.structureabstractions.definition;

import java.util.HashMap;
import java.util.Map;

import net.minecraft.nbt.NBTBase;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraftforge.common.util.Constants;

/**
 * Knows which part of a block's saved data is what a player put in the block, as against its
 * settings. Vanilla's keys count for every block, since many mods use them for their containers
 * too. A key of a mod's own counts only for the blocks listed here: another mod can use the same
 * key for a setting.
 */
final class BlockContents {

    /** Vanilla's keys: inventories, loot tables, a jukebox's record. */
    private static final String[] VANILLA_KEYS = {"Items", "LootTable", "LootTableSeed", "RecordItem"};
    private static final String[] NONE = {};
    /** The keys that hold the inventory of a mod's container, by block data id. */
    private static final Map<String, String[]> CONTAINER_KEYS = new HashMap<>();
    /** The keys that hold the crafting grid of a mod's block that is not a container, by block data id. */
    private static final Map<String, String[]> GRID_KEYS = new HashMap<>();

    static {
        // The second key is where the items wait while a wall of the chest is missing.
        CONTAINER_KEYS.put("colossalchests:colossal_chest", new String[] {"items", "lastValidInventory"});
        CONTAINER_KEYS.put("colossalchests:uncolossal_chest", new String[] {"items"});
        GRID_KEYS.put("storagenetwork:tilerequest", new String[] {"matrix"});
        GRID_KEYS.put("storagenetwork:tilecontrol", new String[] {"matrix"});
    }

    private BlockContents() {
    }

    /** Removes the contents from a block's data; returns whether a key of contents was there. */
    static boolean remove(NBTTagCompound data) {
        String id = data.getString("id");
        boolean had = removeAll(data, VANILLA_KEYS);
        had |= removeAll(data, CONTAINER_KEYS.getOrDefault(id, NONE));
        had |= removeAll(data, GRID_KEYS.getOrDefault(id, NONE));
        return had;
    }

    private static boolean removeAll(NBTTagCompound data, String[] keys) {
        boolean had = false;
        for (String key : keys) {
            had |= data.hasKey(key);
            data.removeTag(key);
        }
        return had;
    }

    /** Whether the data is that of a container with a loot table or with something in its inventory. */
    static boolean filledContainer(NBTTagCompound data) {
        if (data.hasKey("LootTable") || data.getTagList("Items", Constants.NBT.TAG_COMPOUND).tagCount() > 0) {
            return true;
        }
        for (String key : CONTAINER_KEYS.getOrDefault(data.getString("id"), NONE)) {
            if (isOrHoldsItem(data.getTag(key))) {
                return true;
            }
        }
        return false;
    }

    /**
     * Whether the data holds an item (a compound with an item id and a count) anywhere inside, such
     * as an inventory under a key not known here. The block data's own id and fields are not an
     * item, and neither is an empty stack, which a mod can save for a slot or filter with nothing in it.
     */
    static boolean holdsItem(NBTTagCompound data) {
        for (String key : data.getKeySet()) {
            if (isOrHoldsItem(data.getTag(key))) {
                return true;
            }
        }
        return false;
    }

    private static boolean isOrHoldsItem(NBTBase tag) {
        if (tag instanceof NBTTagCompound) {
            NBTTagCompound c = (NBTTagCompound) tag;
            return isItem(c) || holdsItem(c);
        }
        if (tag instanceof NBTTagList) {
            NBTTagList l = (NBTTagList) tag;
            for (int i = 0; i < l.tagCount(); i++) {
                if (isOrHoldsItem(l.get(i))) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean isItem(NBTTagCompound c) {
        return c.hasKey("id", Constants.NBT.TAG_STRING) && c.hasKey("Count", Constants.NBT.TAG_ANY_NUMERIC)
                && !c.getString("id").equals("minecraft:air") && c.getLong("Count") > 0;
    }
}
