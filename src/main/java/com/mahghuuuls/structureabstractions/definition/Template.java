package com.mahghuuuls.structureabstractions.definition;

import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

import javax.annotation.Nullable;

import com.mahghuuuls.structureabstractions.geometry.Box;
import com.mahghuuuls.structureabstractions.geometry.Rotation;
import com.mahghuuuls.structureabstractions.geometry.TemplateTransform;
import com.mahghuuuls.structureabstractions.geometry.VolumeSet;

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
    private final List<TemplateBlock> blocks;
    private final Declarations declarations;
    private final Box blockBounds;
    private final VolumeSet structureSpace;
    private final VolumeSet terrainChangeSpace;
    private final Box extent;
    private final Map<Rotation, TemplateView> views = new EnumMap<>(Rotation.class);
    private final long identity;

    /**
     * @param blocks the template's blocks; at least one must be something other than air
     */
    public Template(ResourceLocation id, int sizeX, int sizeY, int sizeZ, List<TemplateBlock> blocks, Declarations declarations) {
        this.id = id;
        this.sizeX = sizeX;
        this.sizeY = sizeY;
        this.sizeZ = sizeZ;
        this.blocks = Collections.unmodifiableList(blocks);
        this.declarations = declarations;
        Box bounds = null;
        for (TemplateBlock b : blocks) {
            if (!b.air()) {
                Box one = Box.between(b.x(), b.y(), b.z(), b.x(), b.y(), b.z());
                bounds = bounds == null ? one : bounds.union(one);
            }
        }
        if (bounds == null) {
            throw new IllegalArgumentException("template " + id + " has no blocks other than air");
        }
        List<String> preserveProblems = preserveProblems("template " + id, declarations, blocks);
        if (!preserveProblems.isEmpty()) {
            throw new IllegalArgumentException(preserveProblems.get(0));
        }
        this.blockBounds = bounds;
        this.structureSpace = declarations.structureSpace().isEmpty() ? VolumeSet.of(bounds) : declarations.structureSpace();
        this.terrainChangeSpace = declarations.clear().union(declarations.terrainChange());
        VolumeSet all = structureSpace.union(VolumeSet.of(bounds)).union(terrainChangeSpace);
        for (AccessVolume a : declarations.access()) {
            all = all.union(VolumeSet.of(a.route())).union(a.support());
        }
        for (Marker m : declarations.markers()) {
            all = all.union(VolumeSet.of(Box.between(m.x(), m.y(), m.z(), m.x(), m.y(), m.z())));
        }
        this.extent = all.bounds();
        this.identity = identityOf(sizeX, sizeY, sizeZ, blocks, declarations);
        // Last, because each view reads the sizes, spaces and extent assigned above.
        for (Rotation r : Rotation.values()) {
            views.put(r, new TemplateView(this, r));
        }
    }

    /**
     * A preserve space keeps the world's own blocks, so no template block and no clear space may
     * lie in it; the author must decide which one is meant. Empty when the declarations agree.
     *
     * @param name how the problems name the template
     */
    public static List<String> preserveProblems(String name, Declarations d, List<TemplateBlock> blocks) {
        List<String> problems = new java.util.ArrayList<>();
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

    /**
     * A number that changes when the template's size, blocks, block data or declarations change,
     * and stays the same when the same files are loaded again. Recorded with each placement, so an
     * unfinished build is never finished with a different template under the same name.
     */
    public long identity() {
        return identity;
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

    public List<TemplateBlock> blocks() {
        return blocks;
    }

    public Declarations declarations() {
        return declarations;
    }

    /** The whole template as a box of template positions. */
    public Box bounds() {
        return Box.ofSize(0, 0, 0, sizeX, sizeY, sizeZ);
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
