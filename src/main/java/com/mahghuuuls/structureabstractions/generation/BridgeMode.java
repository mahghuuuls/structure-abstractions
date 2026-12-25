package com.mahghuuuls.structureabstractions.generation;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import javax.annotation.Nullable;

import com.mahghuuuls.structureabstractions.definition.Assembly;
import com.mahghuuuls.structureabstractions.definition.BridgeSet;
import com.mahghuuuls.structureabstractions.definition.StructureType;
import com.mahghuuuls.structureabstractions.definition.Template;
import com.mahghuuuls.structureabstractions.definition.TemplateView;
import com.mahghuuuls.structureabstractions.api.RejectionReason;
import com.mahghuuuls.structureabstractions.geometry.Box;
import com.mahghuuuls.structureabstractions.geometry.TemplateTransform;
import com.mahghuuuls.structureabstractions.geometry.VolumeSet;
import com.mahghuuuls.structureabstractions.ledger.Candidate;
import com.mahghuuuls.structureabstractions.ledger.Placement;

/**
 * Over a gap: from its first end, which stands on the ground, the land is read row by row along the
 * bridge, and the fewest middles are taken with which the second end stands on the ground of the far
 * side. The deck lies on the highest ground of both ends. Below the middles nothing is built or kept free.
 */
final class BridgeMode extends OpenMode {

    static final BridgeMode INSTANCE = new BridgeMode();

    /** How many rows of columns a gap must have, one after the other. */
    private static final int GAP = 5;
    /** How far below the deck the ground of a gap must lie. */
    private static final int DROP = 4;
    /** How many blocks above the deck must be free. */
    private static final int HEAD = 3;

    private BridgeMode() {
    }

    @Override
    boolean findsLength() {
        return true;
    }

    /** The land under the longest bridge of a spot, one row across it for each block of its length, read as far as it is asked for. */
    private static final class Strip {
        private final Terrain terrain;
        private final Spot longest;
        private final TemplateTransform toWorld;
        private final int wide;
        /** The ground of each column of the rows read so far, or {@link Terrain#LIQUID}. */
        private final int[][] ground;
        private final Set<Long> chunks = new HashSet<>();
        private int rows;

        Strip(Terrain terrain, Spot longest) {
            this.terrain = terrain;
            this.longest = longest;
            this.toWorld = longest.template.transform(longest.rotation, longest.anchorX, 0, longest.anchorZ);
            this.wide = longest.template.sizeX();
            this.ground = new int[longest.template.sizeZ()][];
        }

        /** Reads the rows below the number; the refusal when their land cannot be read, or null. */
        @Nullable
        FoundSpot read(int to) {
            for (; rows < to; rows++) {
                int[] row = new int[wide];
                for (int i = 0; i < wide; i++) {
                    int x = toWorld.worldX(i, rows);
                    int z = toWorld.worldZ(i, rows);
                    if (chunks.add((long) (x >> 4) << 32 ^ (z >> 4 & 0xFFFFFFFFL))) {
                        FoundSpot unreadable = unreadable(terrain, x >> 4, z >> 4);
                        if (unreadable != null) {
                            return unreadable;
                        }
                    }
                    row[i] = terrain.groundHeight(x, z, false);
                }
                ground[rows] = row;
            }
            return null;
        }

        /** The columns of the rows in the world, at height 0. */
        Box columns(int from, int to) {
            return toWorld.toWorld(Box.between(0, 0, from, wide - 1, 0, to - 1));
        }

        /** Whether the biome lists of the type allow an end that covers the rows. */
        boolean biomesAllowed(int from, int to) {
            Box end = columns(from, to);
            return SiteRules.biomesAllowed(terrain, longest.type.spec(), end, (end.minX() + end.maxX()) >> 1, (end.minZ() + end.maxZ()) >> 1);
        }

        /** Whether an end can stand on the rows: no liquid. */
        boolean dry(int from, int to) {
            for (int row = from; row < to; row++) {
                for (int g : ground[row]) {
                    if (g == Terrain.LIQUID) {
                        return false;
                    }
                }
            }
            return true;
        }

        int lowest(int from, int to) {
            return Arrays.stream(ground, from, to).flatMapToInt(Arrays::stream).min().getAsInt();
        }

        int highest(int from, int to) {
            return Arrays.stream(ground, from, to).flatMapToInt(Arrays::stream).max().getAsInt();
        }

        /** Whether every column of the row is part of a gap below a deck at the height. A liquid counts, and so does a column without ground, whose height is 0. */
        boolean open(int row, int deck) {
            return Arrays.stream(ground[row]).allMatch(g -> g <= deck - DROP);
        }

        /** Whether one of the rows is part of a gap below a deck at the height, whatever its ground may differ by: an end never stands on the floor of the gap. */
        boolean anyOpen(int from, int to, int deck) {
            for (int row = from; row < to; row++) {
                if (open(row, deck)) {
                    return true;
                }
            }
            return false;
        }

        /** The first of {@link #GAP} open rows in a line among the rows, or -1. */
        int gap(int from, int to, int deck) {
            int run = 0;
            for (int row = from; row < to; row++) {
                run = open(row, deck) ? run + 1 : 0;
                if (run == GAP) {
                    return row - GAP + 1;
                }
            }
            return -1;
        }
    }

    /** The first end, then for each number of middles the gap, the far side, the deck between them; then the foundation and entrances of the bridge that was found. */
    @Override
    FoundSpot fit(Terrain terrain, Spot spot) {
        Spot longest = spot.turns.get(0);
        StructureType type = spot.type;
        BridgeSet bridge = type.bridge();
        Strip strip = new Strip(terrain, longest);
        int variation = type.maxGroundVariation();
        int start = bridge.first().sizeZ();
        int step = bridge.middle().sizeZ();
        int end = bridge.second().sizeZ();
        if (!strip.biomesAllowed(0, start)) {
            return FoundSpot.refused(RejectionReason.BIOME, null);
        }
        FoundSpot unreadable = strip.read(start);
        if (unreadable != null) {
            return unreadable;
        }
        if (!strip.dry(0, start)) {
            return FoundSpot.refused(RejectionReason.LIQUID, "its first end would stand in a liquid");
        }
        int low = strip.lowest(0, start);
        int high = strip.highest(0, start);
        if (high - low > variation) {
            return FoundSpot.refused(RejectionReason.TERRAIN, "the ground under its first end is at y " + low + " to " + high);
        }
        // The deck lies on the higher side, so it can be no lower than this end and no higher than the variation allows.
        String wrong = null;
        for (int middles = 1; middles <= bridge.mostMiddles(); middles++) {
            int far = start + middles * step;
            unreadable = strip.read(far);
            if (unreadable != null) {
                return unreadable;
            }
            for (int row = far - step; row < far; row++) {
                String wall = null;
                for (int deck = high; deck <= low + variation; deck++) {
                    wall = blocked(terrain, strip, row, longest, deck);
                    if (wall == null) {
                        break;
                    }
                }
                if (wall != null) {
                    return FoundSpot.refused(RejectionReason.TERRAIN, wall);
                }
            }
            if (middles == 1 && !beginsWithin(strip, start, far, low + variation)) {
                return FoundSpot.refused(RejectionReason.TERRAIN, "no gap begins within " + step + " blocks of its first end");
            }
            unreadable = strip.read(far + end);
            if (unreadable != null) {
                return unreadable;
            }
            if (!strip.dry(far, far + end)) {
                continue;
            }
            int deck = Math.max(high, strip.highest(far, far + end));
            if (deck - Math.min(low, strip.lowest(far, far + end)) > variation) {
                continue;
            }
            if (strip.anyOpen(0, start, deck) || strip.anyOpen(far, far + end, deck)) {
                wrong = "an end would stand " + DROP + " or more blocks below the deck";
                continue;
            }
            int gap = strip.gap(start, far, deck);
            if (gap < 0 || gap >= start + step) {
                wrong = "no gap of " + GAP + " blocks and " + DROP + " deep begins within " + step + " blocks of its first end";
                continue;
            }
            String wall = null;
            for (int row = start; row < far && wall == null; row++) {
                wall = blocked(terrain, strip, row, longest, deck);
            }
            if (wall != null) {
                wrong = wall;
                continue;
            }
            return strip.biomesAllowed(far, far + end) ? found(terrain, longest, strip, middles, deck) : FoundSpot.refused(RejectionReason.BIOME, null);
        }
        return FoundSpot.refused(RejectionReason.TERRAIN, wrong != null ? wrong : "no ground for its second end within " + longest.template.sizeZ() + " blocks");
    }

    private static boolean beginsWithin(Strip strip, int from, int to, int highestDeck) {
        for (int row = from; row < to; row++) {
            if (strip.open(row, highestDeck)) {
                return true;
            }
        }
        return false;
    }

    /** Why the row of a middle is not free above a deck at the height, or null when it is. */
    @Nullable
    private static String blocked(Terrain terrain, Strip strip, int row, Spot longest, int deck) {
        VolumeSet clear = null;
        for (int i = 0; i < strip.wide; i++) {
            int x = strip.toWorld.worldX(i, row);
            int z = strip.toWorld.worldZ(i, row);
            int ground = strip.ground[row][i];
            if (ground != Terrain.LIQUID && ground <= deck) {
                continue;
            }
            if (clear == null) {
                clear = longest.view.clear().offset(longest.anchorX, deck - longest.template.declarations().groundLevel(), longest.anchorZ);
            }
            String wall = blocked(terrain, x, z, deck, clear);
            if (wall != null) {
                return wall;
            }
        }
        return null;
    }

    /** Why the space above the deck is not free in a column, or null when it is or a clear space of the bridge frees it. */
    @Nullable
    private static String blocked(Terrain terrain, int x, int z, int deck, VolumeSet clear) {
        for (int y = deck + 1; y <= deck + HEAD; y++) {
            if (terrain.cell(x, y, z) != OpenSpace.Cell.OPEN && !clear.contains(x, y, z)) {
                return "the way over its deck at y " + deck + " is blocked at " + x + " " + y + " " + z;
            }
        }
        return null;
    }

    /** The bridge of so many middles with its deck at the height, its first end where that of the longest one is. */
    private static FoundSpot found(Terrain terrain, Spot longest, Strip strip, int middles, int deck) {
        Template template = longest.type.bridge().template(middles);
        Box firstEnd = Box.between(0, 0, 0, 0, 0, 0);
        Box there = strip.toWorld.toWorld(firstEnd);
        Box here = template.transform(longest.rotation, 0, 0, 0).toWorld(firstEnd);
        Spot used = new Spot(longest.mode, longest.type, template, longest.rotation, there.minX() - here.minX(), there.minZ() - here.minZ(),
                longest.heightStart, longest.ahead);
        int groundLevel = template.declarations().groundLevel();
        int anchorY = deck - groundLevel;
        if (anchorY < 1 || Math.max(anchorY + template.sizeY(), deck + HEAD + 1) > terrain.buildHeight()) {
            return FoundSpot.refused(RejectionReason.TERRAIN, "with its deck at y " + deck + " the bridge does not fit into the world");
        }
        Foundation foundation = SurfaceMode.foundation(terrain, used.view, used.anchorX, anchorY, used.anchorZ, used.type.foundationDepth());
        if (foundation == null) {
            return FoundSpot.refused(RejectionReason.TERRAIN, "a floor column of an end has no ground within the foundation depth of " + used.type.foundationDepth(), -1);
        }
        String wrong = SurfaceMode.thinLand(terrain, used, anchorY);
        if (wrong == null && !SurfaceMode.ownEntrancesOpen(terrain, template, used.view, used.rotation, used.anchorX, anchorY, used.anchorZ)) {
            wrong = "an entrance of its own would be blocked";
        }
        if (wrong != null) {
            return FoundSpot.refused(RejectionReason.TERRAIN, wrong, foundation.deepest());
        }
        Box way = Box.between(0, groundLevel, 0, template.sizeX() - 1, groundLevel + HEAD, template.sizeZ() - 1);
        return FoundSpot.at(anchorY, foundation, VolumeSet.of(template.transform(used.rotation, used.anchorX, anchorY, used.anchorZ).toWorld(way))).of(used);
    }

    @Override
    Candidate withSettings(Candidate candidate, StructureType type, FoundSpot fit) {
        return candidate.withPlanSettings(type.maxGroundVariation(), type.foundationDepth(), false, false).bridge();
    }

    /** The ground of the part's columns of both ends, the free space over the deck between them, and the foundation. */
    @Override
    PartBuilder.Check check(Terrain terrain, Placement p, Template template, Box columns, Box area) {
        List<Assembly.Piece> pieces = p.assembly().pieces();
        int start = pieces.get(1).z();
        int far = pieces.get(pieces.size() - 1).z();
        int deck = p.anchorY() + template.declarations().groundLevel();
        TemplateView view = template.view(p.libraryRotation());
        VolumeSet clear = view.clear().offset(p.anchorX(), p.anchorY(), p.anchorZ());
        Boulders boulders = new Boulders(terrain, p, view);
        LostGround lost = new LostGround(p.foundation());
        TemplateTransform t = template.transform(p.libraryRotation(), p.anchorX(), p.anchorY(), p.anchorZ());
        for (int x = columns.minX(); x <= columns.maxX(); x++) {
            for (int z = columns.minZ(); z <= columns.maxZ(); z++) {
                Box own = t.toTemplate(Box.between(x, p.anchorY(), z, x, p.anchorY(), z));
                if (own.minX() < 0 || own.minX() >= template.sizeX() || own.minZ() < 0 || own.minZ() >= template.sizeZ()) {
                    // Only a declared space of a piece reaches here.
                    continue;
                }
                if (own.minZ() >= start && own.minZ() < far) {
                    String wall = blocked(terrain, x, z, deck, clear);
                    if (wall != null) {
                        return PartBuilder.Check.fail("ground changed", wall);
                    }
                    continue;
                }
                int ground = boulders.under(x, z, terrain.groundHeight(x, z, false), deck - p.planGroundVariation(), deck, false);
                if (ground == Terrain.LIQUID) {
                    return PartBuilder.Check.fail("ground changed", "the column at " + x + " " + z + " under an end is topped by a liquid");
                }
                ground = SurfaceMode.groundUnderTree(terrain, x, z, ground, deck - p.planGroundVariation());
                if (ground > deck) {
                    return PartBuilder.Check.fail("ground changed", "the ground at " + x + " " + z + " under an end is at y " + ground + ", above y " + deck
                            + ", the highest planned for it");
                }
                if (ground < deck - p.planGroundVariation()) {
                    lost.add(x, z);
                }
            }
        }
        return SurfaceMode.foundationCheck(terrain, p, template, area, lost);
    }
}
