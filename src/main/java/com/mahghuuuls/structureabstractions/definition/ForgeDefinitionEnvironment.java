package com.mahghuuuls.structureabstractions.definition;

import java.io.InputStream;
import java.util.Map;

import javax.annotation.Nullable;

import com.google.common.base.Optional;

import net.minecraft.block.Block;
import net.minecraft.block.material.Material;
import net.minecraft.block.properties.IProperty;
import net.minecraft.block.state.IBlockState;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.datafix.FixTypes;
import net.minecraftforge.common.BiomeDictionary;
import net.minecraftforge.fml.common.FMLCommonHandler;
import net.minecraftforge.fml.common.registry.ForgeRegistries;

/** The running game's template files, registries and save-format updater. */
public final class ForgeDefinitionEnvironment implements DefinitionEnvironment {

    @Nullable
    @Override
    public InputStream open(String resourcePath) {
        return ForgeDefinitionEnvironment.class.getClassLoader().getResourceAsStream(resourcePath);
    }

    @Override
    public NBTTagCompound updateStructureNbt(NBTTagCompound nbt) {
        return FMLCommonHandler.instance().getDataFixer().process(FixTypes.STRUCTURE, nbt);
    }

    @Nullable
    @Override
    public IBlockState resolveBlock(String name, Map<String, String> properties) {
        ResourceLocation id = new ResourceLocation(name);
        if (!ForgeRegistries.BLOCKS.containsKey(id)) {
            return null;
        }
        Block block = ForgeRegistries.BLOCKS.getValue(id);
        IBlockState state = block.getDefaultState();
        for (Map.Entry<String, String> entry : properties.entrySet()) {
            IProperty<?> property = block.getBlockState().getProperty(entry.getKey());
            if (property == null) {
                throw new IllegalArgumentException("property " + entry.getKey() + " does not exist");
            }
            state = withValue(state, property, entry.getValue());
        }
        return state;
    }

    private static <T extends Comparable<T>> IBlockState withValue(IBlockState state, IProperty<T> property, String value) {
        Optional<T> parsed = property.parseValue(value);
        if (!parsed.isPresent()) {
            throw new IllegalArgumentException("property " + property.getName() + " has no value " + value);
        }
        return state.withProperty(property, parsed.get());
    }

    @Override
    public boolean isAir(IBlockState state) {
        return state.getMaterial() == Material.AIR;
    }

    @Override
    public boolean hasTileEntity(IBlockState state) {
        return state.getBlock().hasTileEntity(state);
    }

    @Override
    public boolean biomeExists(ResourceLocation biome) {
        return ForgeRegistries.BIOMES.containsKey(biome);
    }

    @Override
    public boolean biomeTypeExists(String typeName) {
        for (BiomeDictionary.Type type : BiomeDictionary.Type.getAll()) {
            if (type.getName().equalsIgnoreCase(typeName)) {
                return true;
            }
        }
        return false;
    }
}
