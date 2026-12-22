package com.mahghuuuls.structureabstractions.definition;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import javax.annotation.Nullable;

import com.mahghuuuls.structureabstractions.geometry.Box;

import net.minecraft.block.state.IBlockState;
import net.minecraft.nbt.CompressedStreamTools;
import net.minecraft.nbt.NBTBase;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.common.util.Constants;

/**
 * The template reader and the identity number of release 1.2.0, unchanged, which read the whole
 * file with the game's own reader. Kept only to compare the present reader with it: a template
 * of an older release must keep its blocks, their order and its identity number.
 */
final class OldTemplateReader {

    /** What loading found: a template when usable, and the problems that make it unusable. */
    static final class Result {
        final Old template;
        final List<String> problems;
        final List<String> notes;

        Result(Old template, List<String> problems, List<String> notes) {
            this.template = problems.isEmpty() ? template : null;
            this.problems = problems;
            this.notes = notes;
        }
    }

    private OldTemplateReader() {
    }

    static Result load(ResourceLocation id, TemplateFiles files, DefinitionEnvironment env) {
        List<String> problems = new ArrayList<>();
        List<String> notes = new ArrayList<>();
        String name = files.name(id, TemplateFiles.STRUCTURE);
        String sidecar = files.name(id, TemplateFiles.SIDECAR);

        NBTTagCompound nbt;
        try (InputStream in = files.open(id, TemplateFiles.STRUCTURE)) {
            if (in == null) {
                problems.add("template " + id + " not found at " + files.place(id, TemplateFiles.STRUCTURE));
                return new Result(null, problems, notes);
            }
            NBTTagCompound read = CompressedStreamTools.readCompressed(in);
            if (!read.hasKey("DataVersion", Constants.NBT.TAG_ANY_NUMERIC)) {
                // Same default as vanilla's TemplateManager for files saved before data versions existed.
                read.setInteger("DataVersion", 500);
            }
            nbt = env.updateStructureNbt(read);
        } catch (IOException | RuntimeException e) {
            problems.add(name + " cannot be read: " + e);
            return new Result(null, problems, notes);
        } catch (OutOfMemoryError e) {
            // The game reserves room for a list before it reads it, so one wrong byte in a length can ask for gigabytes. Nothing of it is kept.
            problems.add(name + " cannot be read; it is damaged or too big: " + e);
            return new Result(null, problems, notes);
        }

        Declarations declarations = Declarations.none();
        try (InputStream in = files.open(id, TemplateFiles.SIDECAR)) {
            if (in != null) {
                try (Reader reader = new InputStreamReader(in, StandardCharsets.UTF_8)) {
                    List<String> sidecarProblems = new ArrayList<>();
                    declarations = SidecarReader.read(reader, sidecarProblems);
                    for (String p : sidecarProblems) {
                        problems.add(sidecar + ": " + p);
                    }
                }
            }
        } catch (IOException e) {
            problems.add(sidecar + " sidecar cannot be read: " + e);
        }

        int[] size = size(nbt);
        if (size == null) {
            problems.add(name + " has no valid size; it may be empty");
            return new Result(null, problems, notes);
        }
        Box bounds = Box.ofSize(0, 0, 0, size[0], size[1], size[2]);
        List<TemplateBlock> blocks = blocks(name, nbt, bounds, env, problems, notes);
        boolean anySolid = false;
        for (TemplateBlock b : blocks) {
            anySolid |= !b.air();
        }
        if (!anySolid && problems.isEmpty()) {
            problems.add(name + " has no blocks other than air");
        }
        if (nbt.getTagList("entities", Constants.NBT.TAG_COMPOUND).tagCount() > 0) {
            notes.add(name + " contains entities; they are ignored, place them through markers");
        }
        checkDeclarations(sidecar, declarations, bounds, problems);
        problems.addAll(Template.preserveProblems(files.name(id, TemplateFiles.STRUCTURE, TemplateFiles.SIDECAR), declarations, TemplateBlocks.of(blocks)));
        checkMarkerContainers(name, declarations, blocks, problems);
        noteOpenRouteCells(sidecar, declarations, blocks, notes);
        return new Result(problems.isEmpty() ? new Old(blocks, identityOf(size[0], size[1], size[2], blocks, declarations)) : null, problems, notes);
    }

    private static int[] size(NBTTagCompound nbt) {
        NBTTagList list = nbt.getTagList("size", Constants.NBT.TAG_INT);
        if (list.tagCount() != 3) {
            return null;
        }
        int[] size = {list.getIntAt(0), list.getIntAt(1), list.getIntAt(2)};
        for (int s : size) {
            if (s < 1) {
                return null;
            }
        }
        return size;
    }

    private static List<TemplateBlock> blocks(String template, NBTTagCompound nbt, Box bounds, DefinitionEnvironment env,
                                              List<String> problems, List<String> notes) {
        NBTTagList palette = nbt.getTagList("palette", Constants.NBT.TAG_COMPOUND);
        List<IBlockState> states = new ArrayList<>();
        Set<String> reported = new LinkedHashSet<>();
        for (int i = 0; i < palette.tagCount(); i++) {
            NBTTagCompound entry = palette.getCompoundTagAt(i);
            String name = entry.getString("Name");
            Map<String, String> properties = new LinkedHashMap<>();
            NBTTagCompound props = entry.getCompoundTag("Properties");
            for (String key : props.getKeySet()) {
                properties.put(key, props.getString(key));
            }
            if ("minecraft:structure_block".equals(name) || "minecraft:structure_void".equals(name)) {
                notes.add(template + " contains " + name + "; it is placed as an ordinary block. Declare markers in the sidecar instead");
            }
            IBlockState state = null;
            try {
                state = env.resolveBlock(name, properties);
                if (state == null && reported.add(name)) {
                    problems.add(template + " needs block " + name + ", which is not registered");
                }
            } catch (IllegalArgumentException e) {
                if (reported.add(name + properties)) {
                    problems.add(template + " has unsupported block data for " + name + ": " + e.getMessage());
                }
            }
            states.add(state);
        }

        List<TemplateBlock> result = new ArrayList<>();
        Set<String> outside = new HashSet<>();
        NBTTagList list = nbt.getTagList("blocks", Constants.NBT.TAG_COMPOUND);
        for (int i = 0; i < list.tagCount(); i++) {
            NBTTagCompound b = list.getCompoundTagAt(i);
            NBTTagList pos = b.getTagList("pos", Constants.NBT.TAG_INT);
            int index = b.getInteger("state");
            if (pos.tagCount() != 3 || index < 0 || index >= states.size()) {
                problems.add(template + " has a malformed block entry");
                continue;
            }
            int x = pos.getIntAt(0);
            int y = pos.getIntAt(1);
            int z = pos.getIntAt(2);
            if (!bounds.contains(x, y, z)) {
                if (outside.add(x + "," + y + "," + z)) {
                    problems.add(template + " has a block outside its size at " + x + "," + y + "," + z);
                }
                continue;
            }
            IBlockState state = states.get(index);
            if (state == null) {
                continue;
            }
            NBTTagCompound tile = b.hasKey("nbt", Constants.NBT.TAG_COMPOUND) ? b.getCompoundTag("nbt") : null;
            if (tile != null && !env.hasTileEntity(state)) {
                problems.add(template + " has unsupported block data: tile data on a block without one at " + x + "," + y + "," + z);
                continue;
            }
            result.add(new TemplateBlock(x, y, z, state, tile, env.isAir(state)));
        }
        return result;
    }

    private static void checkDeclarations(String sidecar, Declarations d, Box bounds, List<String> problems) {
        if (d.groundLevel() < 0 || d.groundLevel() >= bounds.sizeY()) {
            problems.add(sidecar + " ground_level " + d.groundLevel() + " is outside its height");
        }
        insideAll(sidecar, "structure_space", d.structureSpace().boxes(), bounds, problems);
        insideAll(sidecar, "clear", d.clear().boxes(), bounds, problems);
        insideAll(sidecar, "preserve", d.preserve().boxes(), bounds, problems);
        insideAll(sidecar, "terrain_change", d.terrainChange().boxes(), bounds, problems);
        for (AccessVolume a : d.access()) {
            insideAll(sidecar, "access route", java.util.Collections.singletonList(a.route()), bounds, problems);
            insideAll(sidecar, "access support", a.support().boxes(), bounds, problems);
        }
        Set<String> names = new HashSet<>();
        for (Marker m : d.markers()) {
            if (!bounds.contains(m.x(), m.y(), m.z())) {
                problems.add(sidecar + " marker " + m.name() + " is outside the template at " + m.x() + "," + m.y() + "," + m.z());
            }
            if (!names.add(m.name())) {
                problems.add(sidecar + " declares marker " + m.name() + " more than once");
            }
        }
    }

    /**
     * A marker's content is filled by its handler after the placement is complete, so the block at a
     * marker must not bring content of its own: no items and no loot table.
     */
    private static void checkMarkerContainers(String template, Declarations d, List<TemplateBlock> blocks, List<String> problems) {
        for (Marker m : d.markers()) {
            for (TemplateBlock b : blocks) {
                if (b.x() != m.x() || b.y() != m.y() || b.z() != m.z()) {
                    continue;
                }
                NBTTagCompound data = b.tileData();
                if (data != null && BlockContents.filledContainer(data)) {
                    problems.add(template + " has a container with content at marker " + m.name() + " (" + m.x() + "," + m.y() + "," + m.z()
                            + "); a marker's content comes from its handler after the placement is complete, so the container must be empty");
                }
            }
        }
    }

    /**
     * An entrance route cell that lies in no clear space and holds no template block stays as the
     * world has it, so wherever something grows or lies there the planner refuses the spot with
     * reason "terrain". Noted so an author can see why such a template places rarely.
     */
    private static void noteOpenRouteCells(String sidecar, Declarations d, List<TemplateBlock> blocks, List<String> notes) {
        Set<String> solid = new HashSet<>();
        for (TemplateBlock b : blocks) {
            if (!b.air()) {
                solid.add(b.x() + "," + b.y() + "," + b.z());
            }
        }
        int open = 0;
        for (AccessVolume a : d.access()) {
            Box r = a.route();
            for (int x = r.minX(); x <= r.maxX(); x++) {
                for (int y = r.minY(); y <= r.maxY(); y++) {
                    for (int z = r.minZ(); z <= r.maxZ(); z++) {
                        if (!d.clear().contains(x, y, z) && !solid.contains(x + "," + y + "," + z)) {
                            open++;
                        }
                    }
                }
            }
        }
        if (open > 0) {
            notes.add(sidecar + " has " + open + " entrance route cell(s) outside its clear spaces and blocks; a spot where anything"
                    + " grows or lies in them is refused with reason terrain, and a type built in parts is suspended (access obstructed)"
                    + " when a plant grows there before its part is built, so declare a clear space over the route");
        }
    }

    private static void insideAll(String sidecar, String what, List<Box> boxes, Box bounds, List<String> problems) {
        for (Box b : boxes) {
            if (!bounds.contains(b)) {
                problems.add(sidecar + " " + what + " " + b + " is outside the template " + bounds);
            }
        }
    }

    /** What 1.2.0 kept of a template. */
    static final class Old {
        final List<TemplateBlock> blocks;
        final long identity;

        Old(List<TemplateBlock> blocks, long identity) {
            this.blocks = blocks;
            this.identity = identity;
        }
    }

    private static long identityOf(int sizeX, int sizeY, int sizeZ, List<TemplateBlock> blocks, Declarations d) {
        StringBuilder text = new StringBuilder();
        text.append(sizeX).append(',').append(sizeY).append(',').append(sizeZ).append(';').append(d.groundLevel()).append(';');
        for (TemplateBlock b : blocks) {
            text.append(b.x()).append(',').append(b.y()).append(',').append(b.z()).append(':').append(b.air() ? "air" : String.valueOf(b.state()))
                    .append(':').append(canonical(b.tileData())).append(';');
        }
        text.append(d.structureSpace()).append(d.clear()).append(d.preserve()).append(d.terrainChange());
        for (Marker m : d.markers()) {
            text.append(m.name()).append(m.x()).append(',').append(m.y()).append(',').append(m.z()).append(',').append(m.facingIndex()).append(';');
        }
        for (AccessVolume a : d.access()) {
            text.append(a.route()).append(a.support()).append(';');
        }
        long h = 0xcbf29ce484222325L;
        for (int i = 0; i < text.length(); i++) {
            h ^= text.charAt(i);
            h *= 0x100000001b3L;
        }
        return h;
    }

    /**
     * Block data as text with every compound's keys sorted, so the same data always gives the same
     * text; Minecraft's own text depends on its logging settings.
     */
    private static String canonical(@Nullable NBTBase tag) {
        if (tag == null) {
            return "null";
        }
        if (tag instanceof NBTTagCompound) {
            NBTTagCompound c = (NBTTagCompound) tag;
            StringBuilder out = new StringBuilder("{");
            for (String key : new TreeSet<>(c.getKeySet())) {
                out.append(key).append(':').append(canonical(c.getTag(key))).append(',');
            }
            return out.append('}').toString();
        }
        if (tag instanceof NBTTagList) {
            NBTTagList l = (NBTTagList) tag;
            StringBuilder out = new StringBuilder("[");
            for (int i = 0; i < l.tagCount(); i++) {
                out.append(canonical(l.get(i))).append(',');
            }
            return out.append(']').toString();
        }
        return tag.getId() + ":" + tag;
    }
}
