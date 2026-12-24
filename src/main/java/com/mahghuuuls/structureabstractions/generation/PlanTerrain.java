package com.mahghuuuls.structureabstractions.generation;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

import javax.annotation.Nullable;

import com.mahghuuuls.structureabstractions.geometry.Box;
import com.mahghuuuls.structureabstractions.ledger.LoadedChunks;

import net.minecraft.block.material.Material;
import net.minecraft.block.state.IBlockState;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.World;
import net.minecraft.world.biome.Biome;
import net.minecraft.world.chunk.Chunk;
import net.minecraftforge.common.BiomeDictionary;

/**
 * {@link Terrain} for deciding a candidate whose spaces reach beyond the populating population
 * area. A loaded chunk is read as it is, through the chunk itself, so its queued unload is never
 * cancelled. A chunk that is not generated yet is read from the terrain preview. A chunk that
 * exists in the save but is not loaded has unknown age: it is not new terrain and its blocks are
 * never read. No chunk is loaded or generated. Ground reads of a chunk that is neither loaded nor
 * previewed are a programming error: the planner calls {@link #source} for every chunk first.
 */
final class PlanTerrain implements Terrain {

    /** A loaded chunk as the checks read it. */
    interface Loaded {
        boolean isNew();

        /** True when the chunk's own population has run. */
        boolean populated();

        IBlockState state(int localX, int y, int localZ);

        /** The height map value of a column. */
        int height(int localX, int localZ);

        /** The highest y at which the chunk can hold a block. */
        int top();
    }

    /** What the planned checks need from a world; a test can stand in for it. */
    interface Chunks {
        @Nullable
        Loaded loaded(int chunkX, int chunkZ);

        /** True when the chunk exists in the save. */
        boolean saved(int chunkX, int chunkZ);

        /** The preview of a chunk that is not generated. */
        TerrainPreview.Result preview(int chunkX, int chunkZ);

        /** The outline of a chunk that is not generated. */
        TerrainPreview.Result outline(int chunkX, int chunkZ);

        ResourceLocation biome(int x, int z);

        Set<String> biomeTypes(int x, int z);
    }

    /** What a chunk is to the planned checks. */
    enum Age {
        /** Loaded and generated while the library was active. */
        NEW,
        /** Not generated yet: it will be generated with the library. */
        NOT_GENERATED,
        /** Loaded but generated before the library was active, or in the save but not loaded. */
        OLD
    }

    private final Terrain base;
    private final Chunks chunks;
    private final Map<Long, Loaded> loaded = new HashMap<>();
    private final Map<Long, ChunkSummary> previews = new HashMap<>();
    private final Map<Long, ChunkOutline> outlines = new HashMap<>();
    /** The chunk read last, as {@link #seek} found it: a check reads a column block by block. */
    private int seekX;
    private int seekZ;
    private boolean sought;
    @Nullable
    private Loaded soughtLoaded;
    @Nullable
    private ChunkSummary soughtPreview;

    /**
     * @param base the world's identity, height and vanilla structures; its block and chunk reads
     *             are not used
     */
    PlanTerrain(Terrain base, Chunks chunks) {
        this.base = base;
        this.chunks = chunks;
    }

    static PlanTerrain of(World world, NewTerrainTracker tracker, VanillaStructureIndex vanilla, TerrainPreview preview) {
        return new PlanTerrain(new WorldTerrain(world, tracker, vanilla, preview), worldChunks(world, tracker, preview));
    }

    /** The age of a chunk, read without loading it. */
    Age age(int chunkX, int chunkZ) {
        Loaded l = loadedChunk(chunkX, chunkZ);
        if (l != null) {
            return l.isNew() ? Age.NEW : Age.OLD;
        }
        return chunks.saved(chunkX, chunkZ) ? Age.OLD : Age.NOT_GENERATED;
    }

    /** True when the chunk is loaded and its own population has run. */
    boolean populated(int chunkX, int chunkZ) {
        Loaded l = loadedChunk(chunkX, chunkZ);
        return l != null && l.populated();
    }

    /**
     * Makes the chunk's blocks readable: a loaded chunk as it is, any other chunk from the
     * preview. Returns null when it is readable, or the rejection reason name when it is not:
     * "old terrain" for a chunk that exists but is not loaded, "terrain" for a failed preview.
     */
    @Nullable
    @Override
    public String readable(int chunkX, int chunkZ) {
        sought = false;
        long key = ChunkPos.asLong(chunkX, chunkZ);
        if (loadedChunk(chunkX, chunkZ) != null || previews.containsKey(key)) {
            return null;
        }
        TerrainPreview.Result r = chunks.preview(chunkX, chunkZ);
        if (r.summary == null) {
            return r.kind.reason;
        }
        previews.put(key, r.summary);
        return null;
    }

    @Nullable
    @Override
    public String surfaceReadable(int chunkX, int chunkZ) {
        long key = ChunkPos.asLong(chunkX, chunkZ);
        if (loadedChunk(chunkX, chunkZ) != null || outlines.containsKey(key)) {
            return null;
        }
        TerrainPreview.Result r = chunks.outline(chunkX, chunkZ);
        if (r.outline == null) {
            return r.kind.reason;
        }
        outlines.put(key, r.outline);
        return null;
    }

    @Override
    public int highestSurface(int x, int z) {
        Loaded l = loadedChunk(x >> 4, z >> 4);
        if (l != null) {
            return ChunkOutline.highest(y -> BlockKinds.of(l.state(x & 15, y, z & 15)), l.top());
        }
        return outline(x, z).highest(x & 15, z & 15);
    }

    /** The outline of a column whose chunk is not loaded. */
    private ChunkOutline outline(int x, int z) {
        ChunkOutline outline = outlines.get(ChunkPos.asLong(x >> 4, z >> 4));
        if (outline == null) {
            throw new IllegalStateException("the surface of chunk " + (x >> 4) + " " + (z >> 4) + " was not made readable before it was read");
        }
        return outline;
    }

    @Override
    public int seaSurface() {
        return base.seaSurface();
    }

    @Override
    public int waterDepth(int x, int z) {
        Loaded l = loadedChunk(x >> 4, z >> 4);
        if (l == null) {
            return outline(x, z).waterDepth(x & 15, z & 15);
        }
        int surface = seaSurface();
        return GroundRule.waterDepth(y -> BlockKinds.of(l.state(x & 15, y, z & 15)), BlockKinds.waterOrIce(l.state(x & 15, surface, z & 15)), surface,
                highestSurface(x, z));
    }

    @Override
    public int waterDepthInFull(int x, int z) {
        return seek(x, z) != null ? waterDepth(x, z) : preview(x, z).waterDepth(x & 15, z & 15);
    }

    @Nullable
    private Loaded loadedChunk(int chunkX, int chunkZ) {
        long key = ChunkPos.asLong(chunkX, chunkZ);
        Loaded l = loaded.get(key);
        if (l == null) {
            l = chunks.loaded(chunkX, chunkZ);
            if (l != null) {
                loaded.put(key, l);
            }
        }
        return l;
    }

    /** The loaded chunk of a column, or null when its preview answers: {@link #soughtPreview} then is that preview, or null for a chunk never made readable. */
    @Nullable
    private Loaded seek(int x, int z) {
        int chunkX = x >> 4;
        int chunkZ = z >> 4;
        if (!sought || seekX != chunkX || seekZ != chunkZ) {
            soughtLoaded = loadedChunk(chunkX, chunkZ);
            soughtPreview = soughtLoaded == null ? previews.get(ChunkPos.asLong(chunkX, chunkZ)) : null;
            seekX = chunkX;
            seekZ = chunkZ;
            sought = true;
        }
        return soughtLoaded;
    }

    private ChunkSummary.Kind kind(int x, int y, int z) {
        Loaded l = seek(x, z);
        if (l != null) {
            return y < 0 || y >= ChunkSummary.HEIGHT ? ChunkSummary.Kind.OPEN : BlockKinds.of(l.state(x & 15, y, z & 15));
        }
        return preview(x, z).kind(x & 15, y, z & 15);
    }

    /** The preview of a column that {@link #seek} found not loaded. */
    private ChunkSummary preview(int x, int z) {
        ChunkSummary s = soughtPreview;
        if (s == null) {
            throw new IllegalStateException("chunk " + (x >> 4) + " " + (z >> 4) + " was not made readable before it was read");
        }
        return s;
    }

    @Override
    public int groundHeight(int x, int z, boolean allowWater) {
        Loaded l = seek(x, z);
        if (l != null) {
            return GroundRule.groundHeight(y -> BlockKinds.of(l.state(x & 15, y, z & 15)), l.height(x & 15, z & 15), allowWater);
        }
        return preview(x, z).groundHeight(x & 15, z & 15, allowWater);
    }

    @Nullable
    @Override
    public IBlockState block(int x, int y, int z) {
        Loaded l = seek(x, z);
        return l == null || y < 0 || y >= ChunkSummary.HEIGHT ? null : l.state(x & 15, y, z & 15);
    }

    /** A preview has no fossils: scratch chunks are never decorated. */
    @Override
    public ChunkSummary.Kind undergroundKind(int x, int y, int z) {
        Loaded l = seek(x, z);
        if (l != null) {
            return y < 0 || y >= ChunkSummary.HEIGHT ? ChunkSummary.Kind.OPEN : BlockKinds.underground(l.state(x & 15, y, z & 15));
        }
        return preview(x, z).kind(x & 15, y, z & 15);
    }

    @Override
    public OpenSpace.Cell cell(int x, int y, int z) {
        Loaded l = seek(x, z);
        if (l != null) {
            return y < 0 || y >= ChunkSummary.HEIGHT ? OpenSpace.Cell.OPEN : BlockKinds.cell(l.state(x & 15, y, z & 15));
        }
        return preview(x, z).cell(x & 15, y, z & 15);
    }

    @Override
    public int groundBelow(int x, int y, int z, int limit) {
        return GroundRule.groundBelow(at -> GroundRule.searchKind(kind(x, at, z)), y, limit);
    }

    /** In a preview, open space is air: a scratch chunk has no plants, snow or trees yet. */
    @Override
    public boolean isAir(int x, int y, int z) {
        Loaded l = seek(x, z);
        if (l != null) {
            return y < 0 || y >= ChunkSummary.HEIGHT || l.state(x & 15, y, z & 15).getMaterial() == Material.AIR;
        }
        return kind(x, y, z) == ChunkSummary.Kind.OPEN;
    }

    @Override
    public boolean isNewTerrain(int chunkX, int chunkZ) {
        return age(chunkX, chunkZ) != Age.OLD;
    }

    @Override
    public boolean isLoadedAndDecorated(int chunkX, int chunkZ) {
        return populated(chunkX, chunkZ);
    }

    /** Planning is part of world generation. */
    @Override
    public boolean decorationRunning() {
        return true;
    }

    @Override
    public List<ChunkPos> populating() {
        return base.populating();
    }

    @Override
    public ResourceLocation biome(int x, int z) {
        return chunks.biome(x, z);
    }

    @Override
    public Set<String> biomeTypes(int x, int z) {
        return chunks.biomeTypes(x, z);
    }

    @Override
    public int dimension() {
        return base.dimension();
    }

    @Override
    public String dimensionType() {
        return base.dimensionType();
    }

    @Override
    public boolean roofed() {
        return base.roofed();
    }

    @Override
    public boolean hasSkyLight() {
        return base.hasSkyLight();
    }

    @Override
    public long seed() {
        return base.seed();
    }

    @Override
    public int buildHeight() {
        return base.buildHeight();
    }

    @Override
    public int usableHeight() {
        return base.usableHeight();
    }

    @Override
    public List<VanillaStructureIndex.Piece> vanillaPieces(Box area, Function<VanillaStructureIndex.Piece, Box> form) {
        return base.vanillaPieces(area, form);
    }

    @Nullable
    @Override
    public String knowStarts(Box columns) {
        return base.knowStarts(columns);
    }

    @Nullable
    @Override
    public int[] spawn() {
        return base.spawn();
    }

    /** The world-backed chunks; null-safe for a world that is not a server world (nothing is loaded or previewed then). */
    private static Chunks worldChunks(World world, NewTerrainTracker tracker, TerrainPreview preview) {
        return new Chunks() {
            @Nullable
            @Override
            public Loaded loaded(int chunkX, int chunkZ) {
                Chunk chunk = LoadedChunks.get(world, chunkX, chunkZ);
                if (chunk == null) {
                    return null;
                }
                return new Loaded() {
                    @Override
                    public boolean isNew() {
                        return tracker.isNew(chunk);
                    }

                    @Override
                    public boolean populated() {
                        return chunk.isTerrainPopulated();
                    }

                    @Override
                    public IBlockState state(int localX, int y, int localZ) {
                        return chunk.getBlockState(localX, y, localZ);
                    }

                    @Override
                    public int height(int localX, int localZ) {
                        return chunk.getHeightValue(localX, localZ);
                    }

                    @Override
                    public int top() {
                        return BlockKinds.top(chunk);
                    }
                };
            }

            @Override
            public boolean saved(int chunkX, int chunkZ) {
                return LoadedChunks.saved(world, chunkX, chunkZ);
            }

            @Override
            public TerrainPreview.Result preview(int chunkX, int chunkZ) {
                return preview.summary(world, chunkX, chunkZ);
            }

            @Override
            public TerrainPreview.Result outline(int chunkX, int chunkZ) {
                return preview.outline(world, chunkX, chunkZ);
            }

            @Override
            public ResourceLocation biome(int x, int z) {
                return biomeAt(x, z).getRegistryName();
            }

            @Override
            public Set<String> biomeTypes(int x, int z) {
                Set<String> types = new HashSet<>();
                for (BiomeDictionary.Type t : BiomeDictionary.getTypes(biomeAt(x, z))) {
                    types.add(t.getName().toUpperCase(Locale.ROOT));
                }
                return types;
            }

            /** From the loaded chunk, or from the biome provider without loading a chunk. */
            private Biome biomeAt(int x, int z) {
                BlockPos pos = new BlockPos(x, 64, z);
                Chunk chunk = LoadedChunks.get(world, x >> 4, z >> 4);
                if (chunk != null) {
                    return chunk.getBiome(pos, world.getBiomeProvider());
                }
                return world.getBiomeProvider().getBiome(pos, net.minecraft.init.Biomes.PLAINS);
            }
        };
    }
}
