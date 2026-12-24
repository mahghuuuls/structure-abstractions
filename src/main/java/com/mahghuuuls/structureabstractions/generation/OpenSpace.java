package com.mahghuuuls.structureabstractions.generation;

import java.util.BitSet;
import java.util.HashMap;
import java.util.Map;

import javax.annotation.Nullable;

import com.mahghuuuls.structureabstractions.geometry.Box;

/**
 * What the columns of a spot hold between two heights: natural ground, other solid blocks, open
 * space and liquids. The height map tells nothing below a roof or in a cave, so the modes that
 * look for a floor or a ceiling there read the columns themselves. Each column is read once, apart from world
 * access, so it can be tested without a game.
 */
final class OpenSpace {

    /** What one block is to a structure that stands on a floor or hangs from a ceiling. */
    enum Cell {
        /** Air, plants, leaves, logs and other blocks the ground search passes over. */
        OPEN,
        /** Natural rock or soil. */
        ROCK,
        /** Sand, gravel and the like: ground only when what is under it holds it up. */
        LOOSE,
        /** A solid block that is no natural ground: bedrock, glowstone, planks, bricks. */
        OTHER,
        WATER,
        LAVA;

        static Cell of(ChunkSummary.Kind kind, boolean natural) {
            switch (kind) {
                case SOLID:
                    return natural ? ROCK : OTHER;
                case FALLING:
                    return natural ? LOOSE : OTHER;
                case WATER:
                    return WATER;
                case LAVA:
                    return LAVA;
                default:
                    return OPEN;
            }
        }
    }

    /** Reads the block at a position; heights outside the world are open. */
    interface Source {
        Cell at(int x, int y, int z);
    }

    /** No floor within the heights asked for. */
    static final int NONE = -1;

    private final Source source;
    /** True when water counts as open space; lava never does. */
    private final boolean waterIsOpen;
    private final int lowest;
    private final int highest;
    private final int top;
    private final Map<Long, Column> columns = new HashMap<>();

    /**
     * @param lowest  the lowest height read of every column
     * @param highest the highest height read of every column
     * @param top     the highest height at which a column can hold ground, read only to look for rock above
     */
    OpenSpace(Source source, boolean waterIsOpen, int lowest, int highest, int top) {
        this.source = source;
        this.waterIsOpen = waterIsOpen;
        this.lowest = Math.max(0, lowest);
        this.highest = highest;
        this.top = top;
    }

    Column column(int x, int z) {
        return columns.computeIfAbsent((long) x << 32 ^ (z & 0xFFFFFFFFL), key -> new Column(x, z));
    }

    /** Names the first liquid in one of the boxes, within the margin beside or below them or within {@code above} over them, inside the columns; null when there is none. */
    @Nullable
    String liquidIn(Iterable<Box> boxes, int margin, int above, Box within) {
        for (Box b : boxes) {
            for (int x = Math.max(within.minX(), b.minX() - margin); x <= Math.min(within.maxX(), b.maxX() + margin); x++) {
                for (int z = Math.max(within.minZ(), b.minZ() - margin); z <= Math.min(within.maxZ(), b.maxZ() + margin); z++) {
                    int y = column(x, z).liquid(b.minY() - margin, b.maxY() + above);
                    if (y != NONE) {
                        return "a liquid at " + x + " " + y + " " + z;
                    }
                }
            }
        }
        return null;
    }

    /** One column. A set bit stands for the block at {@link #lowest} plus its index. */
    final class Column {
        private final int x;
        private final int z;
        /** Every block that is neither open nor a liquid. */
        private final BitSet solid = new BitSet();
        /** Solid blocks that are natural and stay where they are. */
        private final BitSet ground = new BitSet();
        /** Sand, gravel and the like. */
        private final BitSet loose = new BitSet();
        /** Solid blocks that are not natural. */
        private final BitSet other = new BitSet();
        private final BitSet liquid = new BitSet();
        /** Whether there is natural ground above the heights read; null until asked. */
        private Boolean groundAbove;

        private Column(int x, int z) {
            this.x = x;
            this.z = z;
            boolean held = heldBelow();
            for (int y = lowest; y <= highest; y++) {
                int i = y - lowest;
                Cell cell = source.at(x, y, z);
                switch (cell) {
                    case OPEN:
                        held = false;
                        break;
                    case WATER:
                        held = false;
                        liquid.set(i, !waterIsOpen);
                        break;
                    case LAVA:
                        held = false;
                        liquid.set(i);
                        break;
                    case OTHER:
                        held = true;
                        solid.set(i);
                        other.set(i);
                        break;
                    default:
                        held |= cell == Cell.ROCK;
                        loose.set(i, cell == Cell.LOOSE);
                        solid.set(i);
                        ground.set(i, held);
                }
            }
        }

        /** Whether a loose block at the lowest height read would stay there. */
        private boolean heldBelow() {
            int y = lowest - 1;
            while (y >= 0 && source.at(x, y, z) == Cell.LOOSE) {
                y--;
            }
            Cell under = y < 0 ? Cell.OPEN : source.at(x, y, z);
            return under == Cell.ROCK || under == Cell.OTHER;
        }

        /** The highest solid block at or below {@code from} when it is natural ground that stays there and lies no lower than {@code to}, or {@link #NONE}. */
        int floor(int from, int to) {
            int i = solid.previousSetBit(from - lowest);
            return i >= 0 && i + lowest >= to && ground.get(i) ? i + lowest : NONE;
        }

        /** True when the block at the height is natural rock; sand and gravel are none. */
        boolean rock(int y) {
            int i = y - lowest;
            return i >= 0 && ground.get(i) && !loose.get(i);
        }

        /** The lowest solid block from {@code from} up, or {@code none} when there is none below that height. */
        int firstSolid(int from, int none) {
            int i = solid.nextSetBit(Math.max(0, from - lowest));
            return i < 0 ? none : Math.min(none, i + lowest);
        }

        /** True when no solid block lies above {@code above} up to {@code upTo}. */
        boolean open(int above, int upTo) {
            return none(solid, above + 1, upTo);
        }

        /** True when every solid block above {@code above} up to {@code upTo} is natural. */
        boolean openOrNatural(int above, int upTo) {
            return none(other, above + 1, upTo);
        }

        /**
         * True when sand, gravel or the like lies above {@code above} up to {@code upTo}, or is the
         * first solid block over them. A vein in the roof of a cave hangs only until its next
         * update, which the game has already set for a new one.
         */
        boolean looseAbove(int above, int upTo) {
            if (!none(loose, above + 1, upTo)) {
                return true;
            }
            int over = solid.nextSetBit(Math.max(0, upTo + 1 - lowest));
            if (over >= 0) {
                return loose.get(over);
            }
            for (int y = Math.max(highest, upTo) + 1; y <= top; y++) {
                Cell cell = source.at(x, y, z);
                if (cell != Cell.OPEN && cell != Cell.WATER && cell != Cell.LAVA) {
                    return cell == Cell.LOOSE;
                }
            }
            return false;
        }

        /** The lowest liquid block from {@code from} up to {@code upTo}, or {@link #NONE}. */
        int liquid(int from, int upTo) {
            int i = liquid.nextSetBit(Math.max(0, from - lowest));
            return i >= 0 && i + lowest <= upTo ? i + lowest : NONE;
        }

        /** True when natural ground lies somewhere above the height. */
        boolean below(int height) {
            if (ground.nextSetBit(Math.max(0, height + 1 - lowest)) >= 0) {
                return true;
            }
            if (groundAbove == null) {
                groundAbove = false;
                for (int y = highest + 1; y <= top && !groundAbove; y++) {
                    groundAbove = source.at(x, y, z) == Cell.ROCK;
                }
            }
            return groundAbove;
        }

        private boolean none(BitSet blocks, int from, int upTo) {
            int i = blocks.nextSetBit(Math.max(0, from - lowest));
            return i < 0 || i + lowest > upTo;
        }
    }
}
