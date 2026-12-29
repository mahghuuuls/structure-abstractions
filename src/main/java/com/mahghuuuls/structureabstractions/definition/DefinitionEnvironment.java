package com.mahghuuuls.structureabstractions.definition;

import java.util.Map;

import javax.annotation.Nullable;

import net.minecraft.block.state.IBlockState;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.ResourceLocation;

/**
 * What loading definitions needs from the running game: the block, biome and creature registries and the
 * save-format updater. Separated so loading can be tested without a game. Template files come from
 * {@link TemplateFiles}.
 */
public interface DefinitionEnvironment {

    /** Brings structure NBT written by an older game version up to date. */
    NBTTagCompound updateStructureNbt(NBTTagCompound nbt);

    /**
     * Resolves a block name and properties to a block state.
     *
     * @return the state, or null when the block is not registered
     * @throws IllegalArgumentException when a property or value does not exist for that block
     */
    @Nullable
    IBlockState resolveBlock(String name, Map<String, String> properties);

    /**
     * Whether the state is air, such as captured air in a template made with a structure block.
     * Air is kept in the template but never written. A mod block whose material is air (an
     * invisible light block, for example) counts as air too and is not placed.
     */
    boolean isAir(IBlockState state);

    /** Whether the state's block keeps tile entity data. */
    boolean hasTileEntity(IBlockState state);

    boolean biomeExists(ResourceLocation biome);

    boolean biomeTypeExists(String typeName);

    /** The name of the type of a dimension, or null when no dimension has that number. */
    @Nullable
    String dimensionType(int dimension);

    boolean dimensionTypeExists(String name);

    /** Why the game cannot read this text as the loot table of that name, or null when it can. */
    @Nullable
    String lootTableProblem(ResourceLocation table, String json);

    /** What an id names among the entities of the game and its mods. */
    enum CreatureKind {
        /** A living creature with its own behavior. */
        CREATURE,
        /** Something else, such as an item frame or a boat. */
        OTHER,
        /** Nothing: no mod registers it. */
        UNKNOWN
    }

    CreatureKind creatureKind(ResourceLocation id);
}
