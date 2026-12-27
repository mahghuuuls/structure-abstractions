package com.mahghuuuls.structureabstractions.definition;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import javax.annotation.Nullable;

import com.mahghuuuls.structureabstractions.geometry.Box;
import com.mahghuuuls.structureabstractions.geometry.Rotation;
import com.mahghuuuls.structureabstractions.geometry.TemplateTransform;
import com.mahghuuuls.structureabstractions.geometry.VolumeSet;

import net.minecraft.block.state.IBlockState;
import net.minecraft.nbt.NBTBase;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.util.ResourceLocation;

/** A loaded and checked template: its size, blocks and declarations. Immutable. */
public final class Template {

    private final ResourceLocation id;
    private final int sizeX;
    private final int sizeY;
    private final int sizeZ;
    private final TemplateBlocks blocks;
    private final List<TemplateBlock> lowestBlocks;
    private final List<TemplateBlock> highestLayer = new ArrayList<>();
    private final Declarations declarations;
    private final Box blockBounds;
    private final VolumeSet structureSpace;
    private final VolumeSet terrainChangeSpace;
    private final Box extent;
    private final Map<Rotation, TemplateView> views = new EnumMap<>(Rotation.class);
    private final long identity;
    private final long memory;
    private final Assembly assembly;

    /**
     * @param blocks the template's blocks; at least one must be something other than air
     */
    public Template(ResourceLocation id, int sizeX, int sizeY, int sizeZ, TemplateBlocks blocks, Declarations declarations) {
        this(id, sizeX, sizeY, sizeZ, blocks, declarations, Assembly.PLAIN, Collections.<Box>emptyList());
    }

    private Template(ResourceLocation id, int sizeX, int sizeY, int sizeZ, TemplateBlocks blocks, Declarations declarations, Assembly assembly,
                     List<Box> hanging) {
        this.assembly = assembly;
        this.id = id;
        this.sizeX = sizeX;
        this.sizeY = sizeY;
        this.sizeZ = sizeZ;
        this.blocks = blocks;
        this.declarations = declarations;
        Box bounds = blocks.solidBounds();
        if (bounds == null) {
            throw new IllegalArgumentException("template " + id + " has no blocks other than air");
        }
        List<String> preserveProblems = preserveProblems("template " + id, declarations, blocks);
        if (!preserveProblems.isEmpty()) {
            throw new IllegalArgumentException(preserveProblems.get(0));
        }
        this.blockBounds = bounds;
        this.structureSpace = structureSpace(declarations, bounds);
        this.terrainChangeSpace = declarations.clear().union(declarations.terrainChange());
        VolumeSet all = structureSpace.union(VolumeSet.of(bounds)).union(terrainChangeSpace);
        for (AccessVolume a : declarations.access()) {
            all = all.union(VolumeSet.of(a.route())).union(a.support());
        }
        for (Marker m : declarations.markers()) {
            all = all.union(VolumeSet.of(Box.between(m.x(), m.y(), m.z(), m.x(), m.y(), m.z())));
        }
        this.extent = all.bounds();
        this.identity = assembly.isPlain() ? identityOf(sizeX, sizeY, sizeZ, blocks, declarations) : assembly.identity();
        this.lowestBlocks = lowestBlocks(blocks, hanging);
        int withData = 0;
        for (TemplateBlock b : blocks) {
            if (!b.air() && b.y() == bounds.maxY()) {
                highestLayer.add(b);
            }
            if (b.hasData()) {
                withData++;
            }
        }
        this.memory = blocks.size() + 20L * lowestBlocks.size() + 14L * highestLayer.size() + 9L * withData;
        // Last, because each view reads the sizes, spaces, extent and lowest blocks assigned above.
        for (Rotation r : Rotation.values()) {
            views.put(r, new TemplateView(this, r));
        }
    }

    /**
     * How many blocks a build of this template writes at every spot: its blocks that are not air
     * and the cells of its clear spaces. What the spot needs beside it comes on top.
     */
    public long blocksToWrite() {
        return blocks.solid() + declarations.clear().size();
    }

    /**
     * The memory this template takes, counted in plain blocks of about 12 bytes each. What the four
     * rotations keep of a column of the floor counts as 20 of them, a block of the highest layer
     * as 14 and saved data of a block as 9.
     */
    public long memory() {
        return memory;
    }

    /**
     * A preserve space keeps the world's own blocks, so no template block and no clear space may
     * lie in it; the author must decide which one is meant. Empty when the declarations agree.
     *
     * @param name how the problems name the template
     */
    public static List<String> preserveProblems(String name, Declarations d, TemplateBlocks blocks) {
        List<String> problems = new ArrayList<>();
        if (d.preserve().isEmpty()) {
            return problems;
        }
        for (TemplateBlock b : blocks) {
            if (!b.air() && d.preserve().contains(b.x(), b.y(), b.z())) {
                problems.add(name + " has a block at " + b.x() + "," + b.y() + "," + b.z()
                        + " inside a preserve space; a preserve space keeps the world's blocks, so it cannot hold template blocks");
                break;
            }
        }
        if (d.preserve().intersects(d.clear())) {
            problems.add(name + " has a clear space that meets a preserve space; a place cannot be both cleared and kept");
        }
        return problems;
    }

    /** This template with these doors of it opened: their blocks left out and their cells cleared. The structure space stays. */
    Template opened(List<Door> open, Assembly assembly) {
        List<Box> cells = new ArrayList<>();
        List<Door> closed = new ArrayList<>(declarations.doors());
        Declarations d = declarations;
        if (d.structureSpace().isEmpty()) {
            d = d.withSpace(Declarations.Space.STRUCTURE_SPACE, blockBounds);
        }
        for (Door door : open) {
            cells.add(door.cells());
            closed.remove(door);
            d = d.withSpace(Declarations.Space.CLEAR, door.cells());
        }
        return new Template(id, sizeX, sizeY, sizeZ, blocks.without(cells), d.withDoors(closed), assembly, Collections.<Box>emptyList());
    }

    /**
     * A template made of several.
     *
     * @param whole   the box of all of them
     * @param hanging the boxes of those that do not stand on the ground: their columns count as overhangs
     */
    static Template joined(ResourceLocation id, Box whole, TemplateBlocks blocks, Declarations declarations, Assembly assembly, List<Box> hanging) {
        return new Template(id, whole.sizeX(), whole.sizeY(), whole.sizeZ(), blocks, declarations, assembly, hanging);
    }

    /** What this template was made of. */
    public Assembly assembly() {
        return assembly;
    }

    /**
     * A number that changes when the template's size, blocks, block data or declarations change,
     * and stays the same when the same files are loaded again. Recorded with each placement, so an
     * unfinished build is never finished with a different template under the same name. Creature
     * places do not count: another creature does not make it another building. For a
     * template made from others it is {@link Assembly#identity()}.
     */
    public long identity() {
        return identity;
    }

    private static long identityOf(int sizeX, int sizeY, int sizeZ, TemplateBlocks blocks, Declarations d) {
        TextNumber text = new TextNumber();
        Map<IBlockState, String> names = new IdentityHashMap<>();
        text.append(sizeX).append(',').append(sizeY).append(',').append(sizeZ).append(';').append(d.groundLevel()).append(';');
        for (TemplateBlock b : blocks) {
            text.append(b.x()).append(',').append(b.y()).append(',').append(b.z()).append(':').append(b.air() ? "air" : names.computeIfAbsent(b.state(), String::valueOf))
                    .append(':').append(canonical(b.tileData())).append(';');
        }
        text.append(d.structureSpace()).append(d.clear()).append(d.preserve()).append(d.terrainChange());
        for (Marker m : d.markers()) {
            text.append(m.name()).append(m.x()).append(',').append(m.y()).append(',').append(m.z()).append(',').append(m.facingIndex()).append(';');
        }
        for (AccessVolume a : d.access()) {
            text.append(a.route()).append(a.support()).append(';');
        }
        // Nothing for a template without doors: its number is the one of earlier versions.
        for (Door door : d.doors()) {
            text.append("door ").append(door).append(';');
        }
        if (d.front() != Declarations.NO_FRONT) {
            text.append("front ").append(d.front()).append(';');
        }
        return text.number;
    }

    /** A number worked out from a text that is never kept: the text of a big template would need more memory than the template. */
    static final class TextNumber {
        long number = 0xcbf29ce484222325L;

        TextNumber append(Object part) {
            String text = String.valueOf(part);
            for (int i = 0; i < text.length(); i++) {
                number ^= text.charAt(i);
                number *= 0x100000001b3L;
            }
            return this;
        }
    }

    /** The lowest block other than air of each column that has one and does not hang, in the order the file first names the columns. */
    private static List<TemplateBlock> lowestBlocks(TemplateBlocks blocks, List<Box> hanging) {
        Map<Long, TemplateBlock> lowest = new LinkedHashMap<>();
        Set<Long> over = new HashSet<>();
        for (Box h : hanging) {
            for (int x = h.minX(); x <= h.maxX(); x++) {
                for (int z = h.minZ(); z <= h.maxZ(); z++) {
                    over.add(column(x, z));
                }
            }
        }
        for (TemplateBlock b : blocks) {
            if (b.air()) {
                continue;
            }
            long key = column(b.x(), b.z());
            TemplateBlock seen = lowest.get(key);
            if (seen == null && over.contains(key)) {
                continue;
            }
            if (seen == null || b.y() < seen.y()) {
                lowest.put(key, b);
            }
        }
        return new ArrayList<>(lowest.values());
    }

    private static long column(int x, int z) {
        return ((long) x << 32) ^ (z & 0xFFFFFFFFL);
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

    public ResourceLocation id() {
        return id;
    }

    public int sizeX() {
        return sizeX;
    }

    public int sizeY() {
        return sizeY;
    }

    public int sizeZ() {
        return sizeZ;
    }

    public TemplateBlocks blocks() {
        return blocks;
    }

    /** The lowest block other than air of each column, in template positions; none for the columns of a piece that hangs. */
    List<TemplateBlock> lowestBlocks() {
        return lowestBlocks;
    }

    /** The blocks other than air of the highest layer that has any, in template positions. */
    List<TemplateBlock> highestLayer() {
        return highestLayer;
    }

    public Declarations declarations() {
        return declarations;
    }

    /** The whole template as a box of template positions. */
    public Box bounds() {
        return Box.ofSize(0, 0, 0, sizeX, sizeY, sizeZ);
    }

    /** The declared structure space, or without one the box of all blocks but air. */
    static VolumeSet structureSpace(Declarations declarations, Box blockBounds) {
        return declarations.structureSpace().isEmpty() ? VolumeSet.of(blockBounds) : declarations.structureSpace();
    }

    /**
     * The structure space in template positions: the declared one, or else the box around the
     * template's non-air blocks, which holds what they occupy and enclose. Captured air around
     * them is not part of it, because captured air is kept, not written.
     */
    public VolumeSet structureSpace() {
        return structureSpace;
    }

    /** The box around every non-air block of the template. */
    public Box blockBounds() {
        return blockBounds;
    }

    /**
     * Every place a placement may change besides writing its own blocks: its clear spaces and
     * declared terrain-change spaces, in template positions. A placement's foundation depends on
     * the ground under it, so the planner adds it to the placement's own terrain-change space.
     * Other placements must keep out of it.
     */
    public VolumeSet terrainChangeSpace() {
        return terrainChangeSpace;
    }

    /**
     * The box around everything a placement of this template occupies, changes, protects or hands
     * to a marker handler: its structure space and non-air blocks, its terrain-change space, its
     * entrance routes and their supporting surfaces, and its marker positions. Preserved space and
     * captured air are not included, since nothing there is written or protected. All of a
     * placement's checks and writes stay inside the columns of this box.
     */
    public Box extent() {
        return extent;
    }

    /** This template turned by the rotation, made once when the template was built. */
    public TemplateView view(Rotation rotation) {
        return views.get(rotation);
    }

    /** How this template sits in the world with the given rotation and anchor; used for its blocks. */
    public TemplateTransform transform(Rotation rotation, int anchorX, int anchorY, int anchorZ) {
        return TemplateTransform.of(sizeX, sizeY, sizeZ, rotation, anchorX, anchorY, anchorZ);
    }
}
