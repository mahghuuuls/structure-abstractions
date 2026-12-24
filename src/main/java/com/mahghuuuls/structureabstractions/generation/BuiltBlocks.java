package com.mahghuuuls.structureabstractions.generation;

import java.util.IdentityHashMap;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Predicate;

import javax.annotation.Nullable;

import com.mahghuuuls.structureabstractions.definition.ChunkBlocks;
import com.mahghuuuls.structureabstractions.definition.FloorColumn;
import com.mahghuuuls.structureabstractions.definition.Rotations;
import com.mahghuuuls.structureabstractions.definition.Template;
import com.mahghuuuls.structureabstractions.definition.TemplateBlock;
import com.mahghuuuls.structureabstractions.definition.TemplateView;
import com.mahghuuuls.structureabstractions.geometry.Box;
import com.mahghuuuls.structureabstractions.geometry.TemplateTransform;
import com.mahghuuuls.structureabstractions.geometry.VolumeSet;
import com.mahghuuuls.structureabstractions.ledger.IslandRecord;
import com.mahghuuuls.structureabstractions.ledger.Placement;
import com.mahghuuuls.structureabstractions.ledger.SiteWork;

import net.minecraft.block.Block;
import net.minecraft.block.state.IBlockState;
import net.minecraft.util.Rotation;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

/**
 * The blocks a build placed, by world position: the template's non-air blocks, turned, and the
 * fill beside them, a foundation's, an island's or other site work, as the builder writes them. Clear-space air is not a placed block. Rebuilt
 * from the placement's record, so it can be asked after a restart. Also the one rule for whether
 * what a build did is still in the world ({@link #changed}).
 */
public final class BuiltBlocks implements ChunkBlocks.Source {

    private final Template template;
    private final Placement placement;
    private final int written;
    private final boolean withFoundation;
    private final TemplateTransform transform;
    private final Map<IBlockState, IBlockState> turned = new IdentityHashMap<>();

    /**
     * Only the first {@code written} blocks of the template, for a build that did not write them
     * all; the foundation is written before them.
     */
    private BuiltBlocks(Template template, Placement placement, int written, boolean withFoundation) {
        this.template = template;
        this.placement = placement;
        this.written = written;
        this.withFoundation = withFoundation;
        this.transform = template.transform(placement.libraryRotation(), placement.anchorX(), placement.anchorY(), placement.anchorZ());
    }

    /** What the finished build of a placement placed, from this template (the one its record names). */
    public static BuiltBlocks of(Template template, Placement placement) {
        return new BuiltBlocks(template, placement, template.blocks().size(), true);
    }

    /** As {@link #of}, without anything beside the template. */
    public static BuiltBlocks ofTemplateOnly(Template template, Placement placement) {
        return new BuiltBlocks(template, placement, template.blocks().size(), false);
    }

    /**
     * Whether the template is the one the placement was planned with: the identities match, or the
     * record has none (0).
     */
    public static boolean sameTemplate(Template template, Placement placement) {
        return placement.templateIdentity() == 0L || placement.templateIdentity() == template.identity();
    }

    @Override
    public Box columns() {
        Box own = template.view(placement.libraryRotation()).whole().offset(placement.anchorX(), placement.anchorY(), placement.anchorZ());
        Box work = withFoundation ? placement.work().bounds() : null;
        return work == null ? own : own.union(work);
    }

    @Override
    public ChunkBlocks in(int chunkX, int chunkZ) {
        ChunkBlocks out = new ChunkBlocks(chunkX, chunkZ);
        Box chunk = chunkColumns(chunkX, chunkZ);
        Rotation rotation = Rotations.toMinecraft(placement.libraryRotation());
        Foundation foundation = !withFoundation ? Foundation.NONE : Foundation.fromRecord(placement.foundation(),
                template.view(placement.libraryRotation()), placement.anchorX(), placement.anchorZ(), chunk);
        for (Foundation.Fill fill : foundation.fills()) {
            IBlockState state = PlacementBuilder.foundationBlock(fill.bottom, rotation);
            for (int y = fill.box.minY(); y <= fill.box.maxY(); y++) {
                out.put(fill.box.minX(), y, fill.box.minZ(), state);
            }
        }
        if (withFoundation) {
            added(placement, template, chunk, (column, state) -> {
                for (int y = column.minY(); y <= column.maxY() && state != null; y++) {
                    out.put(column.minX(), y, column.minZ(), state);
                }
            });
        }
        for (TemplateBlock block : template.blocks().in(transform.toTemplate(chunk), written)) {
            if (!block.air()) {
                out.put(transform.worldX(block.x(), block.z()), transform.worldY(block.y()), transform.worldZ(block.x(), block.z()),
                        turned.computeIfAbsent(block.state(), s -> s.withRotation(rotation)));
            }
        }
        return out;
    }

    /** Hands out what a build adds beside the template apart from a foundation, in the columns given: an island's fill and the other site work. */
    static void added(Placement placement, Template template, Box columns, SiteWork.Visitor out) {
        IBlockState state = fillBlock(placement);
        fill(placement, template, columns, column -> out.added(column, state));
        placement.work().in(columns, out);
    }

    /** The block an island is filled with below its template, or null when the placement is no island or the block is not registered now. */
    @Nullable
    @SuppressWarnings("deprecation")
    static IBlockState fillBlock(Placement placement) {
        IslandRecord island = placement.island();
        return island == null || !Block.REGISTRY.containsKey(island.block()) ? null
                : Block.REGISTRY.getObject(island.block()).getStateFromMeta(island.metadata());
    }

    /**
     * The cells an island fills in the columns given, as boxes of one column each: under every column that
     * stands on the sea floor, from the height its record names up to its lowest template block, except
     * what the template clears or preserves. None for a placement that is no island. The one place that
     * knows which cells are fill.
     */
    static void fill(Placement placement, Template template, Box columns, Consumer<Box> out) {
        IslandRecord island = placement.island();
        if (island == null) {
            return;
        }
        fill(island, template.view(placement.libraryRotation()), placement.anchorX(), placement.anchorY(), placement.anchorZ(), columns, out);
    }

    /** As {@link #fill(Placement, Template, Box, Consumer)}, for an island that is not placed yet. */
    static void fill(IslandRecord island, TemplateView view, int anchorX, int anchorY, int anchorZ, Box columns, Consumer<Box> out) {
        VolumeSet keep = view.preserve().union(view.clear()).offset(anchorX, anchorY, anchorZ);
        for (FloorColumn c : view.floorColumns()) {
            int x = anchorX + c.x();
            int z = anchorZ + c.z();
            if (x < columns.minX() || x > columns.maxX() || z < columns.minZ() || z > columns.maxZ() || island.lowest(x, z) == IslandRecord.NONE) {
                continue;
            }
            int top = anchorY + c.bottomY() - 1;
            int from = island.lowest(x, z);
            for (int y = from; y <= top + 1; y++) {
                if (y > top || keep.contains(x, y, z)) {
                    if (from < y) {
                        out.accept(Box.between(x, from, z, x, y - 1, z));
                    }
                    from = y + 1;
                }
            }
        }
    }

    private static Box chunkColumns(int chunkX, int chunkZ) {
        return Box.ofSize(chunkX << 4, 0, chunkZ << 4, 16, 1, 16);
    }

    /** The world as {@link #changed} reads it. */
    interface Blocks {
        Block at(BlockPos pos);

        boolean air(BlockPos pos);

        static Blocks in(World world) {
            return new Blocks() {
                @Override
                public Block at(BlockPos pos) {
                    return world.getBlockState(pos).getBlock();
                }

                @Override
                public boolean air(BlockPos pos) {
                    return world.isAirBlock(pos);
                }
            };
        }
    }

    /**
     * Where the world no longer holds what a build did, as a short text, or null when it does:
     * every block it placed, also beside the template, is still that block, and every other cell of its
     * clear spaces is still air. Entrance route cells are left out, as they have their own recheck.
     * It does not guess who changed a cell: the work of a marker's handler counts as a change too.
     *
     * @param written how many of the template's blocks, in order, the build wrote; more than none
     * @param built   the cells the build came to
     */
    @Nullable
    static String changed(Template template, Placement p, int written, Predicate<BlockPos> built, Blocks world) {
        BuiltBlocks all = new BuiltBlocks(template, p, written, true);
        VolumeSet routes = VolumeSet.of(p.accessRoutes());
        VolumeSet clear = template.view(p.libraryRotation()).clear().offset(p.anchorX(), p.anchorY(), p.anchorZ());
        Box columns = clear.isEmpty() ? all.columns() : all.columns().union(clear.bounds());
        for (int cx = columns.minX() >> 4; cx <= columns.maxX() >> 4; cx++) {
            for (int cz = columns.minZ() >> 4; cz <= columns.maxZ() >> 4; cz++) {
                String changed = changed(all.in(cx, cz), clear, routes, chunkColumns(cx, cz), built, world);
                if (changed != null) {
                    return changed;
                }
            }
        }
        return null;
    }

    @Nullable
    private static String changed(ChunkBlocks placed, VolumeSet clear, VolumeSet routes, Box chunk, Predicate<BlockPos> built, Blocks world) {
        String[] changed = new String[1];
        placed.forEach((x, y, z, state) -> {
            BlockPos at = new BlockPos(x, y, z);
            if (changed[0] == null && built.test(at) && world.at(at) != state.getBlock()) {
                changed[0] = "the " + state.getBlock().getRegistryName() + " it placed at " + xyz(at) + " is " + world.at(at).getRegistryName() + " now";
            }
        });
        if (changed[0] != null) {
            return changed[0];
        }
        for (Box box : clear.boxes()) {
            Box here = box.withinColumns(chunk);
            if (here == null) {
                continue;
            }
            for (BlockPos at : BlockPos.getAllInBox(new BlockPos(here.minX(), here.minY(), here.minZ()), new BlockPos(here.maxX(), here.maxY(), here.maxZ()))) {
                if (built.test(at) && placed.get(at.getX(), at.getY(), at.getZ()) == null && !routes.contains(at.getX(), at.getY(), at.getZ())
                        && !world.air(at)) {
                    return "the cell it cleared at " + xyz(at) + " holds " + world.at(at).getRegistryName() + " now";
                }
            }
        }
        return null;
    }

    private static String xyz(BlockPos at) {
        return at.getX() + " " + at.getY() + " " + at.getZ();
    }
}
