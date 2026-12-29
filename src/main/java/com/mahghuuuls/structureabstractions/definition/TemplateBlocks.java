package com.mahghuuuls.structureabstractions.definition;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;

import javax.annotation.Nullable;

import com.mahghuuuls.structureabstractions.geometry.Box;
import com.mahghuuuls.structureabstractions.geometry.Rotation;
import com.mahghuuuls.structureabstractions.geometry.TemplateTransform;

import net.minecraft.block.state.IBlockState;
import net.minecraft.nbt.NBTTagCompound;

/**
 * The blocks of a template, always given in the order of its file. A template can hold a million
 * blocks, so they are kept as numbers, 12 bytes for each, and a {@link TemplateBlock} is made only
 * when one is asked for. Whoever needs one place asks for its columns and does not go through the
 * others. Immutable.
 */
public final class TemplateBlocks implements Iterable<TemplateBlock> {

    /** The largest template that can be kept, in blocks along X and Z and in height. */
    static final int MAX_SIDE = 4096;
    static final int MAX_HEIGHT = 256;
    /** The index sorts the blocks by areas of this many columns a side. */
    private static final int AREA = 16;

    /** Each block's position as x, z and y in 12, 12 and 8 bits. */
    private final int[] positions;
    /** Each block's place in {@link #states} and {@link #air}. */
    private final int[] kinds;
    private final IBlockState[] states;
    private final boolean[] air;
    /** The tile entity data of the blocks that have some, by their place in the file. */
    private final Map<Integer, NBTTagCompound> tileData;
    /** How far those blocks were turned without their data, by their place in the file; none for one that was not. */
    private final Map<Integer, Rotation> dataTurns;
    /** The places in the file of the blocks of each area, area after area, and where each area starts. */
    private final int[] byArea;
    private final int[] areaStart;
    private final int areasX;
    private final int areasZ;
    @Nullable
    private final Box solidBounds;
    private final int solid;

    private TemplateBlocks(int[] positions, int[] kinds, IBlockState[] states, boolean[] air, Map<Integer, NBTTagCompound> tileData, Map<Integer, Rotation> dataTurns) {
        this.dataTurns = dataTurns;
        this.positions = positions;
        this.kinds = kinds;
        this.states = states;
        this.air = air;
        this.tileData = tileData;
        int farX = -1;
        int farZ = -1;
        int solidCount = 0;
        int[] low = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE};
        int[] high = {-1, -1, -1};
        for (int i = 0; i < positions.length; i++) {
            int x = x(i);
            int y = y(i);
            int z = z(i);
            farX = Math.max(farX, x);
            farZ = Math.max(farZ, z);
            if (!air[kinds[i]]) {
                solidCount++;
                low[0] = Math.min(low[0], x);
                low[1] = Math.min(low[1], y);
                low[2] = Math.min(low[2], z);
                high[0] = Math.max(high[0], x);
                high[1] = Math.max(high[1], y);
                high[2] = Math.max(high[2], z);
            }
        }
        this.solidBounds = high[0] < 0 ? null : Box.between(low[0], low[1], low[2], high[0], high[1], high[2]);
        this.solid = solidCount;
        this.areasX = farX / AREA + 1;
        this.areasZ = farZ / AREA + 1;
        this.areaStart = new int[areasX * areasZ + 1];
        for (int i = 0; i < positions.length; i++) {
            areaStart[area(i) + 1]++;
        }
        for (int a = 0; a < areasX * areasZ; a++) {
            areaStart[a + 1] += areaStart[a];
        }
        this.byArea = new int[positions.length];
        int[] next = Arrays.copyOf(areaStart, areasX * areasZ);
        for (int i = 0; i < positions.length; i++) {
            byArea[next[area(i)]++] = i;
        }
    }

    /** The given blocks, in the given order. */
    public static TemplateBlocks of(Iterable<TemplateBlock> blocks) {
        List<IBlockState> states = new ArrayList<>();
        List<Boolean> air = new ArrayList<>();
        Map<IBlockState, Integer> solidKinds = new IdentityHashMap<>();
        Map<IBlockState, Integer> airKinds = new IdentityHashMap<>();
        List<TemplateBlock> all = new ArrayList<>();
        for (TemplateBlock b : blocks) {
            all.add(b);
            if ((b.air() ? airKinds : solidKinds).putIfAbsent(b.state(), states.size()) == null) {
                states.add(b.state());
                air.add(b.air());
            }
        }
        Builder out = new Builder(states, air, all.size());
        for (TemplateBlock b : all) {
            out.add(b.x(), b.y(), b.z(), (b.air() ? airKinds : solidKinds).get(b.state()), b.tileData(), b.dataTurn());
        }
        return out.build();
    }

    /** These blocks in the same order without those in the boxes. */
    TemplateBlocks without(List<Box> boxes) {
        int[] keptPositions = new int[size()];
        int[] keptKinds = new int[size()];
        Map<Integer, NBTTagCompound> keptData = new HashMap<>();
        Map<Integer, Rotation> keptTurns = new HashMap<>();
        int count = 0;
        for (int i = 0; i < size(); i++) {
            if (inside(boxes, x(i), y(i), z(i))) {
                continue;
            }
            keptPositions[count] = positions[i];
            keptKinds[count] = kinds[i];
            if (tileData.containsKey(i)) {
                keptData.put(count, tileData.get(i));
                keptTurns.put(count, dataTurn(i));
            }
            count++;
        }
        return new TemplateBlocks(Arrays.copyOf(keptPositions, count), Arrays.copyOf(keptKinds, count), states, air, keptData, keptTurns);
    }

    /** The blocks that have tile entity data, in their order; the others are not gone through. */
    List<TemplateBlock> withData() {
        List<TemplateBlock> found = new ArrayList<>();
        for (int i : new java.util.TreeSet<>(tileData.keySet())) {
            found.add(block(i));
        }
        return found;
    }

    /** Some blocks at their place and in their turn among others. */
    static final class Moved {
        private final TemplateBlocks blocks;
        private final TemplateTransform to;
        private final List<Box> leftOut;

        /**
         * @param to      where the blocks go
         * @param leftOut boxes of the blocks' own positions whose blocks are left out
         */
        Moved(TemplateBlocks blocks, TemplateTransform to, List<Box> leftOut) {
            this.blocks = blocks;
            this.to = to;
            this.leftOut = leftOut;
        }
    }

    /** All the blocks as one list, those of each part in their order, one part after the other. */
    static TemplateBlocks joined(List<Moved> parts) {
        List<IBlockState> states = new ArrayList<>();
        List<Boolean> air = new ArrayList<>();
        Map<IBlockState, Integer> known = new IdentityHashMap<>();
        int most = 0;
        List<int[]> kindsOf = new ArrayList<>();
        for (Moved part : parts) {
            most += part.blocks.size();
            IBlockState[] own = part.blocks.states;
            int[] kinds = new int[own.length];
            for (int k = 0; k < own.length; k++) {
                // Air stays as it is; one state is never both air and not.
                IBlockState turned = part.blocks.air[k] ? own[k] : own[k].withRotation(Rotations.toMinecraft(part.to.rotation()));
                Integer before = known.putIfAbsent(turned, states.size());
                if (before == null) {
                    states.add(turned);
                    air.add(part.blocks.air[k]);
                }
                kinds[k] = known.get(turned);
            }
            kindsOf.add(kinds);
        }
        Builder out = new Builder(states, air, most);
        for (int p = 0; p < parts.size(); p++) {
            Moved part = parts.get(p);
            TemplateBlocks b = part.blocks;
            for (int i = 0; i < b.size(); i++) {
                if (!inside(part.leftOut, b.x(i), b.y(i), b.z(i))) {
                    out.add(part.to.worldX(b.x(i), b.z(i)), part.to.worldY(b.y(i)), part.to.worldZ(b.x(i), b.z(i)), kindsOf.get(p)[b.kinds[i]], b.tileData.get(i),
                            b.dataTurn(i).then(part.to.rotation()));
                }
            }
        }
        return out.build();
    }

    private static boolean inside(List<Box> boxes, int x, int y, int z) {
        for (Box b : boxes) {
            if (b.contains(x, y, z)) {
                return true;
            }
        }
        return false;
    }

    private Rotation dataTurn(int i) {
        return dataTurns.getOrDefault(i, Rotation.NONE);
    }

    /** Collects the blocks of one template, in order. */
    static final class Builder {
        private final IBlockState[] states;
        private final boolean[] air;
        private final int[] positions;
        private final int[] kinds;
        private final Map<Integer, NBTTagCompound> tileData = new HashMap<>();
        private final Map<Integer, Rotation> dataTurns = new HashMap<>();
        private int count;

        /**
         * @param states the block states that {@link #add} names by their place
         * @param air    whether each of them is air
         * @param most   the most blocks that will be added
         */
        Builder(List<IBlockState> states, List<Boolean> air, int most) {
            this.states = states.toArray(new IBlockState[0]);
            this.air = new boolean[this.states.length];
            for (int i = 0; i < this.air.length; i++) {
                this.air[i] = air.get(i);
            }
            this.positions = new int[most];
            this.kinds = new int[most];
        }

        void add(int x, int y, int z, int kind, @Nullable NBTTagCompound tile) {
            add(x, y, z, kind, tile, Rotation.NONE);
        }

        /** @param dataTurn see {@link TemplateBlock#dataTurn()} */
        void add(int x, int y, int z, int kind, @Nullable NBTTagCompound tile, Rotation dataTurn) {
            if (x < 0 || x >= MAX_SIDE || y < 0 || y >= MAX_HEIGHT || z < 0 || z >= MAX_SIDE) {
                throw new IllegalArgumentException("a template cannot hold a block at " + x + "," + y + "," + z);
            }
            positions[count] = x | z << 12 | y << 24;
            kinds[count] = kind;
            if (tile != null) {
                tileData.put(count, tile);
                if (dataTurn != Rotation.NONE) {
                    dataTurns.put(count, dataTurn);
                }
            }
            count++;
        }

        TemplateBlocks build() {
            return new TemplateBlocks(count == positions.length ? positions : Arrays.copyOf(positions, count),
                    count == kinds.length ? kinds : Arrays.copyOf(kinds, count), states, air, tileData, dataTurns);
        }
    }

    public int size() {
        return positions.length;
    }

    /** How many blocks are not air. */
    int solid() {
        return solid;
    }

    /** The box around every block that is not air, or null when all are air. */
    @Nullable
    Box solidBounds() {
        return solidBounds;
    }

    /** Every block. */
    @Override
    public Iterator<TemplateBlock> iterator() {
        return between(0, size()).iterator();
    }

    /** The blocks from the given place in the file up to, not including, the other. */
    public Iterable<TemplateBlock> between(int from, int to) {
        if (from < 0 || to > size() || from > to) {
            throw new IndexOutOfBoundsException(from + " to " + to + " of " + size());
        }
        return () -> new Blocks(null, from, to);
    }

    /** The blocks in the columns of a box of template positions; its heights do not matter. */
    public Iterable<TemplateBlock> in(Box columns) {
        return in(columns, size());
    }

    /** As {@link #in(Box)}, of the first {@code to} blocks of the file only. */
    public Iterable<TemplateBlock> in(Box columns, int to) {
        int[] found = new int[16];
        int count = 0;
        int areasMet = 0;
        for (int ax = Math.max(0, Math.floorDiv(columns.minX(), AREA)); ax <= Math.min(areasX - 1, Math.floorDiv(columns.maxX(), AREA)); ax++) {
            for (int az = Math.max(0, Math.floorDiv(columns.minZ(), AREA)); az <= Math.min(areasZ - 1, Math.floorDiv(columns.maxZ(), AREA)); az++) {
                int before = count;
                for (int k = areaStart[ax * areasZ + az]; k < areaStart[ax * areasZ + az + 1] && byArea[k] < to; k++) {
                    int i = byArea[k];
                    if (x(i) >= columns.minX() && x(i) <= columns.maxX() && z(i) >= columns.minZ() && z(i) <= columns.maxZ()) {
                        if (count == found.length) {
                            found = Arrays.copyOf(found, count * 2);
                        }
                        found[count++] = i;
                    }
                }
                areasMet += count > before ? 1 : 0;
            }
        }
        if (areasMet > 1) {
            // Each area is in the order of the file already; together they are not.
            Arrays.sort(found, 0, count);
        }
        int[] places = found;
        int end = count;
        return () -> new Blocks(places, 0, end);
    }

    private TemplateBlock block(int i) {
        return new TemplateBlock(x(i), y(i), z(i), states[kinds[i]], tileData.get(i), air[kinds[i]], dataTurn(i));
    }

    private int x(int i) {
        return positions[i] & 0xFFF;
    }

    private int z(int i) {
        return positions[i] >>> 12 & 0xFFF;
    }

    private int y(int i) {
        return positions[i] >>> 24;
    }

    private int area(int i) {
        return x(i) / AREA * areasZ + z(i) / AREA;
    }

    /** Goes through a list of places in the file, or through all places between two when there is no list. */
    private final class Blocks implements Iterator<TemplateBlock> {
        @Nullable
        private final int[] places;
        private final int to;
        private int next;

        Blocks(@Nullable int[] places, int from, int to) {
            this.places = places;
            this.next = from;
            this.to = to;
        }

        @Override
        public boolean hasNext() {
            return next < to;
        }

        @Override
        public TemplateBlock next() {
            if (next >= to) {
                throw new NoSuchElementException();
            }
            int k = next++;
            return block(places == null ? k : places[k]);
        }
    }
}
