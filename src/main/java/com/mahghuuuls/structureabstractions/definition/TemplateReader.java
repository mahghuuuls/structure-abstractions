package com.mahghuuuls.structureabstractions.definition;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import javax.annotation.Nullable;

import com.mahghuuuls.structureabstractions.geometry.Box;
import com.mahghuuuls.structureabstractions.geometry.VolumeSet;

import net.minecraft.block.state.IBlockState;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.common.util.Constants;

/**
 * Loads one template: the vanilla structure file {@code <path>.nbt} and its optional sidecar
 * {@code <path>.sa.json}, the same way from every {@link TemplateFiles source}. Each template is
 * read by its full resource location, so two mods with the same relative path never share content.
 * Blocks whose name is not registered are reported, never turned into air.
 */
final class TemplateReader {

    /** How many wrong block entries of one file are named. */
    private static final int MOST_WRONG_BLOCKS = 10;

    /** What loading found: a template when usable, and the problems that make it unusable. */
    static final class Result {
        final Template template;
        final List<String> problems;
        final List<String> notes;

        Result(Template template, List<String> problems, List<String> notes) {
            this.template = problems.isEmpty() ? template : null;
            this.problems = problems;
            this.notes = notes;
        }
    }

    private TemplateReader() {
    }

    static Result load(ResourceLocation id, TemplateFiles files, DefinitionEnvironment env) {
        List<String> problems = new ArrayList<>();
        List<String> notes = new ArrayList<>();
        try {
            return new Result(read(id, files, env, problems, notes), problems, notes);
        } catch (OutOfMemoryError e) {
            // Nothing of the file is kept, so the other types still have their memory.
            return new Result(null, Collections.singletonList(files.name(id, TemplateFiles.STRUCTURE)
                    + " cannot be read; it is damaged or too big for the memory of this game: " + e), Collections.<String>emptyList());
        }
    }

    @Nullable
    private static Template read(ResourceLocation id, TemplateFiles files, DefinitionEnvironment env, List<String> problems, List<String> notes) {
        String name = files.name(id, TemplateFiles.STRUCTURE);
        String sidecar = files.name(id, TemplateFiles.SIDECAR);

        StructureFile file;
        try (InputStream in = files.open(id, TemplateFiles.STRUCTURE)) {
            if (in == null) {
                problems.add("template " + id + " not found at " + files.place(id, TemplateFiles.STRUCTURE));
                return null;
            }
            file = StructureFile.read(in, env);
        } catch (IOException | RuntimeException e) {
            problems.add(name + " cannot be read: " + e);
            return null;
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

        int[] size = size(file.rest());
        if (size == null) {
            problems.add(name + " has no valid size; it may be empty");
            return null;
        }
        if (size[0] > TemplateBlocks.MAX_SIDE || size[1] > TemplateBlocks.MAX_HEIGHT || size[2] > TemplateBlocks.MAX_SIDE) {
            problems.add(name + " is " + size[0] + " by " + size[2] + " columns and " + size[1] + " blocks high; no file above " + TemplateBlocks.MAX_SIDE
                    + " by " + TemplateBlocks.MAX_SIDE + " columns or " + TemplateBlocks.MAX_HEIGHT + " blocks of height is read");
            return null;
        }
        Box bounds = Box.ofSize(0, 0, 0, size[0], size[1], size[2]);
        TemplateBlocks blocks = blocks(name, file, bounds, env, problems, notes);
        if (blocks.solidBounds() == null && problems.isEmpty()) {
            problems.add(name + " has no blocks other than air");
        }
        if (file.rest().getTagList("entities", Constants.NBT.TAG_COMPOUND).tagCount() > 0) {
            notes.add(name + " contains entities; they are ignored, declare creature places instead");
        }
        checkDeclarations(sidecar, declarations, bounds, problems);
        checkCreatures(sidecar, declarations, blocks, bounds, problems);
        problems.addAll(Template.preserveProblems(files.name(id, TemplateFiles.STRUCTURE, TemplateFiles.SIDECAR), declarations, blocks));
        checkMarkerContainers(name, declarations, blocks, problems);
        DoorRules.check(sidecar, declarations, blocks, bounds, problems, notes);
        noteOpenRouteCells(sidecar, declarations, blocks, notes);
        return problems.isEmpty() ? new Template(id, size[0], size[1], size[2], blocks, declarations) : null;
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

    private static TemplateBlocks blocks(String template, StructureFile file, Box bounds, DefinitionEnvironment env, List<String> problems,
                                         List<String> notes) {
        NBTTagList palette = file.rest().getTagList("palette", Constants.NBT.TAG_COMPOUND);
        List<IBlockState> states = new ArrayList<>();
        List<Boolean> air = new ArrayList<>();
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
            air.add(state != null && env.isAir(state));
        }

        TemplateBlocks.Builder result = new TemplateBlocks.Builder(states, air, file.count());
        // A damaged file can have a million wrong entries, so only the first ones are named.
        Set<String> wrong = new LinkedHashSet<>();
        int more = 0;
        for (int i = 0; i < file.count(); i++) {
            int index = file.state(i);
            String problem = null;
            if (index < 0 || index >= states.size()) {
                problem = template + " has a malformed block entry";
            } else if (!bounds.contains(file.x(i), file.y(i), file.z(i))) {
                problem = template + " has a block outside its size at " + file.x(i) + "," + file.y(i) + "," + file.z(i);
            } else if (states.get(index) != null) {
                NBTTagCompound tile = file.tileData(i);
                if (tile != null && !env.hasTileEntity(states.get(index))) {
                    problem = template + " has unsupported block data: tile data on a block without one at " + file.x(i) + "," + file.y(i) + ","
                            + file.z(i);
                } else {
                    result.add(file.x(i), file.y(i), file.z(i), index, tile);
                }
            }
            if (problem != null && !wrong.contains(problem)) {
                if (wrong.size() < MOST_WRONG_BLOCKS) {
                    wrong.add(problem);
                } else {
                    more++;
                }
            }
        }
        problems.addAll(wrong);
        if (more > 0) {
            problems.add(template + " has " + more + " more wrong block entries");
        }
        return result.build();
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
     * Creatures arrive only inside the structure space, so a place outside it would never do
     * anything. What arrives there is not checked here: an unfinished building whose file no type
     * lists any more is finished without it.
     */
    private static void checkCreatures(String sidecar, Declarations d, TemplateBlocks blocks, Box bounds, List<String> problems) {
        Box solid = blocks.solidBounds();
        VolumeSet space = solid == null ? VolumeSet.empty() : Template.structureSpace(d, solid);
        Set<String> names = new HashSet<>();
        for (CreaturePlace p : d.creatures()) {
            String what = sidecar + " creature place " + p.name();
            if (!bounds.contains(p.x(), p.y(), p.z())) {
                problems.add(what + " is outside the template at " + p.x() + "," + p.y() + "," + p.z());
            } else if (!space.isEmpty() && !space.contains(p.x(), p.y(), p.z())) {
                problems.add(what + " is outside the structure space at " + p.x() + "," + p.y() + "," + p.z() + "; creatures arrive only inside it");
            }
            if (!names.add(p.name())) {
                problems.add(what + " is declared more than once");
            }
        }
    }

    /**
     * A marker's content is filled by its handler after the placement is complete, so the block at a
     * marker must not bring content of its own: no items and no loot table.
     */
    private static void checkMarkerContainers(String template, Declarations d, TemplateBlocks blocks, List<String> problems) {
        for (Marker m : d.markers()) {
            for (TemplateBlock b : blocks.in(Box.between(m.x(), m.y(), m.z(), m.x(), m.y(), m.z()))) {
                if (b.y() != m.y()) {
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
    private static void noteOpenRouteCells(String sidecar, Declarations d, TemplateBlocks blocks, List<String> notes) {
        int open = 0;
        for (AccessVolume a : d.access()) {
            Box r = a.route();
            Set<String> solid = new HashSet<>();
            for (TemplateBlock b : blocks.in(r)) {
                if (!b.air()) {
                    solid.add(b.x() + "," + b.y() + "," + b.z());
                }
            }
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
}
