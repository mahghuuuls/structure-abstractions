package com.mahghuuuls.structureabstractions.generation;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import javax.annotation.Nullable;

import com.mahghuuuls.structureabstractions.api.RejectionReason;
import com.mahghuuuls.structureabstractions.geometry.Box;
import com.mahghuuuls.structureabstractions.geometry.VolumeSet;

/**
 * The solid-ground rule of underground placement, apart from world access so it can be
 * tested without a game. A height fits when every block of the structure space, of a shell around
 * it (sideways and below) and of a cover above it holds: solid ground, or falling ground resting
 * on solid ground. Bedrock is solid ground. The shell and cover form one box
 * around each structure-space box: grown by the shell sideways and below, and by the cover above,
 * over the shell's columns too, which is what the pass rate was measured with. Every
 * height of the range is tried once, from a seeded start, going up and wrapping to the lowest.
 */
final class UndergroundFit {

    /** The block kinds the rule reads, at any position. */
    interface BlockSource {
        ChunkSummary.Kind kind(int x, int y, int z);
    }

    /** The chosen anchor height, or the reason and what failed at the seeded start height. */
    static final class Result {
        final int anchorY;
        @Nullable
        final RejectionReason reason;
        @Nullable
        final String detail;

        private Result(int anchorY, @Nullable RejectionReason reason, @Nullable String detail) {
            this.anchorY = anchorY;
            this.reason = reason;
            this.detail = detail;
        }

        boolean fits() {
            return reason == null;
        }
    }

    private UndergroundFit() {
    }

    /** The anchor heights that keep a template of {@code sizeY} blocks inside the range, as {lowest, highest}. */
    static int[] anchorRange(int minY, int maxY, int sizeY) {
        return new int[] {minY, maxY - sizeY + 1};
    }

    /**
     * The columns of the structure-space boxes with the shell around them: every column whose rock
     * an underground placement needs, as one box.
     */
    static Box shellColumns(List<Box> space, int shell) {
        return VolumeSet.of(guarded(space, 0, shell, 0)).bounds();
    }

    /** The boxes the rule keeps solid for the structure-space boxes at an anchor height: each grown by the shell and cover. */
    static List<Box> guarded(List<Box> spaceAtZero, int anchorY, int shell, int cover) {
        List<Box> out = new ArrayList<>();
        for (Box b : spaceAtZero) {
            out.add(Box.between(b.minX() - shell, b.minY() + anchorY - shell, b.minZ() - shell, b.maxX() + shell, b.maxY() + anchorY + cover,
                    b.maxZ() + shell));
        }
        return out;
    }

    /**
     * The first anchor height, from {@code lowest + start} upward and then from {@code lowest},
     * where the structure space (its boxes given at anchor height 0, in world columns) with its
     * shell and cover holds. When none does: reason "liquid" when the boxes at the start height
     * hold water or lava, with the first such block, and "cave" otherwise, with the first block
     * there that does not hold.
     */
    static Result find(BlockSource blocks, List<Box> spaceAtZero, int lowest, int highest, int start, int shell, int cover) {
        if (spaceAtZero.isEmpty() || highest < lowest) {
            return new Result(0, RejectionReason.INVALID, "no structure space or no height in the range");
        }
        int span = highest - lowest + 1;
        int first = lowest + Math.floorMod(start, span);
        Columns columns = new Columns(blocks, guardedRange(spaceAtZero, lowest, highest, shell, cover));
        for (int i = 0; i < span; i++) {
            int y = lowest + (first - lowest + i) % span;
            if (columns.allHold(guarded(spaceAtZero, y, shell, cover))) {
                return new Result(y, null, null);
            }
        }
        String what = null;
        String wetWhat = null;
        for (Box g : guarded(spaceAtZero, first, shell, cover)) {
            for (int x = g.minX(); x <= g.maxX(); x++) {
                for (int z = g.minZ(); z <= g.maxZ(); z++) {
                    Column c = columns.at(x, z);
                    int bad = c.bad.nextSetBit(g.minY() - columns.low);
                    if (bad < 0 || bad > g.maxY() - columns.low) {
                        continue;
                    }
                    if (what == null) {
                        int y = bad + columns.low;
                        what = "y " + first + ": " + x + " " + y + " " + z + " is " + blocks.kind(x, y, z).name().toLowerCase(Locale.ROOT);
                    }
                    int w = c.wet.nextSetBit(g.minY() - columns.low);
                    if (wetWhat == null && w >= 0 && w <= g.maxY() - columns.low) {
                        int y = w + columns.low;
                        wetWhat = "y " + first + ": " + x + " " + y + " " + z + " is " + blocks.kind(x, y, z).name().toLowerCase(Locale.ROOT);
                    }
                }
            }
        }
        return wetWhat != null ? new Result(0, RejectionReason.LIQUID, wetWhat) : new Result(0, RejectionReason.CAVE, what);
    }

    /** The heights the rule reads over the whole range, as {lowest, highest}. */
    private static int[] guardedRange(List<Box> spaceAtZero, int lowest, int highest, int shell, int cover) {
        int low = Integer.MAX_VALUE;
        int high = Integer.MIN_VALUE;
        for (Box b : spaceAtZero) {
            low = Math.min(low, b.minY() + lowest - shell);
            high = Math.max(high, b.maxY() + highest + cover);
        }
        return new int[] {low, high};
    }

    /** What one column holds over the heights read: the heights that do not hold, and those of them that are liquid. */
    private static final class Column {
        final BitSet bad = new BitSet();
        final BitSet wet = new BitSet();
    }

    /** The columns read so far, each once over the whole range of heights. */
    private static final class Columns {
        final BlockSource blocks;
        final int low;
        final int high;
        final Map<Long, Column> read = new HashMap<>();

        Columns(BlockSource blocks, int[] range) {
            this.blocks = blocks;
            this.low = range[0];
            this.high = range[1];
        }

        Column at(int x, int z) {
            return read.computeIfAbsent(((long) x << 32) ^ (z & 0xFFFFFFFFL), k -> {
                Column c = new Column();
                for (int y = low; y <= high; y++) {
                    ChunkSummary.Kind kind = blocks.kind(x, y, z);
                    if (!holds(blocks, x, y, z, kind)) {
                        c.bad.set(y - low);
                        if (kind == ChunkSummary.Kind.WATER || kind == ChunkSummary.Kind.LAVA) {
                            c.wet.set(y - low);
                        }
                    }
                }
                return c;
            });
        }

        boolean allHold(List<Box> guarded) {
            for (Box g : guarded) {
                for (int x = g.minX(); x <= g.maxX(); x++) {
                    for (int z = g.minZ(); z <= g.maxZ(); z++) {
                        int bad = at(x, z).bad.nextSetBit(g.minY() - low);
                        if (bad >= 0 && bad <= g.maxY() - low) {
                            return false;
                        }
                    }
                }
            }
            return true;
        }
    }

    /**
     * True when the block holds up what is around it: solid, or falling with solid ground under
     * its whole run of falling blocks. Heights below 0 hold nothing.
     */
    static boolean holds(BlockSource blocks, int x, int y, int z) {
        return holds(blocks, x, y, z, blocks.kind(x, y, z));
    }

    private static boolean holds(BlockSource blocks, int x, int y, int z, ChunkSummary.Kind kind) {
        if (y < 0) {
            return false;
        }
        if (kind == ChunkSummary.Kind.SOLID) {
            return true;
        }
        if (kind != ChunkSummary.Kind.FALLING) {
            return false;
        }
        int under = y - 1;
        while (under >= 0 && blocks.kind(x, under, z) == ChunkSummary.Kind.FALLING) {
            under--;
        }
        return under >= 0 && blocks.kind(x, under, z) == ChunkSummary.Kind.SOLID;
    }
}
