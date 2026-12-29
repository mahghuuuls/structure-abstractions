package com.mahghuuuls.structureabstractions.definition;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import javax.annotation.Nullable;

import net.minecraft.inventory.IInventory;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.tileentity.TileEntityLockableLoot;
import net.minecraft.util.ResourceLocation;

/**
 * The one answer to which blocks of a template are loot chests: those whose block data is of a kind
 * that can hold a loot table as the game's chests do. It needs no world.
 */
public final class LootChests {

    /** Markers with names that begin so are the library's own, for chests that wait for their loot. */
    public static final String RESERVED = "structureabstractions:chest";

    /** By the id of the block data: whether that kind can hold a loot table. */
    private static final Map<String, Boolean> KINDS = new HashMap<>();

    private LootChests() {
    }

    /** The loot chests of a template, in its own positions. */
    public static List<TemplateBlock> of(Template template) {
        List<TemplateBlock> chests = new ArrayList<>();
        for (TemplateBlock block : template.blocks().withData()) {
            if (isLootChest(block.tileData())) {
                chests.add(block);
            }
        }
        return chests;
    }

    /**
     * What the containers of a template hold, as the game reads it, so that an item which a mod
     * changes while it is loaded counts as what it becomes. A container of another mod that cannot
     * be looked into without a world is left out.
     */
    public static Set<Item> items(Template template) {
        Set<Item> items = new HashSet<>();
        for (TemplateBlock block : template.blocks().withData()) {
            if (block.tileData().hasKey("Items")) {
                try {
                    addItems(TileEntity.create(null, block.tileData()), items);
                } catch (RuntimeException | LinkageError e) {
                    // What it holds is then not known as the template's, so a chest with such an item keeps it.
                    continue;
                }
            }
        }
        return items;
    }

    private static void addItems(@Nullable TileEntity tile, Set<Item> items) {
        // With a loot table the slots are empty, and to look at one needs a world.
        if (!(tile instanceof IInventory) || tile instanceof TileEntityLockableLoot && ((TileEntityLockableLoot) tile).getLootTable() != null) {
            return;
        }
        IInventory inventory = (IInventory) tile;
        for (int i = 0; i < inventory.getSizeInventory(); i++) {
            ItemStack stack = inventory.getStackInSlot(i);
            if (!stack.isEmpty()) {
                items.add(stack.getItem());
            }
        }
    }

    /** The loot table that a block of a template has already, or null. */
    @Nullable
    public static ResourceLocation table(TemplateBlock chest) {
        NBTTagCompound data = chest.tileData();
        return data == null || !data.hasKey("LootTable", 8) ? null : new ResourceLocation(data.getString("LootTable"));
    }

    private static synchronized boolean isLootChest(NBTTagCompound data) {
        return KINDS.computeIfAbsent(data.getString("id"), id -> {
            NBTTagCompound plain = new NBTTagCompound();
            plain.setString("id", id);
            return TileEntity.create(null, plain) instanceof TileEntityLockableLoot;
        });
    }

    /**
     * What is wrong with a rule for a type that is built from these files.
     *
     * @return one line for each problem
     */
    static List<String> problems(LootRule rule, Collection<Template> files) {
        List<String> problems = new ArrayList<>();
        Set<String> declared = new HashSet<>();
        Set<String> atChest = new HashSet<>();
        boolean any = false;
        for (Template file : files) {
            Set<Long> chests = new HashSet<>();
            for (TemplateBlock chest : of(file)) {
                chests.add(key(chest.x(), chest.y(), chest.z()));
            }
            any |= !chests.isEmpty();
            for (Marker m : file.declarations().markers()) {
                declared.add(m.name());
                if (!rule.markers().contains(m.name())) {
                    continue;
                }
                if (chests.contains(key(m.x(), m.y(), m.z()))) {
                    atChest.add(m.name());
                } else {
                    problems.add("\"loot\" names the marker \"" + m.name() + "\", but template " + file.id() + " has no block that can hold loot at it, at "
                            + m.x() + " " + m.y() + " " + m.z());
                }
            }
        }
        for (String name : rule.markers()) {
            if (!declared.contains(name)) {
                problems.add("\"loot\" names the marker \"" + name + "\", which no template of the structure has"
                        + (declared.isEmpty() ? "; they have no markers" : "; their markers are " + String.join(", ", new java.util.TreeSet<>(declared))));
            }
        }
        if (!any && rule.markers().isEmpty()) {
            problems.add("\"loot\" gives loot to all chests, but no template of the structure has a block that can hold loot");
        }
        return problems;
    }

    /**
     * Where two loot changes for a type name different markers of one chest, in words for a note
     * to the second; null when they do not. There the first one counts while its table exists.
     */
    @Nullable
    static String sameChest(LootChange first, LootChange second, Collection<Template> files) {
        for (Template file : files) {
            Map<Long, String> named = new HashMap<>();
            for (Marker m : file.declarations().markers()) {
                if (first.rule.markers().contains(m.name())) {
                    named.put(key(m.x(), m.y(), m.z()), m.name());
                }
            }
            for (Marker m : file.declarations().markers()) {
                String other = second.rule.markers().contains(m.name()) ? named.get(key(m.x(), m.y(), m.z())) : null;
                if (other != null) {
                    return "the marker \"" + m.name() + "\" and the marker \"" + other + "\" of " + first.file + " are at the same chest, at " + m.x() + " " + m.y() + " " + m.z()
                            + " of template " + file.id() + "; there " + first.file + " goes first, as its name does, unless its loot table does not exist";
                }
            }
        }
        return null;
    }

    private static long key(int x, int y, int z) {
        return ((long) x << 40) ^ ((long) y << 20) ^ z;
    }
}
