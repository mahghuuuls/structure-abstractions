package com.mahghuuuls.structureabstractions.pilot;

import com.mahghuuuls.structureabstractions.api.MarkerContext;
import com.mahghuuuls.structureabstractions.api.MarkerPosition;
import com.mahghuuuls.structureabstractions.api.PlacementAnswer;
import com.mahghuuuls.structureabstractions.api.PlacementView;
import com.mahghuuuls.structureabstractions.api.RequiredChunks;
import com.mahghuuuls.structureabstractions.api.StructureAbstractionsApi;
import com.mahghuuuls.structureabstractions.api.StructureRegistrationEvent;
import com.mahghuuuls.structureabstractions.api.StructureTypeSpec;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;

import net.minecraft.block.Block;
import net.minecraft.block.material.Material;
import net.minecraft.block.state.IBlockState;
import net.minecraft.command.CommandBase;
import net.minecraft.command.CommandException;
import net.minecraft.command.ICommandSender;
import net.minecraft.command.WrongUsageException;
import net.minecraft.init.Blocks;
import net.minecraft.nbt.CompressedStreamTools;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.nbt.NBTUtil;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.Rotation;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.text.TextComponentString;
import net.minecraft.world.DimensionType;
import net.minecraft.world.World;
import net.minecraft.world.WorldProviderSurface;
import net.minecraft.world.WorldServer;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.IChunkProvider;
import net.minecraft.world.chunk.storage.ExtendedBlockStorage;
import net.minecraft.world.gen.IChunkGenerator;
import net.minecraft.world.gen.structure.template.PlacementSettings;
import net.minecraft.world.gen.structure.template.Template;
import net.minecraftforge.common.DimensionManager;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.common.util.Constants;
import net.minecraftforge.event.RegistryEvent;
import net.minecraftforge.event.world.ChunkEvent;
import net.minecraftforge.fml.common.IWorldGenerator;
import net.minecraftforge.fml.common.Loader;
import net.minecraftforge.fml.common.event.FMLServerStartingEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.registry.GameRegistry;

/**
 * The part of the pilot that places structures on request, as another mod would, switched on by
 * the JVM property {@code structureabstractions.pilot.requests=true}. It registers types placed
 * only on request, a second dimension with the overworld's land (42), and these commands, for the console too:
 * <ul>
 * <li>{@code /pilotrequest <dimension> <type> <x> <z> <0|90|180|270> <key>} asks for a structure
 * and prints the answer with what the pilot saw by itself: the chunks loaded during the call, the
 * chunks whose blocks changed, its time, and for a placement how many blocks of the template are in
 * the world, read from the template file and turned with the game's own code;</li>
 * <li>{@code /pilotrequestrepaired} with the same arguments also puts the storage blocks of the
 * new placement right before it returns, see {@link StorageRepair}, and {@code /pilotstorage
 * <dimension> <key>} prints what they say and find, as {@code /pilotstorage <dimension> <x1> <y1>
 * <z1> <x2> <y2> <z2>} does for a place that no mod asked for;</li>
 * <li>{@code /pilotlookup <dimension> <key>} prints the answer of a lookup in the same form;</li>
 * <li>{@code /pilotneeds <type> <x> <z> <0|90|180|270> [generate <dimension>]} prints the needed
 * chunks and, with {@code generate}, loads exactly those in that dimension;</li>
 * <li>{@code /pilotvanilla <dimension> <template> <x> <z>} places a template with the game's own
 * code, only to compare the time.</li>
 * <li>{@code /pilottype <type>} prints whether a type is enabled, why not, and the markers of its
 * templates;</li>
 * <li>{@code /pilotinside <n>} makes the next n chunks the game decorates ask for a small ruin
 * while they are decorated, as a mod's world generator could, and prints the answers to the chunks
 * before; every one must be "not ready".</li>
 * <li>{@code /pilotstop ...} prepares a stop of the server at a chosen moment; see {@link StopPilot}.</li>
 * </ul>
 * The JVM property {@code structureabstractions.pilot.atstart=true} makes it also ask for a house
 * when the server has started and no player is there yet, see {@link #serverStarted}.
 * The key {@code (empty)} stands for an empty key and {@code (long)} for one of 201 characters.
 */
final class RequestPilot implements IWorldGenerator {

    private static final boolean ON = "true".equals(System.getProperty("structureabstractions.pilot.requests"));
    /** A copy of the overworld: the game's other dimensions have no sky light, and the library places nothing there. */
    private static final int SECOND_DIMENSION = 42;
    private static final boolean AT_START = ON && "true".equals(System.getProperty("structureabstractions.pilot.atstart"));
    private static final String START_KEY = "structureabstractionspilot:start_house";
    private static final RequestPilot INSTANCE = new RequestPilot();

    private static int chunksLoaded;
    private int insideLeft;
    private int insideAllMarked;
    private final Map<String, Integer> insideAnswers = new TreeMap<>();

    private RequestPilot() {
    }

    static void start() {
        if (ON) {
            MinecraftForge.EVENT_BUS.register(INSTANCE);
            MinecraftForge.EVENT_BUS.register(StopPilot.class);
            // After the library's own builder, which has a low weight.
            GameRegistry.registerWorldGenerator(INSTANCE, 2000);
            DimensionManager.registerDimension(SECOND_DIMENSION, DimensionType.register("pilot_second", "_pilot", SECOND_DIMENSION, WorldProviderSurface.class, false));
        }
    }

    /** A block that fails when it is placed, as a block of a broken mod could. */
    private static final class ThrowingBlock extends Block {
        ThrowingBlock() {
            super(Material.ROCK);
            setRegistryName(StructureAbstractionsPilotMod.id("throwing"));
        }

        @Override
        public void onBlockAdded(World world, BlockPos pos, IBlockState state) {
            if (!StopPilot.waitInsideBuild(world)) {
                throw new IllegalStateException("the pilot's throwing block fails on purpose");
            }
        }
    }

    @SubscribeEvent
    public void registerBlocks(RegistryEvent.Register<Block> event) {
        event.getRegistry().register(new ThrowingBlock());
    }

    @SubscribeEvent
    public void registerStructures(StructureRegistrationEvent event) {
        // Chance 1, so "no candidate of it" can only hold because the type is placed only on request.
        event.register(StructureAbstractionsPilotMod.id("house"), StructureTypeSpec.builder().template(StructureAbstractionsPilotMod.id("house"))
                .allowDimensions(0).chance(1).onlyOnRequest().maxGroundVariation(6).foundationDepth(8).onMarker("spawn", RequestPilot::noteMarker)
                .onMarker("loot", RequestPilot::noteAndFill).build());
        event.register(StructureAbstractionsPilotMod.id("request_ruin"), StructureTypeSpec.builder().template(StructureAbstractionsPilotMod.id("ruin"))
                .allowDimensions(0, SECOND_DIMENSION).onlyOnRequest().rotations(Rotation.NONE, Rotation.CLOCKWISE_90).onMarker("loot", RequestPilot::noteMarker).build());
        event.register(StructureAbstractionsPilotMod.id("request_unique"), StructureTypeSpec.builder().template(StructureAbstractionsPilotMod.id("fixture_slab"))
                .allowDimensions(0, SECOND_DIMENSION).onlyOnRequest().occurrenceLimit(1, StructureTypeSpec.LimitScope.SAVE).maxGroundVariation(4).build());
        event.register(StructureAbstractionsPilotMod.id("request_crypt"), StructureTypeSpec.builder().template(StructureAbstractionsPilotMod.id("crypt"))
                .allowDimensions(0).onlyOnRequest().underground(10, 60).onMarker("loot", RequestPilot::noteAndFill).build());
        event.register(StructureAbstractionsPilotMod.id("request_throwing"), StructureTypeSpec.builder()
                .template(StructureAbstractionsPilotMod.id("fixture_throwing")).allowDimensions(0).onlyOnRequest().build());
        event.register(StructureAbstractionsPilotMod.id("request_disabled"), StructureTypeSpec.builder()
                .template(StructureAbstractionsPilotMod.id("fixture_missing_block")).allowDimensions(0).onlyOnRequest().build());
        event.register(StructureAbstractionsPilotMod.id("pack_house"), StructureTypeSpec.builder()
                .packTemplate(StructureAbstractionsPilotMod.id("houses/pack_house")).allowDimensions(0).onlyOnRequest().maxGroundVariation(6)
                .foundationDepth(8).onMarker("spawn", RequestPilot::noteMarker).build());
        event.register(StructureAbstractionsPilotMod.id("pack_furnished"), StructureTypeSpec.builder()
                .packTemplate(StructureAbstractionsPilotMod.id("houses/furnished")).allowDimensions(0).onlyOnRequest().maxGroundVariation(6)
                .foundationDepth(8).build());
        event.register(StructureAbstractionsPilotMod.id("pack_storage"), StructureTypeSpec.builder()
                .packTemplate(StructureAbstractionsPilotMod.id("houses/storage")).allowDimensions(0).onlyOnRequest().maxGroundVariation(6)
                .foundationDepth(8).build());
        event.register(StructureAbstractionsPilotMod.id("pack_missing"), StructureTypeSpec.builder()
                .packTemplate(StructureAbstractionsPilotMod.id("houses/not_there")).allowDimensions(0).onlyOnRequest().build());
        event.register(StructureAbstractionsPilotMod.id("pack_outside"), StructureTypeSpec.builder()
                .packTemplate(StructureAbstractionsPilotMod.id("../../../outside")).allowDimensions(0).onlyOnRequest().build());
        event.register(StructureAbstractionsPilotMod.id("pack_twice"), StructureTypeSpec.builder()
                .template(StructureAbstractionsPilotMod.id("house")).packTemplate(StructureAbstractionsPilotMod.id("house")).allowDimensions(0)
                .onlyOnRequest().onMarker("spawn", RequestPilot::noteMarker).onMarker("loot", RequestPilot::noteMarker).build());
    }

    private static void noteAndFill(MarkerContext marker) {
        noteMarker(marker);
        StructureAbstractionsPilotMod.fillLootChest(marker);
    }

    private static void noteMarker(MarkerContext marker) {
        StructureAbstractionsPilotMod.LOG.info("pilot marker " + marker.marker() + " of placement #" + marker.placementId() + " handed off at "
                + xyz(marker.pos()) + " facing " + marker.facing().getName());
    }

    @SubscribeEvent
    public void onChunkLoad(ChunkEvent.Load event) {
        if (!event.getWorld().isRemote) {
            chunksLoaded++;
        }
    }

    @Override
    public void generate(Random random, int chunkX, int chunkZ, World world, IChunkGenerator generator, IChunkProvider provider) {
        if (insideLeft <= 0 || world.provider.getDimension() != 0) {
            return;
        }
        insideLeft--;
        // The ruin is 9 wide: with this corner it needs this chunk and those two to the west and north.
        ResourceLocation type = StructureAbstractionsPilotMod.id("request_ruin");
        RequiredChunks needed = StructureAbstractionsApi.requiredChunks(type, chunkX << 4, chunkZ << 4, Rotation.NONE);
        boolean marked = true;
        for (int cx = needed.minChunkX(); cx <= needed.maxChunkX(); cx++) {
            for (int cz = needed.minChunkZ(); cz <= needed.maxChunkZ(); cz++) {
                Chunk chunk = provider.getLoadedChunk(cx, cz);
                marked &= chunk != null && chunk.isTerrainPopulated();
            }
        }
        insideAllMarked += marked ? 1 : 0;
        PlacementAnswer answer = StructureAbstractionsApi.request(world, type, chunkX << 4, chunkZ << 4, Rotation.NONE, "inside " + chunkX + " " + chunkZ);
        insideAnswers.merge(answer.status() + " (" + answer.text() + ")", 1, Integer::sum);
    }

    /**
     * Looks for a spot for one house, from the world's spawn outward, as a mod could that wants its
     * house there before the first player joins. At every start the key is looked up first.
     */
    static void serverStarted(MinecraftServer server) {
        if (!AT_START) {
            return;
        }
        WorldServer world = server.getWorld(0);
        ResourceLocation type = StructureAbstractionsPilotMod.id("house");
        BlockPos spawn = world.getSpawnPoint();
        PlacementAnswer answer = StructureAbstractionsApi.lookup(world, START_KEY);
        StructureAbstractionsPilotMod.LOG.info("pilot at start: tick " + server.getTickCounter() + ", players " + world.playerEntities.size() + ", spawn "
                + xyz(spawn) + ", lookup " + describe(world, answer));
        for (int ring = 0; ring <= 16; ring++) {
            for (int dx = -ring; dx <= ring; dx++) {
                for (int dz = -ring; dz <= ring; dz++) {
                    if (answer.status().keyUsed() || answer.status() == PlacementAnswer.Status.ERROR || Math.max(Math.abs(dx), Math.abs(dz)) != ring) {
                        continue;
                    }
                    int x = spawn.getX() + dx * 16;
                    int z = spawn.getZ() + dz * 16;
                    RequiredChunks needed = StructureAbstractionsApi.requiredChunks(type, x, z, Rotation.CLOCKWISE_90);
                    if (needed == null) {
                        StructureAbstractionsPilotMod.LOG.warn("pilot at start: no house: " + StructureAbstractionsApi.typeStatus(type));
                        return;
                    }
                    chunksLoaded = 0;
                    long start = System.nanoTime();
                    for (int cx = needed.minChunkX(); cx <= needed.generateMaxChunkX(); cx++) {
                        for (int cz = needed.minChunkZ(); cz <= needed.generateMaxChunkZ(); cz++) {
                            world.getChunkProvider().provideChunk(cx, cz);
                        }
                    }
                    long loaded = System.nanoTime();
                    int loads = chunksLoaded;
                    answer = StructureAbstractionsApi.request(world, type, x, z, Rotation.CLOCKWISE_90, START_KEY);
                    long built = System.nanoTime();
                    StructureAbstractionsPilotMod.LOG.info("pilot at start: request at " + x + " " + z + ": " + describe(world, answer) + " | chunk loads before "
                            + loads + " in " + (loaded - start) / 1000 + " us, during " + (chunksLoaded - loads) + ", " + (built - loaded) / 1000 + " us");
                }
            }
        }
    }

    static void registerCommands(FMLServerStartingEvent event) {
        if (ON) {
            event.registerServerCommand(INSTANCE.new RequestCommand(false));
            event.registerServerCommand(INSTANCE.new RequestCommand(true));
            event.registerServerCommand(new StorageCommand());
            event.registerServerCommand(new LookupCommand());
            event.registerServerCommand(new NeedsCommand());
            event.registerServerCommand(new VanillaCommand());
            event.registerServerCommand(new TypeCommand());
            event.registerServerCommand(INSTANCE.new InsideCommand());
            event.registerServerCommand(new StopPilot());
        }
    }

    private final class RequestCommand extends CommandBase {
        private final boolean repair;

        RequestCommand(boolean repair) {
            this.repair = repair;
        }

        @Override
        public String getName() {
            return repair ? "pilotrequestrepaired" : "pilotrequest";
        }

        /** Low enough for a function file, which runs several commands in one tick. */
        @Override
        public int getRequiredPermissionLevel() {
            return 2;
        }

        @Override
        public String getUsage(ICommandSender sender) {
            return "/" + getName() + " <dimension> <type> <x> <z> <0|90|180|270> <key>";
        }

        @Override
        public void execute(MinecraftServer server, ICommandSender sender, String[] args) throws CommandException {
            if (args.length < 6) {
                throw new WrongUsageException(getUsage(sender));
            }
            WorldServer world = world(server, args[0]);
            ResourceLocation type = new ResourceLocation(args[1]);
            int x = parseInt(args[2]);
            int z = parseInt(args[3]);
            Rotation rotation = rotation(args[4]);
            String key = key(args, 5);
            Map<Long, Integer> before = blocksByChunk(world);
            int loadedBefore = world.getChunkProvider().getLoadedChunkCount();
            chunksLoaded = 0;
            long start = System.nanoTime();
            PlacementAnswer answer = StructureAbstractionsApi.request(world, type, x, z, rotation, key);
            long micros = (System.nanoTime() - start) / 1000;
            if (repair && answer.status() == PlacementAnswer.Status.COMPLETED) {
                tell(sender, "pilot repaired " + repair(world, answer.placement()) + " blocks");
            }
            int loads = chunksLoaded;
            int loadedAfter = world.getChunkProvider().getLoadedChunkCount();
            Map<Long, Integer> after = blocksByChunk(world);
            int changed = 0;
            for (Map.Entry<Long, Integer> chunk : after.entrySet()) {
                changed += chunk.getValue().equals(before.get(chunk.getKey())) ? 0 : 1;
            }
            tell(sender, "pilot request " + key(args) + ": " + describe(world, answer) + " | chunk loads " + loads + ", loaded chunks "
                    + loadedBefore + " then " + loadedAfter + ", chunks with changed blocks " + changed + ", " + micros + " us");
        }
    }

    /** For each loaded chunk a number worked out from every block state in it. */
    private static Map<Long, Integer> blocksByChunk(WorldServer world) {
        Map<Long, Integer> out = new HashMap<>();
        for (Chunk chunk : world.getChunkProvider().getLoadedChunks()) {
            int hash = 0;
            for (ExtendedBlockStorage section : chunk.getBlockStorageArray()) {
                for (int i = 0; i < 4096; i++) {
                    hash = 31 * hash + (section == Chunk.NULL_BLOCK_STORAGE ? 0 : Block.getStateId(section.get(i & 15, i >> 8, i >> 4 & 15)));
                }
            }
            out.put(ChunkPos.asLong(chunk.x, chunk.z), hash);
        }
        return out;
    }

    /** Places a template with the game's own code on the ground at the spot, only to compare the time. */
    private static final class VanillaCommand extends CommandBase {
        @Override
        public String getName() {
            return "pilotvanilla";
        }

        @Override
        public String getUsage(ICommandSender sender) {
            return "/pilotvanilla <dimension> <template> <x> <z>";
        }

        @Override
        public void execute(MinecraftServer server, ICommandSender sender, String[] args) throws CommandException {
            if (args.length != 4) {
                throw new WrongUsageException(getUsage(sender));
            }
            WorldServer world = world(server, args[0]);
            Template template = world.getStructureTemplateManager().getTemplate(server, new ResourceLocation(args[1]));
            BlockPos at = new BlockPos(parseInt(args[2]), 0, parseInt(args[3]));
            BlockPos corner = world.getTopSolidOrLiquidBlock(at).down();
            long start = System.nanoTime();
            template.addBlocksToWorld(world, corner, new PlacementSettings(), 2);
            tell(sender, "pilot vanilla " + args[1] + " at " + xyz(corner) + ": " + (System.nanoTime() - start) / 1000 + " us");
        }
    }

    private final class InsideCommand extends CommandBase {
        @Override
        public String getName() {
            return "pilotinside";
        }

        @Override
        public String getUsage(ICommandSender sender) {
            return "/pilotinside <n>";
        }

        @Override
        public void execute(MinecraftServer server, ICommandSender sender, String[] args) throws CommandException {
            if (args.length != 1) {
                throw new WrongUsageException(getUsage(sender));
            }
            tell(sender, "pilot inside: " + insideAnswers + ", every needed chunk was marked decorated for " + insideAllMarked);
            insideAnswers.clear();
            insideAllMarked = 0;
            insideLeft = parseInt(args[0], 0);
        }
    }

    private static final class StorageCommand extends CommandBase {
        @Override
        public String getName() {
            return "pilotstorage";
        }

        @Override
        public String getUsage(ICommandSender sender) {
            return "/pilotstorage <dimension> <key | x1 y1 z1 x2 y2 z2>";
        }

        @Override
        public void execute(MinecraftServer server, ICommandSender sender, String[] args) throws CommandException {
            if (args.length < 2) {
                throw new WrongUsageException(getUsage(sender));
            }
            WorldServer world = world(server, args[0]);
            BlockPos from;
            BlockPos to;
            if (args.length == 7) {
                from = new BlockPos(parseInt(args[1]), parseInt(args[2]), parseInt(args[3]));
                to = new BlockPos(parseInt(args[4]), parseInt(args[5]), parseInt(args[6]));
            } else {
                PlacementView placement = StructureAbstractionsApi.lookup(world, key(args, 1)).placement();
                if (placement == null) {
                    throw new CommandException("pilot: no placement under this key");
                }
                from = placement.anchor();
                to = placement.highestCorner();
            }
            chunksLoaded = 0;
            String report = StorageRepair.report(world, from, to);
            tell(sender, "pilot storage " + buildString(args, 1) + ": " + report + " | chunk loads " + chunksLoaded);
        }
    }

    private static final class TypeCommand extends CommandBase {
        @Override
        public String getName() {
            return "pilottype";
        }

        @Override
        public String getUsage(ICommandSender sender) {
            return "/pilottype <type>";
        }

        @Override
        public void execute(MinecraftServer server, ICommandSender sender, String[] args) throws CommandException {
            if (args.length != 1) {
                throw new WrongUsageException(getUsage(sender));
            }
            ResourceLocation type = new ResourceLocation(args[0]);
            tell(sender, "pilot type " + type + ": " + StructureAbstractionsApi.typeStatus(type) + " | markers "
                    + StructureAbstractionsApi.templateMarkers(type));
        }
    }

    private static final class LookupCommand extends CommandBase {
        @Override
        public String getName() {
            return "pilotlookup";
        }

        @Override
        public String getUsage(ICommandSender sender) {
            return "/pilotlookup <dimension> <key>";
        }

        @Override
        public void execute(MinecraftServer server, ICommandSender sender, String[] args) throws CommandException {
            if (args.length < 2) {
                throw new WrongUsageException(getUsage(sender));
            }
            WorldServer world = world(server, args[0]);
            int loadedBefore = world.getChunkProvider().getLoadedChunkCount();
            PlacementAnswer answer = StructureAbstractionsApi.lookup(world, key(args, 1));
            int loadedAfter = world.getChunkProvider().getLoadedChunkCount();
            tell(sender, "pilot lookup " + buildString(args, 1) + ": " + describe(world, answer) + " | loaded chunks " + loadedBefore + " then "
                    + loadedAfter);
        }
    }

    private static final class NeedsCommand extends CommandBase {
        @Override
        public String getName() {
            return "pilotneeds";
        }

        /** Low enough for a function file, which runs several commands in one tick. */
        @Override
        public int getRequiredPermissionLevel() {
            return 2;
        }

        @Override
        public String getUsage(ICommandSender sender) {
            return "/pilotneeds <type> <x> <z> <0|90|180|270> [generate <dimension>]";
        }

        @Override
        public void execute(MinecraftServer server, ICommandSender sender, String[] args) throws CommandException {
            if (args.length != 4 && !(args.length == 6 && args[4].equals("generate"))) {
                throw new WrongUsageException(getUsage(sender));
            }
            RequiredChunks needed = StructureAbstractionsApi.requiredChunks(new ResourceLocation(args[0]), parseInt(args[1]), parseInt(args[2]),
                    rotation(args[3]));
            String text = "pilot needs " + args[0] + " " + args[1] + " " + args[2] + " " + args[3] + ": " + needed;
            if (args.length == 6 && needed != null) {
                WorldServer world = world(server, args[5]);
                int there = 0;
                int n = 0;
                long start = System.nanoTime();
                for (int cx = needed.minChunkX(); cx <= needed.generateMaxChunkX(); cx++) {
                    for (int cz = needed.minChunkZ(); cz <= needed.generateMaxChunkZ(); cz++) {
                        if (world.getChunkProvider().isChunkGeneratedAt(cx, cz)) {
                            there++;
                        }
                        world.getChunkProvider().provideChunk(cx, cz);
                        n++;
                    }
                }
                text += "; loaded " + n + " chunks, " + there + " of them existed before, in " + (System.nanoTime() - start) / 1000000 + " ms";
            }
            tell(sender, text);
        }
    }

    private static WorldServer world(MinecraftServer server, String dimension) throws CommandException {
        return server.getWorld(CommandBase.parseInt(dimension));
    }

    private static Rotation rotation(String degrees) throws CommandException {
        switch (degrees) {
            case "0":
                return Rotation.NONE;
            case "90":
                return Rotation.CLOCKWISE_90;
            case "180":
                return Rotation.CLOCKWISE_180;
            case "270":
                return Rotation.COUNTERCLOCKWISE_90;
            default:
                throw new CommandException("pilot: no rotation " + degrees);
        }
    }

    private static String key(String[] args, int from) {
        String text = CommandBase.buildString(args, from);
        if (text.equals("(long)")) {
            StringBuilder key = new StringBuilder();
            for (int i = 0; i < 201; i++) {
                key.append('k');
            }
            return key.toString();
        }
        return text.equals("(empty)") ? "" : text;
    }

    private static String key(String[] args) {
        return CommandBase.buildString(args, 5);
    }

    private static void tell(ICommandSender sender, String text) {
        sender.sendMessage(new TextComponentString(text));
        StructureAbstractionsPilotMod.LOG.info(text);
    }

    private static String describe(World world, PlacementAnswer answer) {
        StringBuilder text = new StringBuilder(answer.status().name()).append(" (").append(answer.text()).append(")");
        if (answer.rejectionReason() != null) {
            text.append(" reason ").append(answer.rejectionReason());
        }
        if (answer.requiredChunks() != null) {
            text.append(" needs ").append(answer.requiredChunks());
        }
        PlacementView p = answer.placement();
        if (p != null) {
            text.append(" placement #").append(p.id()).append(" ").append(p.structureType()).append(" anchor ").append(xyz(p.anchor())).append(" ")
                    .append(p.rotation()).append(" parts ").append(p.partsBuilt()).append(" built ").append(p.partsPending()).append(" pending, highest corner ")
                    .append(xyz(p.highestCorner())).append(file(p) == null ? "" : p.highestCorner().equals(highest(p)) ? " as in the file" : " but the file gives " + xyz(highest(p)));
            text.append("; ").append(compare(world, p));
        }
        for (MarkerPosition m : answer.markers()) {
            text.append("; marker ").append(m).append(" on ").append(world.isBlockLoaded(m.pos())
                    ? world.getBlockState(m.pos()).getBlock().getRegistryName() : "a chunk not loaded");
        }
        return text.toString();
    }

    /** Template files as first read: a pack maker can replace a file while the server runs, which must change nothing. */
    private static final Map<ResourceLocation, NBTTagCompound> TEMPLATES = new TreeMap<>();

    /** The template file of a placement as first read, or null when there is none. */
    private static NBTTagCompound file(PlacementView p) {
        ResourceLocation id = p.template();
        NBTTagCompound first = TEMPLATES.get(id);
        if (first != null) {
            return first;
        }
        File pack = new File(Loader.instance().getConfigDir(), "structureabstractions/templates/" + id.getNamespace() + "/" + id.getPath() + ".nbt");
        try (InputStream in = pack.isFile() ? new FileInputStream(pack)
                : RequestPilot.class.getResourceAsStream("/assets/" + id.getNamespace() + "/structures/" + id.getPath() + ".nbt")) {
            NBTTagCompound root = in == null ? null : CompressedStreamTools.readCompressed(in);
            if (root != null) {
                TEMPLATES.put(id, root);
            }
            return root;
        } catch (IOException e) {
            throw new IllegalStateException("the pilot cannot read template " + id, e);
        }
    }

    private static BlockPos size(PlacementView p) {
        NBTTagList size = file(p).getTagList("size", Constants.NBT.TAG_INT);
        return new BlockPos(size.getIntAt(0), size.getIntAt(1), size.getIntAt(2));
    }

    /** The corner worked out from the template file, to compare with what the library says. */
    private static BlockPos highest(PlacementView p) {
        BlockPos size = size(p);
        boolean turned = p.rotation() == Rotation.CLOCKWISE_90 || p.rotation() == Rotation.COUNTERCLOCKWISE_90;
        return p.anchor().add((turned ? size.getZ() : size.getX()) - 1, size.getY() - 1, (turned ? size.getX() : size.getZ()) - 1);
    }

    private static int repair(World world, PlacementView p) {
        return StorageRepair.repair(world, p.anchor(), p.highestCorner(), p.rotation());
    }

    /** Compares every block of the template file, turned by the game's own code, with the world. */
    private static String compare(World world, PlacementView p) {
        NBTTagCompound root = file(p);
        if (root == null) {
            return "template file not found";
        }
        BlockPos size = size(p);
        PlacementSettings settings = new PlacementSettings().setRotation(p.rotation());
        BlockPos corner = Template.transformedBlockPos(settings, new BlockPos(size.getX() - 1, 0, size.getZ() - 1));
        BlockPos lowest = new BlockPos(Math.min(0, corner.getX()), 0, Math.min(0, corner.getZ()));
        NBTTagList palette = root.getTagList("palette", Constants.NBT.TAG_COMPOUND);
        NBTTagList blocks = root.getTagList("blocks", Constants.NBT.TAG_COMPOUND);
        int same = 0;
        int other = 0;
        int notLoaded = 0;
        String first = "";
        for (int i = 0; i < blocks.tagCount(); i++) {
            NBTTagCompound b = blocks.getCompoundTagAt(i);
            NBTTagList at = b.getTagList("pos", Constants.NBT.TAG_INT);
            IBlockState expected = NBTUtil.readBlockState(palette.getCompoundTagAt(b.getInteger("state"))).withRotation(p.rotation());
            BlockPos pos = Template.transformedBlockPos(settings, new BlockPos(at.getIntAt(0), at.getIntAt(1), at.getIntAt(2))).subtract(lowest)
                    .add(p.anchor());
            if (!world.isBlockLoaded(pos)) {
                notLoaded++;
            } else if (world.getBlockState(pos) == expected || expected.getBlock() == Blocks.AIR && world.isAirBlock(pos)) {
                same++;
            } else {
                other++;
                first = first.isEmpty() ? " (first at " + xyz(pos) + ": " + world.getBlockState(pos) + " for " + expected + ")" : first;
            }
        }
        return "template blocks " + blocks.tagCount() + ": " + same + " as in the file, " + other + " different" + first + ", " + notLoaded + " not loaded";
    }

    private static String xyz(BlockPos pos) {
        return pos.getX() + " " + pos.getY() + " " + pos.getZ();
    }
}
