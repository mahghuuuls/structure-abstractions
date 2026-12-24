package com.mahghuuuls.structureabstractions.generation;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import javax.annotation.Nullable;

import com.mahghuuuls.structureabstractions.geometry.Box;
import com.mahghuuuls.structureabstractions.ledger.SiteWork;
import com.mahghuuuls.structureabstractions.ledger.WayIn;
import net.minecraft.block.state.IBlockState;
import net.minecraft.init.Blocks;
import net.minecraft.util.EnumFacing;

/**
 * What is dug and set for a way in, worked out from the blocks that are there: a block below every
 * step without ground, a block instead of sand, gravel or soil right above a step, and the lining when
 * the author picked one. Also whether the land still lets the way be dug.
 */
final class WayDigging {

    private WayDigging() {
    }

    /**
     * The work of a way in the columns given. Where the land is only a preview its rock is not known,
     * so a way without a lining gets its blocks when the part is built.
     *
     * @param dug     the cells to dig, one box for each step from the door on
     * @param columns the columns to work out, or null for all
     */
    static SiteWork work(Terrain terrain, WayIn way, List<Box> dug, @Nullable Box columns) {
        SiteWork work = new SiteWork();
        IBlockState rock = way.lining() != null ? way.lining() : rock(terrain, dug, columns);
        for (Box step : dug) {
            work.dig(step);
        }
        if (rock == null) {
            return work;
        }
        for (Box step : dug) {
            Box here = columns == null ? step : step.withinColumns(columns);
            if (here != null) {
                for (int x = here.minX(); x <= here.maxX(); x++) {
                    for (int z = here.minZ(); z <= here.maxZ(); z++) {
                        if (way.lining() != null ? lined(terrain, x, step.minY() - 1, z) : !UndergroundFit.holds(terrain::undergroundKind, x, step.minY() - 1, z)) {
                            work.add(x, z, step.minY() - 1, step.minY() - 1, rock);
                        }
                        if (way.lining() != null ? lined(terrain, x, step.maxY() + 1, z) : mayFall(terrain, x, step.maxY() + 1, z)) {
                            work.add(x, z, step.maxY() + 1, step.maxY() + 1, rock);
                        }
                    }
                }
            }
            if (way.lining() != null) {
                for (Box wall : walls(step, way.direction())) {
                    Box part = columns == null ? wall : wall.withinColumns(columns);
                    if (part != null) {
                        line(terrain, work, part, rock);
                    }
                }
            }
        }
        return work;
    }

    /** The two walls of a step, with the edges at its floor and roof. */
    private static List<Box> walls(Box step, EnumFacing direction) {
        List<Box> walls = new ArrayList<>();
        int low = step.minY() - 1;
        int high = step.maxY() + 1;
        if (direction.getAxis() == EnumFacing.Axis.X) {
            walls.add(Box.between(step.minX(), low, step.minZ() - 1, step.maxX(), high, step.minZ() - 1));
            walls.add(Box.between(step.minX(), low, step.maxZ() + 1, step.maxX(), high, step.maxZ() + 1));
        } else {
            walls.add(Box.between(step.minX() - 1, low, step.minZ(), step.minX() - 1, high, step.maxZ()));
            walls.add(Box.between(step.maxX() + 1, low, step.minZ(), step.maxX() + 1, high, step.maxZ()));
        }
        return walls;
    }

    private static void line(Terrain terrain, SiteWork work, Box wall, IBlockState lining) {
        for (int x = wall.minX(); x <= wall.maxX(); x++) {
            for (int z = wall.minZ(); z <= wall.maxZ(); z++) {
                int from = wall.minY();
                for (int y = from; y <= wall.maxY() + 1; y++) {
                    if (y > wall.maxY() || !lined(terrain, x, y, z)) {
                        if (from < y) {
                            work.add(x, z, from, y - 1, lining);
                        }
                        from = y + 1;
                    }
                }
            }
        }
    }

    /** The lining takes the place of rock and open space, never of a block that somebody built. */
    private static boolean lined(Terrain terrain, int x, int y, int z) {
        return y >= 0 && WaySearch.natural(terrain.cell(x, y, z));
    }

    /** Whether the block falls into a way below it, now or once the game has put a patch of sand beside a river: such a patch takes the place of dirt. */
    private static boolean mayFall(Terrain terrain, int x, int y, int z) {
        IBlockState state = terrain.block(x, y, z);
        return terrain.undergroundKind(x, y, z) == ChunkSummary.Kind.FALLING || state != null && state.getBlock() == Blocks.DIRT;
    }

    /** The rock that the way cuts through most often in the columns, or beside it when it cuts none, never soil; null where only a preview is known. */
    @Nullable
    private static IBlockState rock(Terrain terrain, List<Box> dug, @Nullable Box columns) {
        Map<IBlockState, Integer> found = new LinkedHashMap<>();
        for (int around = 0; around <= 1 && found.isEmpty(); around++) {
            for (Box step : dug) {
                Box here = columns == null ? step : step.withinColumns(columns);
                if (here == null) {
                    continue;
                }
                for (int x = here.minX() - around; x <= here.maxX() + around; x++) {
                    for (int z = here.minZ() - around; z <= here.maxZ() + around; z++) {
                        for (int y = Math.max(0, here.minY() - around); y <= here.maxY() + around; y++) {
                            IBlockState state = terrain.block(x, y, z);
                            if (state == null) {
                                return null;
                            }
                            if (terrain.cell(x, y, z) == OpenSpace.Cell.ROCK && state.isFullCube() && state.getBlock() != Blocks.DIRT && state.getBlock() != Blocks.GRASS) {
                                found.merge(state, 1, Integer::sum);
                            }
                        }
                    }
                }
            }
        }
        IBlockState most = Blocks.STONE.getDefaultState();
        int times = 0;
        for (Map.Entry<IBlockState, Integer> e : found.entrySet()) {
            if (e.getValue() > times) {
                most = e.getKey();
                times = e.getValue();
            }
        }
        return most;
    }

    /**
     * Why the way cannot be dug in the area any more, or null: something in its cells is no natural ground, or a liquid lies in it or beside it.
     * A boulder that the game or a land mod put at the mouth of a surface path since it was planned is dug away.
     */
    @Nullable
    static String wrong(Terrain terrain, WayIn.Kind kind, List<Box> dug, Box area) {
        for (Box step : dug) {
            // The cells of the area with the columns around them, and the columns of the area beside a step of the next part, where a lining is set.
            Box here = step.withinColumns(area);
            for (int x = step.minX() - 1; x <= step.maxX() + 1; x++) {
                for (int z = step.minZ() - 1; z <= step.maxZ() + 1; z++) {
                    if (!over(area, x, z, 0) && (here == null || !over(here, x, z, 1))) {
                        continue;
                    }
                    for (int y = step.minY() - 1; y <= step.maxY() + 1; y++) {
                        OpenSpace.Cell cell = terrain.cell(x, y, z);
                        boolean liquid = cell == OpenSpace.Cell.WATER || cell == OpenSpace.Cell.LAVA;
                        if (liquid || here != null && here.contains(x, y, z) && !WaySearch.natural(cell) && !(kind == WayIn.Kind.SURFACE && boulder(terrain.block(x, y, z)))) {
                            return "the block at " + x + " " + y + " " + z + (liquid ? " in or beside" : " in") + " the way in is "
                                    + cell.name().toLowerCase(Locale.ROOT);
                        }
                    }
                }
            }
        }
        return null;
    }

    /** A block of the boulders that the game and some mods set on the land. */
    static boolean boulder(@Nullable IBlockState state) {
        return state != null && (state.getBlock() == Blocks.MOSSY_COBBLESTONE || state.getBlock() == Blocks.COBBLESTONE);
    }

    private static boolean over(Box b, int x, int z, int beside) {
        return x >= b.minX() - beside && x <= b.maxX() + beside && z >= b.minZ() - beside && z <= b.maxZ() + beside;
    }

    /** Whether a way has steps or a lining in the area. */
    static boolean in(WayIn way, List<Box> dug, Box area) {
        int wall = way.lining() == null ? 0 : 1;
        Box near = Box.between(area.minX() - wall, area.minY(), area.minZ() - wall, area.maxX() + wall, area.maxY(), area.maxZ() + wall);
        for (Box step : dug) {
            if (step.withinColumns(near) != null) {
                return true;
            }
        }
        return false;
    }
}
