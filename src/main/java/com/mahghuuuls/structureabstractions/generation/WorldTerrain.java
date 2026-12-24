package com.mahghuuuls.structureabstractions.generation;

import java.lang.reflect.Field;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Function;

import javax.annotation.Nullable;

import com.mahghuuuls.structureabstractions.api.RejectionReason;
import com.mahghuuuls.structureabstractions.geometry.Box;

import net.minecraft.block.state.IBlockState;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.World;
import net.minecraft.world.biome.Biome;
import net.minecraft.world.chunk.Chunk;
import net.minecraftforge.common.BiomeDictionary;
import net.minecraftforge.fml.common.ObfuscationReflectionHelper;

/**
 * {@link Terrain} read from a server world. During population the planner asks only for columns
 * inside the populating chunk's population area, which the game keeps loaded; the anchor column
 * of an anchor-scope biome check can lie just outside it, and the game then answers from the
 * biome provider without loading a chunk. For a test placement the planner first makes sure the
 * chunks under and around the structure are loaded and decorated.
 */
final class WorldTerrain implements Terrain {

    private final World world;
    private final NewTerrainTracker tracker;
    private final VanillaStructureIndex vanilla;
    @Nullable
    private final TerrainPreview preview;

    /** For a placement that exists already, which asks for no new structure starts. */
    WorldTerrain(World world, NewTerrainTracker tracker, VanillaStructureIndex vanilla) {
        this(world, tracker, vanilla, null);
    }

    WorldTerrain(World world, NewTerrainTracker tracker, VanillaStructureIndex vanilla, @Nullable TerrainPreview preview) {
        this.world = world;
        this.tracker = tracker;
        this.vanilla = vanilla;
        this.preview = preview;
    }

    @Override
    public List<VanillaStructureIndex.Piece> vanillaPieces(Box area, Function<VanillaStructureIndex.Piece, Box> form) {
        return vanilla.near(world, area, form);
    }

    @Override
    public String knowStarts(Box columns) {
        if (preview == null) {
            throw new IllegalStateException("only a new spot asks for the structures around it");
        }
        return preview.knowStarts(world, columns);
    }

    @Override
    public int[] spawn() {
        // Until its first start is done the world has no spawn point of its own yet; the game makes land while it looks for one.
        if (!world.getWorldInfo().isInitialized()) {
            return null;
        }
        BlockPos at = world.getSpawnPoint();
        return new int[] {at.getX(), at.getZ()};
    }

    @Override
    public boolean isNewTerrain(int chunkX, int chunkZ) {
        Chunk chunk = world.getChunkProvider().getLoadedChunk(chunkX, chunkZ);
        return chunk != null && tracker.isNew(chunk);
    }

    @Override
    public boolean isLoadedAndDecorated(int chunkX, int chunkZ) {
        Chunk chunk = world.getChunkProvider().getLoadedChunk(chunkX, chunkZ);
        return chunk != null && chunk.isTerrainPopulated();
    }

    @Override
    public List<ChunkPos> populating() {
        return tracker.populating(dimension());
    }

    @Override
    public boolean decorationRunning() {
        try {
            return Decoration.CHUNK.get(null) != null;
        } catch (IllegalAccessException e) {
            throw new IllegalStateException(e);
        }
    }

    /**
     * The chunk whose decoration runs now, as Forge keeps it for its warning about cascading
     * generation. Forge's events do not tell it: they end before the generators of mods run. Looked
     * up when first asked for, so a game without this field fails requests and not world generation.
     * When decoration fails with an error the game keeps the chunk here; should the server run on
     * after that, no test or requested placement is made until the game is started again.
     */
    private static final class Decoration {
        static final Field CHUNK = ObfuscationReflectionHelper.findField(Chunk.class, "populating");
    }

    @Override
    public int dimension() {
        return world.provider.getDimension();
    }

    @Override
    public String dimensionType() {
        return world.provider.getDimensionType().getName();
    }

    @Override
    public boolean hasSkyLight() {
        return world.provider.hasSkyLight();
    }

    @Override
    public long seed() {
        return world.getSeed();
    }

    @Override
    public int buildHeight() {
        return world.getHeight();
    }

    @Override
    public boolean roofed() {
        return roofed(world);
    }

    /** A dimension with sky light is open, whatever its provider says of itself. */
    static boolean roofed(World world) {
        return world.provider.isNether() && !world.provider.hasSkyLight();
    }

    /** The bedrock of the roof lies in the highest {@value #ROOF} layers of the land. */
    private static final int ROOF = 5;

    @Override
    public int usableHeight() {
        return world.getActualHeight() - (roofed() ? ROOF : 0);
    }

    @Override
    public boolean isAir(int x, int y, int z) {
        return world.isAirBlock(new BlockPos(x, y, z));
    }

    @Override
    public IBlockState block(int x, int y, int z) {
        return world.getBlockState(new BlockPos(x, y, z));
    }

    @Override
    public ChunkSummary.Kind undergroundKind(int x, int y, int z) {
        return y < 0 || y >= world.getHeight() ? ChunkSummary.Kind.OPEN : BlockKinds.underground(world.getBlockState(new BlockPos(x, y, z)));
    }

    @Override
    public OpenSpace.Cell cell(int x, int y, int z) {
        return y < 0 || y >= world.getHeight() ? OpenSpace.Cell.OPEN : BlockKinds.cell(world.getBlockState(new BlockPos(x, y, z)));
    }

    /** A loaded chunk is readable; any other is not, since reading it would load it. */
    @Override
    public String readable(int chunkX, int chunkZ) {
        return world.getChunkProvider().getLoadedChunk(chunkX, chunkZ) != null ? null
                : RejectionReason.TERRAIN.displayName();
    }

    @Override
    public int groundBelow(int x, int y, int z, int limit) {
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        return GroundRule.groundBelow(at -> GroundRule.searchKind(BlockKinds.of(world.getBlockState(pos.setPos(x, at, z)))), y, limit);
    }

    @Override
    public int groundHeight(int x, int z, boolean allowWater) {
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        return GroundRule.groundHeight(at -> BlockKinds.of(world.getBlockState(pos.setPos(x, at, z))), world.getHeight(x, z), allowWater);
    }

    @Override
    public int highestSurface(int x, int z) {
        Chunk chunk = world.getChunk(x >> 4, z >> 4);
        return ChunkOutline.highest(y -> BlockKinds.of(chunk.getBlockState(x & 15, y, z & 15)), BlockKinds.top(chunk));
    }

    @Override
    public int seaSurface() {
        return world.getSeaLevel() - 1;
    }

    @Override
    public int waterDepth(int x, int z) {
        Chunk chunk = world.getChunk(x >> 4, z >> 4);
        int surface = seaSurface();
        return GroundRule.waterDepth(y -> BlockKinds.of(chunk.getBlockState(x & 15, y, z & 15)),
                BlockKinds.waterOrIce(chunk.getBlockState(x & 15, surface, z & 15)), surface, highestSurface(x, z));
    }

    @Override
    public String surfaceReadable(int chunkX, int chunkZ) {
        return readable(chunkX, chunkZ);
    }

    @Override
    public ResourceLocation biome(int x, int z) {
        return world.getBiome(new BlockPos(x, 64, z)).getRegistryName();
    }

    @Override
    public Set<String> biomeTypes(int x, int z) {
        Biome biome = world.getBiome(new BlockPos(x, 64, z));
        Set<String> types = new HashSet<>();
        for (BiomeDictionary.Type t : BiomeDictionary.getTypes(biome)) {
            types.add(t.getName().toUpperCase(Locale.ROOT));
        }
        return types;
    }
}
