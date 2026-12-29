package com.mahghuuuls.structureabstractions.definition;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

import javax.annotation.Nullable;

import net.minecraft.block.Block;
import net.minecraft.block.state.IBlockState;
import net.minecraft.nbt.CompressedStreamTools;
import net.minecraft.nbt.JsonToNBT;
import net.minecraft.nbt.NBTException;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagInt;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.nbt.NBTTagString;
import net.minecraft.util.ResourceLocation;

/** Template files in memory with the game's own blocks; the game must be started with Bootstrap first. */
public final class BlockFiles implements DefinitionEnvironment, TemplateFiles {

    private final Map<String, byte[]> files = new HashMap<>();
    /** How often a structure file was opened. */
    public int read;
    /** A biome that this game does not have. */
    @Nullable
    ResourceLocation missingBiome;

    /** Adds a template of the given size, filled with stone bricks but where a block "x,y,z name[property=value]" is given; "air" leaves a hole. A chest can have block data behind it, as text. */
    public BlockFiles put(String id, int sizeX, int sizeY, int sizeZ, @Nullable String sidecar, String... others) {
        Map<String, String> at = new HashMap<>();
        Map<String, String> dataAt = new HashMap<>();
        for (String other : others) {
            String[] parts = other.split(" ", 3);
            at.put(parts[0], parts[1]);
            if (parts.length == 3) {
                dataAt.put(parts[0], parts[2]);
            }
        }
        NBTTagCompound nbt = new NBTTagCompound();
        nbt.setInteger("DataVersion", 1343);
        nbt.setTag("size", ints(sizeX, sizeY, sizeZ));
        NBTTagList palette = new NBTTagList();
        NBTTagList blocks = new NBTTagList();
        Map<String, Integer> index = new HashMap<>();
        for (int y = 0; y < sizeY; y++) {
            for (int z = 0; z < sizeZ; z++) {
                for (int x = 0; x < sizeX; x++) {
                    String block = at.getOrDefault(x + "," + y + "," + z, "stonebrick");
                    if (!index.containsKey(block)) {
                        index.put(block, index.size());
                        NBTTagCompound entry = new NBTTagCompound();
                        entry.setString("Name", "minecraft:" + block.split("\\[")[0]);
                        if (block.contains("[")) {
                            NBTTagCompound properties = new NBTTagCompound();
                            for (String one : block.substring(block.indexOf('[') + 1, block.length() - 1).split(";")) {
                                properties.setTag(one.split("=")[0], new NBTTagString(one.split("=")[1]));
                            }
                            entry.setTag("Properties", properties);
                        }
                        palette.appendTag(entry);
                    }
                    NBTTagCompound entry = new NBTTagCompound();
                    entry.setTag("pos", ints(x, y, z));
                    entry.setInteger("state", index.get(block));
                    if (block.startsWith("chest")) {
                        NBTTagCompound data = new NBTTagCompound();
                        try {
                            data = JsonToNBT.getTagFromJson(dataAt.getOrDefault(x + "," + y + "," + z, "{}"));
                        } catch (NBTException e) {
                            throw new IllegalArgumentException(e);
                        }
                        if (!data.hasKey("id")) {
                            data.setString("id", "minecraft:chest");
                        }
                        entry.setTag("nbt", data);
                    }
                    if (block.startsWith("skull")) {
                        NBTTagCompound data = new NBTTagCompound();
                        data.setString("id", "minecraft:skull");
                        data.setByte("Rot", (byte) 3);
                        entry.setTag("nbt", data);
                    }
                    if (block.startsWith("standing_sign")) {
                        NBTTagCompound data = new NBTTagCompound();
                        data.setString("id", "minecraft:sign");
                        for (int line = 1; line <= 4; line++) {
                            data.setString("Text" + line, "{\"text\":\"line " + line + "\"}");
                        }
                        entry.setTag("nbt", data);
                    }
                    blocks.appendTag(entry);
                }
            }
        }
        nbt.setTag("palette", palette);
        nbt.setTag("blocks", blocks);
        nbt.setTag("entities", new NBTTagList());
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try {
            CompressedStreamTools.writeCompressed(nbt, out);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        ResourceLocation name = new ResourceLocation(id);
        files.put(place(name, STRUCTURE), out.toByteArray());
        files.remove(place(name, SIDECAR));
        if (sidecar != null) {
            files.put(place(name, SIDECAR), sidecar.getBytes(StandardCharsets.UTF_8));
        }
        return this;
    }

    public void remove(String id) {
        files.remove(place(new ResourceLocation(id), STRUCTURE));
    }

    private static NBTTagList ints(int... values) {
        NBTTagList list = new NBTTagList();
        for (int v : values) {
            list.appendTag(new NBTTagInt(v));
        }
        return list;
    }

    /** What reading a template of these files gives. */
    TemplateReader.Result load(String id) {
        return TemplateReader.load(new ResourceLocation(id), this, this);
    }

    @Override
    public InputStream open(ResourceLocation template, String ending) {
        byte[] bytes = files.get(place(template, ending));
        read += ending.equals(STRUCTURE) ? 1 : 0;
        return bytes == null ? null : new ByteArrayInputStream(bytes);
    }

    @Override
    public String place(ResourceLocation template, String ending) {
        return "memory/" + template.getNamespace() + "/" + template.getPath() + ending;
    }

    @Override
    public NBTTagCompound updateStructureNbt(NBTTagCompound nbt) {
        return nbt;
    }

    @Override
    @Nullable
    public IBlockState resolveBlock(String name, Map<String, String> properties) {
        Block block = Block.getBlockFromName(name);
        if (block == null) {
            return null;
        }
        return ForgeDefinitionEnvironment.withProperties(block, properties);
    }

    @Override
    public boolean isAir(IBlockState state) {
        return state.getMaterial() == net.minecraft.block.material.Material.AIR;
    }

    @Override
    public boolean hasTileEntity(IBlockState state) {
        return state.getBlock().hasTileEntity(state);
    }

    @Override
    public boolean biomeExists(ResourceLocation biome) {
        return !biome.equals(missingBiome) && !biome.getNamespace().equals("missing");
    }

    @Override
    public boolean biomeTypeExists(String typeName) {
        return true;
    }

    @Override
    public String dimensionType(int dimension) {
        return null;
    }

    @Override
    public boolean dimensionTypeExists(String name) {
        return true;
    }

    @Override
    public String lootTableProblem(ResourceLocation table, String json) {
        return com.mahghuuuls.structureabstractions.generation.OwnLootTables.problem(table, json);
    }

    /** The game's creatures are there, those of "gone" are not. */
    @Override
    public CreatureKind creatureKind(ResourceLocation id) {
        return !id.getNamespace().equals("minecraft") ? CreatureKind.UNKNOWN
                : id.getPath().equals("armor_stand") || id.getPath().equals("item_frame") ? CreatureKind.OTHER : CreatureKind.CREATURE;
    }
}
