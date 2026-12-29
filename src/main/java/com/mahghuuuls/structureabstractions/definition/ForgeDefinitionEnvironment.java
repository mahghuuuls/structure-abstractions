package com.mahghuuuls.structureabstractions.definition;

import java.util.Collection;
import java.util.Map;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.stream.Collectors;

import javax.annotation.Nullable;

import com.google.common.base.Optional;

import net.minecraft.block.Block;
import net.minecraft.block.material.Material;
import net.minecraft.block.properties.IProperty;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.EntityLiving;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.datafix.FixTypes;
import net.minecraft.world.DimensionType;
import net.minecraftforge.common.BiomeDictionary;
import net.minecraftforge.common.DimensionManager;
import net.minecraftforge.fml.common.FMLCommonHandler;
import net.minecraftforge.fml.common.registry.EntityEntry;
import net.minecraftforge.fml.common.registry.ForgeRegistries;

/** The running game's registries and save-format updater. */
public final class ForgeDefinitionEnvironment implements DefinitionEnvironment {

    private final BiFunction<ResourceLocation, String, String> lootProblem;

    /** @param lootProblem why the game cannot read a text as the loot table of a name, or null when it can */
    public ForgeDefinitionEnvironment(BiFunction<ResourceLocation, String, String> lootProblem) {
        this.lootProblem = lootProblem;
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
        return withProperties(ForgeRegistries.BLOCKS.getValue(id), properties);
    }

    /** @throws IllegalArgumentException for a property or a value that the block does not have; the message says which it has */
    static IBlockState withProperties(Block block, Map<String, String> properties) {
        IBlockState state = block.getDefaultState();
        for (Map.Entry<String, String> entry : properties.entrySet()) {
            IProperty<?> property = block.getBlockState().getProperty(entry.getKey());
            if (property == null) {
                throw new IllegalArgumentException("it has no property " + StrictJson.shown(entry.getKey()) + "; it has "
                        + words(block.getBlockState().getProperties(), IProperty::getName));
            }
            state = withValue(state, property, entry.getValue());
        }
        return state;
    }

    private static <T extends Comparable<T>> IBlockState withValue(IBlockState state, IProperty<T> property, String value) {
        Optional<T> parsed = property.parseValue(value);
        if (!parsed.isPresent()) {
            throw new IllegalArgumentException("its property " + property.getName() + " has no value " + StrictJson.shown(value) + "; it can be "
                    + words(property.getAllowedValues(), property::getName));
        }
        return state.withProperty(property, parsed.get());
    }

    private static <T> String words(Collection<T> all, Function<T, String> name) {
        return all.isEmpty() ? "none" : all.stream().map(name).sorted().collect(Collectors.joining(", "));
    }

    @Override
    public boolean isAir(IBlockState state) {
        return state.getMaterial() == Material.AIR;
    }

    @Override
    public boolean hasTileEntity(IBlockState state) {
        return state.getBlock().hasTileEntity(state);
    }

    @Nullable
    @Override
    public String lootTableProblem(ResourceLocation table, String json) {
        return lootProblem.apply(table, json);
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

    @Nullable
    @Override
    public String dimensionType(int dimension) {
        return DimensionManager.isDimensionRegistered(dimension) ? DimensionManager.getProviderType(dimension).getName() : null;
    }

    @Override
    public boolean dimensionTypeExists(String name) {
        for (DimensionType type : DimensionManager.getRegisteredDimensions().keySet()) {
            if (type.getName().equals(name)) {
                return true;
            }
        }
        return false;
    }

    @Override
    public CreatureKind creatureKind(ResourceLocation id) {
        EntityEntry entry = ForgeRegistries.ENTITIES.getValue(id);
        return entry == null ? CreatureKind.UNKNOWN : EntityLiving.class.isAssignableFrom(entry.getEntityClass()) ? CreatureKind.CREATURE : CreatureKind.OTHER;
    }
}
