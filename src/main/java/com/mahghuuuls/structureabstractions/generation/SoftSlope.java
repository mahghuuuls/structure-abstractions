package com.mahghuuuls.structureabstractions.generation;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import javax.annotation.Nullable;

import com.mahghuuuls.structureabstractions.definition.FloorColumn;
import com.mahghuuuls.structureabstractions.definition.StructureType;
import com.mahghuuuls.structureabstractions.definition.Template;
import com.mahghuuuls.structureabstractions.definition.TemplateView;
import com.mahghuuuls.structureabstractions.geometry.Box;
import com.mahghuuuls.structureabstractions.geometry.VolumeSet;
import com.mahghuuuls.structureabstractions.ledger.Placement;
import com.mahghuuuls.structureabstractions.ledger.SiteWork;

import net.minecraft.block.BlockCactus;
import net.minecraft.block.BlockChorusFlower;
import net.minecraft.block.BlockChorusPlant;
import net.minecraft.block.BlockOre;
import net.minecraft.block.BlockRedstoneOre;
import net.minecraft.block.BlockSilverfish;
import net.minecraft.block.material.Material;
import net.minecraft.block.state.IBlockState;
import net.minecraft.init.Blocks;
import net.minecraft.util.EnumFacing;

/**
 * The slope around a structure on the ground: in the columns beside its floor the ground is raised, one
 * block below the floor in the first column and one lower in each column farther out. It only adds blocks,
 * those of the land it lies on. A column that holds something else than ground and small plants, or that
 * must stay as it is for the structure, is left out, and so is one that falls away deeper than a
 * foundation may reach: the slope ends there. What it reads never refuses a spot.
 */
final class SoftSlope {

    private final TemplateView view;
    private final int groundLevel;
    private final int width;
    private final int depth;
    /** The columns of the slope with the floor inside them, relative to the anchor. */
    private final Box around;
    /** How far each of them lies from the nearest floor column; 0 for the floor itself and for a column too far from it. */
    private final byte[] far;

    /** @param depth the most a column's ground may lie below the floor */
    SoftSlope(Template template, TemplateView view, int width, int depth) {
        this.view = view;
        this.groundLevel = template.declarations().groundLevel();
        this.width = width;
        this.depth = depth;
        this.around = around(view, width);
        this.far = distances();
    }

    /** The slope of a type at a spot, or null for a type without one. */
    @Nullable
    private static SoftSlope of(SiteMode.Spot spot) {
        StructureType type = spot.type;
        return type.slopeWidth() == 0 ? null : new SoftSlope(spot.template, spot.view, type.slopeWidth(), type.foundationDepth());
    }

    /** The columns the widest slope of a type can lie in, with the floor inside them, or the given columns for a type without one. */
    static Box columns(StructureType type, TemplateView view, int anchorX, int anchorZ, Box columns) {
        return type.slopeWidth() == 0 ? columns : columns.union(around(view, type.slopeWidth()).offset(anchorX, 0, anchorZ));
    }

    private static Box around(TemplateView view, int width) {
        Box floor = null;
        for (FloorColumn c : view.floorColumns()) {
            Box one = Box.between(c.x(), 0, c.z(), c.x(), 0, c.z());
            floor = floor == null ? one : floor.union(one);
        }
        return floor == null ? view.extent() : Box.between(floor.minX() - width, 0, floor.minZ() - width, floor.maxX() + width, 0, floor.maxZ() + width);
    }

    /** By steps to any of the eight columns beside one, so a corner of the slope can be walked too. */
    private byte[] distances() {
        byte[] steps = new byte[around.sizeX() * around.sizeZ()];
        Arrays.fill(steps, (byte) -1);
        ArrayDeque<int[]> next = new ArrayDeque<>();
        for (FloorColumn c : view.floorColumns()) {
            steps[index(c.x(), c.z())] = 0;
            next.add(new int[] {c.x(), c.z()});
        }
        while (!next.isEmpty()) {
            int[] at = next.remove();
            int here = steps[index(at[0], at[1])];
            for (int x = Math.max(at[0] - 1, around.minX()); here < width && x <= Math.min(at[0] + 1, around.maxX()); x++) {
                for (int z = Math.max(at[1] - 1, around.minZ()); z <= Math.min(at[1] + 1, around.maxZ()); z++) {
                    if (steps[index(x, z)] < 0) {
                        steps[index(x, z)] = (byte) (here + 1);
                        next.add(new int[] {x, z});
                    }
                }
            }
        }
        for (int i = 0; i < steps.length; i++) {
            steps[i] = (byte) Math.max(0, steps[i]);
        }
        return steps;
    }

    private int index(int x, int z) {
        return (x - around.minX()) * around.sizeZ() + z - around.minZ();
    }

    /** The spot that was found with the slope beside it, or why its land cannot be read; unchanged for a type without a slope. */
    static FoundSpot beside(Terrain terrain, SiteMode.Spot spot, FoundSpot found) {
        SoftSlope slope = of(spot);
        if (slope == null) {
            return found;
        }
        for (int[] chunk : SiteMode.cornersFirst(spot.land)) {
            FoundSpot unreadable = SiteMode.unreadable(terrain, chunk[0], chunk[1]);
            if (unreadable != null) {
                return unreadable;
            }
        }
        return found.withSlope(slope.work(terrain, spot.anchorX, found.anchorY, spot.anchorZ, spot.land), slope.most(spot.anchorX, found.anchorY, spot.anchorZ));
    }

    /** What the slope of a placement adds in the columns, on the land as it is now. */
    static SiteWork work(Terrain terrain, Placement p, Template template, Box columns) {
        return new SoftSlope(template, template.view(p.libraryRotation()), p.slope(), p.planFoundationDepth()).work(terrain, p.anchorX(), p.anchorY(), p.anchorZ(), columns);
    }

    /** The columns of a placement's slope with its floor inside them. */
    static Box columns(Placement p, TemplateView view) {
        return around(view, p.slope()).offset(p.anchorX(), 0, p.anchorZ());
    }

    /** Every cell the slope can fill whatever the land is: from the floor down as far as the ground may lie below it. */
    private VolumeSet most(int anchorX, int anchorY, int anchorZ) {
        int floor = anchorY + groundLevel;
        int lowest = Math.max(0, floor - depth + 1);
        List<Box> boxes = new ArrayList<>();
        if (lowest > floor) {
            return VolumeSet.empty();
        }
        for (int x = around.minX(); x <= around.maxX(); x++) {
            for (int z = around.minZ(); z <= around.maxZ(); z++) {
                if (far[index(x, z)] > 0) {
                    boxes.add(Box.between(anchorX + x, lowest, anchorZ + z, anchorX + x, floor, anchorZ + z));
                }
            }
        }
        return Foundation.merged(boxes);
    }

    private SiteWork work(Terrain terrain, int anchorX, int anchorY, int anchorZ, Box columns) {
        SiteWork work = new SiteWork();
        Box here = around.offset(anchorX, 0, anchorZ).withinColumns(columns);
        if (here == null) {
            return work;
        }
        List<Box> kept = new ArrayList<>(view.accessRoutesAt(anchorX, anchorY, anchorZ));
        kept.addAll(view.accessSupport().union(view.preserve()).offset(anchorX, anchorY, anchorZ).boxes());
        VolumeSet clear = view.clear().offset(anchorX, anchorY, anchorZ);
        int floor = anchorY + groundLevel;
        for (int x = here.minX(); x <= here.maxX(); x++) {
            for (int z = here.minZ(); z <= here.maxZ(); z++) {
                int away = far[index(x - anchorX, z - anchorZ)];
                if (away > 0 && !over(kept, x, z)) {
                    raise(terrain, x, z, floor - away, floor, clear, work);
                }
            }
        }
        return work;
    }

    private static boolean over(List<Box> boxes, int x, int z) {
        for (Box b : boxes) {
            if (x >= b.minX() && x <= b.maxX() && z >= b.minZ() && z <= b.maxZ()) {
                return true;
            }
        }
        return false;
    }

    /** Raises the ground of a column to {@code top}, or leaves the column as it is. */
    private void raise(Terrain terrain, int x, int z, int top, int floor, VolumeSet clear, SiteWork work) {
        if (!terrain.roofed()) {
            int surface = terrain.groundHeight(x, z, false);
            if (surface == Terrain.LIQUID || surface >= top) {
                return;
            }
        }
        int lowest = Math.max(0, floor - depth);
        int ground = top;
        while (ground >= lowest && givesWay(terrain.block(x, ground, z))) {
            ground--;
        }
        if (ground == top || ground < lowest || terrain.groundBelow(x, ground, z, 0) != ground) {
            return;
        }
        IBlockState surface = terrain.block(x, ground, z);
        if (!soil(surface)) {
            return;
        }
        // A plant that is taller than the slope would hang in the air.
        int above = top + 1;
        while (above <= floor && plant(terrain.block(x, above, z))) {
            above++;
        }
        if (plant(terrain.block(x, above, z))) {
            return;
        }
        for (int y = ground + 1; y <= top + 1; y++) {
            if (y <= top && clear.contains(x, y, z) || besideCactus(terrain, x, y, z)) {
                return;
            }
        }
        IBlockState below = ground == 0 ? null : terrain.block(x, ground - 1, z);
        if (top > ground + 1) {
            work.add(x, z, ground + 1, top - 1, soil(below) ? below : surface);
        }
        work.add(x, z, top, top, surface);
        IBlockState snow = terrain.block(x, ground + 1, z);
        if (snow.getBlock() == Blocks.SNOW_LAYER && !clear.contains(x, top + 1, z)) {
            work.add(x, z, top + 1, top + 1, snow);
        } else if (above > top + 1) {
            work.add(x, z, top + 1, above - 1, Blocks.AIR.getDefaultState());
        }
    }

    /** What the slope may cover: air, fire, layers of snow and small plants, those of other mods only when the game itself lets a block replace them. */
    private static boolean givesWay(@Nullable IBlockState state) {
        return state != null && (state.getMaterial() == Material.AIR || state.getMaterial() == Material.FIRE || state.getMaterial() == Material.SNOW || plant(state));
    }

    private static boolean plant(@Nullable IBlockState state) {
        return state != null && (state.getMaterial() == Material.PLANTS || state.getMaterial() == Material.VINE)
                && !(state.getBlock() instanceof BlockChorusPlant || state.getBlock() instanceof BlockChorusFlower)
                && (state.getMaterial().isReplaceable() || "minecraft".equals(state.getBlock().getRegistryName().getNamespace()));
    }

    /** Natural ground that a slope is made of: no ice, and nothing that somebody would dig for. */
    private static boolean soil(@Nullable IBlockState state) {
        return state != null && BlockKinds.naturalGround(state) && state.getMaterial() != Material.ICE && state.getMaterial() != Material.PACKED_ICE
                && !(state.getBlock() instanceof BlockOre || state.getBlock() instanceof BlockRedstoneOre || state.getBlock() instanceof BlockSilverfish);
    }

    /** A cactus breaks when a block comes beside it. */
    private static boolean besideCactus(Terrain terrain, int x, int y, int z) {
        for (EnumFacing side : EnumFacing.HORIZONTALS) {
            IBlockState there = terrain.block(x + side.getXOffset(), y, z + side.getZOffset());
            if (there != null && there.getBlock() instanceof BlockCactus) {
                return true;
            }
        }
        return false;
    }
}
