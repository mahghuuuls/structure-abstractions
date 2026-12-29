package com.mahghuuuls.structureabstractions.definition;

import net.minecraft.util.ResourceLocation;

/** What one loot change file says: other loot for the chests of a structure type, whoever registered the type. Immutable. */
public final class LootChange {

    /** The file with the folders it lies in, seen from the pack template folder. */
    public final String file;
    public final ResourceLocation type;
    public final LootRule rule;

    LootChange(String file, ResourceLocation type, LootRule rule) {
        this.file = file;
        this.type = type;
        this.rule = rule;
    }
}
