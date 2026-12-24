package com.mahghuuuls.structureabstractions.ledger;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import javax.annotation.Nullable;

import com.mahghuuuls.structureabstractions.geometry.Box;
import com.mahghuuuls.structureabstractions.geometry.VolumeSet;

import net.minecraft.block.Block;
import net.minecraft.block.state.IBlockState;
import net.minecraft.util.ResourceLocation;

/**
 * What a placement does beside its template because of the land it got: the cells it digs, as boxes
 * in the order they were planned, and the blocks it adds, as stretches of one column
 * and one block each. A plan holds the stretches as planned; those of a part become the real ones
 * before the part is written, so what was added is still known after a restart. What is dug never
 * changes. It does not say why a cell was dug or a block added. A foundation and the fill of an island have records of their own.
 */
public final class SiteWork {

    /** Takes one stretch: its column and heights, and its block, or null when that is not registered now. */
    public interface Visitor {
        void added(Box stretch, @Nullable IBlockState state);
    }

    /** One stretch. */
    private static final class Run {
        final int x;
        final int z;
        final int from;
        final int to;
        /** The place of its block in {@link #blocks}. */
        final int block;

        Run(int x, int z, int from, int to, int block) {
            this.x = x;
            this.z = z;
            this.from = from;
            this.to = to;
            this.block = block;
        }

        boolean in(Box columns) {
            return x >= columns.minX() && x <= columns.maxX() && z >= columns.minZ() && z <= columns.maxZ();
        }

        Box box() {
            return Box.between(x, from, z, x, to, z);
        }
    }

    /** A block as it is saved: its name, which may not be registered any more, and its metadata. */
    private static final class Saved {
        final ResourceLocation name;
        final int metadata;

        Saved(ResourceLocation name, int metadata) {
            this.name = name;
            this.metadata = metadata;
        }

        @Nullable
        @SuppressWarnings("deprecation")
        IBlockState state() {
            return Block.REGISTRY.containsKey(name) ? Block.REGISTRY.getObject(name).getStateFromMeta(metadata) : null;
        }
    }

    /** The values of one stretch in {@link #packed}. */
    private static final int PACKED = 5;
    /** The values of one box in {@link #packedDug}. */
    private static final int CORNERS = 6;

    private final List<Saved> blocks = new ArrayList<>();
    private final List<Run> runs = new ArrayList<>();
    private final List<Box> dug = new ArrayList<>();

    /** Adds cells that are dug, and stay empty but for what is added there. */
    public void dig(Box cells) {
        dug.add(cells);
    }

    /** The cells that are dug, in the order they were given. */
    public List<Box> dug() {
        return Collections.unmodifiableList(dug);
    }

    /** Adds a stretch of one column, from its lowest to its highest height. */
    public void add(int x, int z, int from, int to, IBlockState state) {
        add(x, z, from, to, new Saved(state.getBlock().getRegistryName(), state.getBlock().getMetaFromState(state)));
    }

    private void add(int x, int z, int from, int to, Saved block) {
        int at = 0;
        while (at < blocks.size() && !(blocks.get(at).name.equals(block.name) && blocks.get(at).metadata == block.metadata)) {
            at++;
        }
        if (at == blocks.size()) {
            blocks.add(block);
        }
        runs.add(new Run(x, z, from, to, at));
    }

    public boolean isEmpty() {
        return runs.isEmpty() && dug.isEmpty();
    }

    /** How many blocks it digs and adds. */
    public long size() {
        long cells = 0;
        for (Box b : dug) {
            cells += (long) b.sizeX() * b.sizeY() * b.sizeZ();
        }
        for (Run r : runs) {
            cells += r.to - r.from + 1;
        }
        return cells;
    }

    /** Hands out every stretch in the columns of the box. */
    public void in(Box columns, Visitor out) {
        IBlockState[] states = new IBlockState[blocks.size()];
        for (int i = 0; i < states.length; i++) {
            states[i] = blocks.get(i).state();
        }
        for (Run r : runs) {
            if (r.in(columns)) {
                out.added(r.box(), states[r.block]);
            }
        }
    }

    /** The box around everything it digs and adds, or null when there is nothing. */
    @Nullable
    public Box bounds() {
        Box all = null;
        for (Box b : dug) {
            all = all == null ? b : all.union(b);
        }
        for (Run r : runs) {
            all = all == null ? r.box() : all.union(r.box());
        }
        return all;
    }

    /** The first stretch that does not lie in the space, or null when all do. */
    @Nullable
    Box outside(VolumeSet space) {
        for (Run r : runs) {
            for (int y = r.from; y <= r.to; y++) {
                if (!space.contains(r.x, y, r.z)) {
                    return r.box();
                }
            }
        }
        return null;
    }

    /** The same with lists of its own. */
    SiteWork copy() {
        SiteWork same = new SiteWork();
        same.blocks.addAll(blocks);
        same.runs.addAll(runs);
        same.dug.addAll(dug);
        return same;
    }

    /** Takes over what the other one adds in these columns, in place of what this one added there. */
    void take(Box columns, SiteWork real) {
        runs.removeIf(r -> r.in(columns));
        for (Run r : real.runs) {
            if (r.in(columns)) {
                add(r.x, r.z, r.from, r.to, real.blocks.get(r.block));
            }
        }
    }

    /** The names of its blocks, for {@link #unpack}. */
    List<String> blockNames() {
        List<String> names = new ArrayList<>();
        for (Saved b : blocks) {
            names.add(b.name.toString());
        }
        return names;
    }

    /** The metadata of its blocks, in the order of {@link #blockNames}. */
    int[] blockMetadata() {
        int[] metadata = new int[blocks.size()];
        for (int i = 0; i < metadata.length; i++) {
            metadata[i] = blocks.get(i).metadata;
        }
        return metadata;
    }

    /** Its stretches as they are saved: x, z, lowest height, highest height and the place of the block, for each. */
    int[] packed() {
        int[] out = new int[runs.size() * PACKED];
        int i = 0;
        for (Run r : runs) {
            out[i++] = r.x;
            out[i++] = r.z;
            out[i++] = r.from;
            out[i++] = r.to;
            out[i++] = r.block;
        }
        return out;
    }

    /** The dug cells as they are saved: the lowest and the highest corner of each box. */
    int[] packedDug() {
        int[] out = new int[dug.size() * CORNERS];
        int i = 0;
        for (Box b : dug) {
            out[i++] = b.minX();
            out[i++] = b.minY();
            out[i++] = b.minZ();
            out[i++] = b.maxX();
            out[i++] = b.maxY();
            out[i++] = b.maxZ();
        }
        return out;
    }

    /** The record as it was saved, or null when its values do not agree. */
    @Nullable
    static SiteWork unpack(List<String> names, int[] metadata, int[] packed, int[] packedDug) {
        if (names.size() != metadata.length || packed.length % PACKED != 0 || packedDug.length % CORNERS != 0) {
            return null;
        }
        SiteWork work = new SiteWork();
        for (int i = 0; i < packedDug.length; i += CORNERS) {
            Box b = Box.between(packedDug[i], packedDug[i + 1], packedDug[i + 2], packedDug[i + 3], packedDug[i + 4], packedDug[i + 5]);
            if (b.minY() < 0 || b.maxY() > 255) {
                return null;
            }
            work.dug.add(b);
        }
        for (int i = 0; i < metadata.length; i++) {
            if (names.get(i).isEmpty() || metadata[i] < 0 || metadata[i] > 15) {
                return null;
            }
            work.blocks.add(new Saved(new ResourceLocation(names.get(i)), metadata[i]));
        }
        for (int i = 0; i < packed.length; i += PACKED) {
            Run r = new Run(packed[i], packed[i + 1], packed[i + 2], packed[i + 3], packed[i + 4]);
            if (r.from < 0 || r.to < r.from || r.to > 255 || r.block < 0 || r.block >= metadata.length) {
                return null;
            }
            work.runs.add(r);
        }
        return work;
    }

    @Override
    public String toString() {
        long added = 0;
        for (Run r : runs) {
            added += r.to - r.from + 1;
        }
        return (dug.isEmpty() ? "" : (size() - added) + " block(s) dug, ") + added + " block(s) added beside the template in " + runs.size() + " stretch(es)";
    }
}
