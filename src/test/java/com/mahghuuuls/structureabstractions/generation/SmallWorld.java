package com.mahghuuuls.structureabstractions.generation;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import javax.annotation.Nullable;

import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.Entity;
import net.minecraft.entity.item.EntityItem;
import net.minecraft.item.ItemStack;
import net.minecraft.profiler.Profiler;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.EnumSkyBlock;
import net.minecraft.world.GameType;
import net.minecraft.world.World;
import net.minecraft.world.WorldProviderSurface;
import net.minecraft.world.WorldSettings;
import net.minecraft.world.WorldType;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.IChunkProvider;
import net.minecraft.world.storage.WorldInfo;

/** Empty chunks and the game's own block code; the game's light after each block is left out. */
final class SmallWorld extends World {
    final Map<Long, Chunk> chunks = new HashMap<>();
    final List<ItemStack> items = new ArrayList<>();
    /** Setting a block here fails, as a block of a broken mod could. */
    @Nullable
    BlockPos failing;
    /** Chunks that are not loaded, by their x and z. */
    final java.util.Set<String> missing = new java.util.HashSet<>();
    /** The folder that the world is saved in; null when it has none. */
    @Nullable
    java.io.File folder;
    private boolean reading;

    SmallWorld() {
        super(null, new WorldInfo(new WorldSettings(0, GameType.SURVIVAL, false, false, WorldType.FLAT), "test"), new WorldProviderSurface(),
                new Profiler(), false);
        provider.setWorld(this);
        chunkProvider = createChunkProvider();
    }

    /** A world with this manager of loot tables. */
    SmallWorld(net.minecraft.world.storage.loot.LootTableManager manager) {
        this();
        lootTable = manager;
    }

    @Override
    public net.minecraft.world.storage.ISaveHandler getSaveHandler() {
        return new net.minecraft.world.storage.SaveHandlerMP() {
            @Override
            public java.io.File getWorldDirectory() {
                return java.util.Objects.requireNonNull(folder);
            }
        };
    }

    @Override
    protected IChunkProvider createChunkProvider() {
        return new IChunkProvider() {
            @Override
            public Chunk getLoadedChunk(int x, int z) {
                return missing.contains(x + " " + z) ? null : provideChunk(x, z);
            }

            @Override
            public Chunk provideChunk(int x, int z) {
                return chunks.computeIfAbsent((long) x << 32 | z & 0xFFFFFFFFL, k -> {
                    Chunk chunk = new Chunk(SmallWorld.this, x, z);
                    // Else a block that goes leaves its saved data behind.
                    chunk.markLoaded(true);
                    return chunk;
                });
            }

            @Override
            public boolean tick() {
                return false;
            }

            @Override
            public String makeString() {
                return "";
            }

            @Override
            public boolean isChunkGeneratedAt(int x, int z) {
                return true;
            }
        };
    }

    @Override
    protected boolean isChunkLoaded(int x, int z, boolean allowEmpty) {
        return true;
    }

    @Override
    public boolean checkLightFor(EnumSkyBlock type, BlockPos pos) {
        return false;
    }

    @Override
    public IBlockState getBlockState(BlockPos pos) {
        boolean before = reading;
        reading = true;
        try {
            return super.getBlockState(pos);
        } finally {
            reading = before;
        }
    }

    /** Asked before every block that is set, in the game's way and in the library's. */
    @Override
    public boolean isOutsideBuildHeight(BlockPos pos) {
        if (!reading && pos.equals(failing)) {
            throw new IllegalStateException("fails on purpose");
        }
        return super.isOutsideBuildHeight(pos);
    }

    /** Takes and refuses what the game's own method does. */
    @Override
    public boolean spawnEntity(Entity entity) {
        if (entity instanceof EntityItem && !restoringBlockSnapshots) {
            items.add(((EntityItem) entity).getItem());
            return true;
        }
        return false;
    }
}
