package com.mahghuuuls.structureabstractions.definition;

import java.io.IOException;
import java.io.InputStream;
import java.util.Map;

import javax.annotation.Nullable;

import net.minecraft.block.state.IBlockState;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.ResourceLocation;

/**
 * What loading definitions needs from the running game: template files, the block and biome
 * registries, and the save-format updater. Separated so loading can be tested without a game.
 */
public interface DefinitionEnvironment {

    /** Opens a resource such as {@code assets/<namespace>/structures/<path>.nbt}, or returns null when absent. */
    @Nullable
    InputStream open(String resourcePath) throws IOException;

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
}
