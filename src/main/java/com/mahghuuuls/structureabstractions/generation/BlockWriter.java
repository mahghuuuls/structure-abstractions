package com.mahghuuuls.structureabstractions.generation;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.mahghuuuls.structureabstractions.definition.Rotations;
import com.mahghuuuls.structureabstractions.definition.TemplateBlock;
import com.mahghuuuls.structureabstractions.geometry.TemplateTransform;

import net.minecraft.block.Block;
import net.minecraft.block.state.IBlockState;
import net.minecraft.init.Blocks;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.Rotation;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.World;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.storage.ExtendedBlockStorage;
import net.minecraftforge.common.IPlantable;

/**
 * The one place that puts the blocks of a build into the world. Each block is set as the game sets
 * it: the block before it is removed by its own code, the new one is told that it was placed, and
 * its tile entity is made. Neighbours are never told. Everything is written once {@link #finish}
 * has run, also after a failure: until then heights, light and plants can be missing.
 */
abstract class BlockWriter {

    /** Clients are told of the block; neighbours and observers are not. */
    static final int FLAGS = 2 | 16;

    final World world;

    private BlockWriter(World world) {
        this.world = world;
    }

    /** The game's own way: heights, light and clients after every single block. Slow for a big build, and right at every moment. */
    static BlockWriter blockByBlock(World world) {
        return new BlockByBlock(world);
    }

    /** Works out heights and light once, in {@link #finish}, and sends the changed chunks to the players who see them then. */
    static BlockWriter lightAtTheEnd(World world) {
        // While someone captures the changes of the world, to take them back perhaps, only the game's own way records them.
        return world.captureBlockSnapshots ? new BlockByBlock(world) : new LightAtTheEnd(world);
    }

    abstract void set(BlockPos pos, IBlockState state, boolean tell);

    /** Heights, light and clients, as far as they are still open. Nothing is open after it, and it can run again. */
    abstract void finish();

    /** Sets a block that belongs to no template: cleared air, a foundation, what is left of a cut tree. */
    final void set(BlockPos pos, IBlockState state) {
        set(pos, state, true);
    }

    /**
     * Writes one non-air template block, turned, at its world position, with its saved data. When it takes
     * itself away at once, its item does not stay on the ground.
     *
     * @param tell whether the block is told that it was placed. A block whose support is still missing, as
     *             a torch without its wall, takes itself away when it is told.
     */
    void write(BlockPos.MutableBlockPos pos, TemplateBlock block, TemplateTransform transform, boolean tell) {
        Rotation rotation = Rotations.toMinecraft(transform.rotation());
        pos.setPos(transform.worldX(block.x(), block.z()), transform.worldY(block.y()), transform.worldZ(block.x(), block.z()));
        IBlockState old = world.getBlockState(pos);
        // A container that is replaced still drops what it holds.
        withoutItems(world, !old.getBlock().hasTileEntity(old), () -> set(pos, block.state().withRotation(rotation), tell));
        NBTTagCompound data = block.tileData();
        TileEntity tile = data == null ? null : world.getTileEntity(pos);
        if (tile != null) {
            data.setInteger("x", pos.getX());
            data.setInteger("y", pos.getY());
            data.setInteger("z", pos.getZ());
            tile.readFromNBT(data);
            tile.rotate(Rotations.toMinecraft(block.dataTurn().then(transform.rotation())));
            tile.markDirty();
        }
    }

    /** Runs the action; while a world restores blocks, a block that goes leaves no item. */
    static void withoutItems(World world, boolean noItems, Runnable action) {
        boolean before = world.restoringBlockSnapshots;
        world.restoringBlockSnapshots = before || noItems;
        try {
            action.run();
        } finally {
            world.restoringBlockSnapshots = before;
        }
    }

    private static final class BlockByBlock extends BlockWriter {

        BlockByBlock(World world) {
            super(world);
        }

        @Override
        void set(BlockPos pos, IBlockState state, boolean tell) {
            if (tell) {
                world.setBlockState(pos, state, FLAGS);
                return;
            }
            // While a world captures its changes, a block without a tile entity is not told.
            IBlockState old = world.getBlockState(pos);
            boolean capturing = world.captureBlockSnapshots;
            int captured = world.capturedBlockSnapshots.size();
            world.captureBlockSnapshots = true;
            try {
                world.setBlockState(pos, state, FLAGS);
            } finally {
                world.captureBlockSnapshots = capturing;
                while (world.capturedBlockSnapshots.size() > captured) {
                    world.capturedBlockSnapshots.remove(world.capturedBlockSnapshots.size() - 1);
                }
            }
            // The client is told of the change here, since the capture left that out.
            world.markAndNotifyBlock(pos.toImmutable(), world.getChunk(pos), old, state, FLAGS);
        }

        @Override
        void finish() {
            // The game did everything with each block.
        }
    }

    /** What {@link Chunk#setBlockState} does, without the heights and the light. */
    private static final class LightAtTheEnd extends BlockWriter {

        /**
         * Template plants still to write, by their place. A crop or mushroom reads the light when a block near it changes and
         * takes itself away when that is wrong, so plants come when the light is right and nothing changes any more.
         */
        private final Map<BlockPos, Runnable> plants = new LinkedHashMap<>();
        /** Whether a plant among them gives light or takes some away. */
        private boolean plantsChangeLight;
        /** Whether a block was the first one of its section. The game gives an empty section full sky light and a new one none. */
        private boolean newSection;
        /** The chunks written into, by {@link ChunkPos#asLong}, each with a bit for every section written into. */
        private final Map<Long, Integer> sections = new HashMap<>();
        private Chunk last;

        LightAtTheEnd(World world) {
            super(world);
        }

        @Override
        void write(BlockPos.MutableBlockPos pos, TemplateBlock block, TemplateTransform transform, boolean tell) {
            if (!(block.state().getBlock() instanceof IPlantable)) {
                super.write(pos, block, transform, tell);
                return;
            }
            pos.setPos(transform.worldX(block.x(), block.z()), transform.worldY(block.y()), transform.worldZ(block.x(), block.z()));
            IBlockState old = world.getBlockState(pos);
            withoutItems(world, !old.getBlock().hasTileEntity(old), () -> set(pos, Blocks.AIR.getDefaultState()));
            plantsChangeLight |= block.state().getLightValue(world, pos) > 0 || block.state().getLightOpacity(world, pos) > 0;
            plants.put(pos.toImmutable(), () -> super.write(new BlockPos.MutableBlockPos(), block, transform, tell));
        }

        @Override
        void set(BlockPos at, IBlockState state, boolean tell) {
            if (world.isOutsideBuildHeight(at)) {
                return;
            }
            BlockPos pos = at.toImmutable();
            // The last block of a place counts.
            plants.remove(pos);
            Chunk chunk = chunk(pos);
            IBlockState old = chunk.getBlockState(pos);
            if (old == state) {
                return;
            }
            Block block = state.getBlock();
            int index = pos.getY() >> 4;
            ExtendedBlockStorage section = chunk.getBlockStorageArray()[index];
            if (section == Chunk.NULL_BLOCK_STORAGE) {
                if (block == Blocks.AIR) {
                    return;
                }
                section = new ExtendedBlockStorage(index << 4, world.provider.hasSkyLight());
                chunk.getBlockStorageArray()[index] = section;
                newSection = true;
            }
            section.set(pos.getX() & 15, pos.getY() & 15, pos.getZ() & 15, state);
            sections.merge(ChunkPos.asLong(chunk.x, chunk.z), 1 << index, (a, b) -> a | b);
            if (old.getBlock() != block) {
                old.getBlock().breakBlock(world, pos, old);
            }
            TileEntity before = chunk.getTileEntity(pos, Chunk.EnumCreateEntityType.CHECK);
            if (before != null && before.shouldRefresh(world, pos, old, state)) {
                world.removeTileEntity(pos);
            }
            if (chunk.getBlockState(pos).getBlock() != block) {
                return;
            }
            if (old.getBlock() != block && (tell || block.hasTileEntity(state))) {
                block.onBlockAdded(world, pos, state);
            }
            if (block.hasTileEntity(state)) {
                TileEntity tile = chunk.getTileEntity(pos, Chunk.EnumCreateEntityType.CHECK);
                if (tile == null) {
                    tile = block.createTileEntity(world, state);
                    world.setTileEntity(pos, tile);
                }
                if (tile != null) {
                    tile.updateContainingBlockInfo();
                }
            }
            chunk.markDirty();
        }

        private Chunk chunk(BlockPos pos) {
            if (last == null || last.x != pos.getX() >> 4 || last.z != pos.getZ() >> 4) {
                last = world.getChunk(pos);
            }
            return last;
        }

        @Override
        void finish() {
            Map<Long, Integer> changed = new HashMap<>();
            light(changed);
            try {
                writePlants();
            } finally {
                if (plantsChangeLight || newSection) {
                    plantsChangeLight = false;
                    light(changed);
                }
                sections.forEach((chunk, mask) -> changed.merge(chunk, mask, (a, b) -> a | b));
                sections.clear();
                if (!changed.isEmpty()) {
                    ChunkSender.send(world, changed);
                }
            }
        }

        /** Writes every waiting plant. When one fails, the others are still written, and the first failure is thrown then. */
        private void writePlants() {
            List<Runnable> now = new ArrayList<>(plants.values());
            plants.clear();
            Throwable failure = null;
            for (Runnable plant : now) {
                try {
                    plant.run();
                } catch (RuntimeException | LinkageError e) {
                    failure = failure == null ? e : failure;
                }
            }
            if (failure instanceof LinkageError) {
                throw (LinkageError) failure;
            }
            if (failure != null) {
                throw (RuntimeException) failure;
            }
        }

        /** Works out heights and light for what was written, and adds the sections that are another way now. */
        private void light(Map<Long, Integer> changed) {
            newSection = false;
            if (sections.isEmpty()) {
                return;
            }
            Map<Long, Integer> written = new HashMap<>(sections);
            sections.clear();
            LightRepair.of(world, written.keySet()).run().forEach((chunk, mask) -> changed.merge(chunk, mask, (a, b) -> a | b));
            written.forEach((chunk, mask) -> changed.merge(chunk, mask, (a, b) -> a | b));
        }
    }
}
