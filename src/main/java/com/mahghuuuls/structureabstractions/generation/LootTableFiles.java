package com.mahghuuuls.structureabstractions.generation;

import net.minecraft.util.ResourceLocation;

import javax.annotation.Nullable;
import java.io.File;

/** Looks for loot tables where the game looks, without asking it: it would answer a missing one with an empty table and a warning. */
final class LootTableFiles {

    private LootTableFiles() {
    }

    /**
     * Who has a table of this name, in words for a message: the world, or the game or a mod; null
     * when nobody has.
     *
     * @param worldTables the folder for loot tables of a world, or null when there is no world
     */
    @Nullable
    static String owner(@Nullable File worldTables, ResourceLocation table) {
        if (table.getPath().contains(".")) {
            // The game takes no such name.
            return null;
        }
        String file = table.getPath() + ".json";
        if (worldTables != null && new File(new File(worldTables, table.getNamespace()), file).isFile()) {
            return "this world";
        }
        return LootTableFiles.class.getResource("/assets/" + table.getNamespace() + "/loot_tables/" + file) != null ? "the game or a mod" : null;
    }
}
