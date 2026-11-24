package com.mahghuuuls.structureabstractions.pilot;

import com.mahghuuuls.structureabstractions.api.MarkerContext;
import com.mahghuuuls.structureabstractions.api.StructureRegistrationEvent;
import com.mahghuuuls.structureabstractions.api.StructureTypeSpec;

import java.util.Collections;
import java.util.List;
import java.util.Random;

import net.minecraft.command.CommandBase;
import net.minecraft.command.CommandException;
import net.minecraft.command.CommandHandler;
import net.minecraft.command.ICommandSender;
import net.minecraft.server.MinecraftServer;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.text.TextComponentString;
import net.minecraft.tileentity.TileEntityChest;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.Rotation;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraft.world.gen.feature.WorldGenerator;
import net.minecraftforge.fml.common.Loader;
import net.minecraft.world.storage.loot.LootTableList;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.registry.GameRegistry;
import net.minecraftforge.fml.common.event.FMLPreInitializationEvent;
import net.minecraftforge.fml.common.event.FMLServerAboutToStartEvent;
import net.minecraftforge.fml.common.event.FMLServerStartingEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;

/**
 * Test-only consumer of the Structure Abstractions library. It may use only the library's public
 * API, as an outside mod would, so it proves that API from the outside. Never published.
 *
 * <p>It registers the pilot ruin. With the JVM property
 * {@code structureabstractions.pilot.fixtures=invalid} it also registers broken structure types,
 * to show how the library reports them; with {@code structureabstractions.pilot.fixtures=testplace}
 * it registers structure types meant only for test placements.
 * {@code structureabstractions.pilot.chance} overrides the ruin's chance for test runs,
 * {@code structureabstractions.pilot.limit} gives it an occurrence limit (save-wide, or per dimension
 * with {@code structureabstractions.pilot.limitscope=dimension}),
 * {@code structureabstractions.pilot.biometypes=A,B} allows it only in those Forge biome types, and
 * {@code structureabstractions.pilot.rotations=north} allows the ruin only its built ("north")
 * rotation; {@code structureabstractions.pilot.sacommand=late} registers a command named
 * {@code sa} after the library's, and {@code =early} a command with the alias {@code sa} before
 * it, standing in for another mod that owns that name. When Rex's Additional Structures is
 * installed, {@code /pilotrexs <template> <x> <z> [y]} makes Rex's own generator build one of
 * its structures there, called by reflection, so adapter tests can force an external structure;
 * the pilot keeps no compile dependency on Rex's.
 */
@Mod(modid = StructureAbstractionsPilotMod.MOD_ID, name = "Structure Abstractions Pilot", version = "1.0.0",
        dependencies = "required-after:structureabstractions", acceptableRemoteVersions = "*")
public class StructureAbstractionsPilotMod {

    public static final String MOD_ID = "structureabstractionspilot";

    private static final boolean INVALID_FIXTURES = "invalid".equals(System.getProperty("structureabstractions.pilot.fixtures"));
    private static final boolean TESTPLACE_FIXTURES = "testplace".equals(System.getProperty("structureabstractions.pilot.fixtures"));
    /** "late": a command named sa, registered after the library's; "early": a command with the alias sa, registered before it. */
    private static final String SA_COMMAND = System.getProperty("structureabstractions.pilot.sacommand", "");
    /** Test only: a generator that writes into every fourth ruin, and a ruin type whose sand falls by itself. */
    private static final boolean CLASH = "true".equals(System.getProperty("structureabstractions.pilot.clash"));
    private static final boolean NORTH_ONLY = "north".equals(System.getProperty("structureabstractions.pilot.rotations"));

    private StructureRegistrationEvent keptEvent;

    @Mod.EventHandler
    public void preInit(FMLPreInitializationEvent event) {
        MinecraftForge.EVENT_BUS.register(this);
        if (CLASH) {
            // Between the library's builder (a low weight) and its clash check (the highest weight).
            GameRegistry.registerWorldGenerator(new ClashingGenerator(), 1000);
        }
    }

    @SubscribeEvent
    public void registerStructures(StructureRegistrationEvent event) {
        if ("none".equals(System.getProperty("structureabstractions.pilot.types"))) {
            // Stands in for the pilot being removed: the library finds saved placements of types
            // nobody registers.
            return;
        }
        StructureTypeSpec.Builder ruin = StructureTypeSpec.builder()
                .template(id("ruin"))
                .allowDimensions(0)
                .chance(Double.parseDouble(System.getProperty("structureabstractions.pilot.chance", "0.02")))
                .onMarker("loot", StructureAbstractionsPilotMod::fillLootChest);
        if (NORTH_ONLY) {
            ruin.rotations(Rotation.NONE);
        }
        String biomeTypes = System.getProperty("structureabstractions.pilot.biometypes");
        if (biomeTypes != null) {
            ruin.allowBiomeTypes(biomeTypes.split(","));
        }
        String limit = System.getProperty("structureabstractions.pilot.limit");
        if (limit != null) {
            ruin.occurrenceLimit(Integer.parseInt(limit), "dimension".equals(System.getProperty("structureabstractions.pilot.limitscope"))
                    ? StructureTypeSpec.LimitScope.DIMENSION : StructureTypeSpec.LimitScope.SAVE);
        }
        event.register(id("ruin"), ruin.build());
        if (CLASH) {
            event.register(id("clash_sand"), StructureTypeSpec.builder().template(id("fixture_sand")).allowDimensions(0).chance(0.3).build());
        }

        if (TESTPLACE_FIXTURES) {
            // Placed only by /structureabstractions testplace: its entrance route reaches past its
            // blocks, so a test placement can put only the route into another chunk.
            event.register(id("fixture_outer_route"), StructureTypeSpec.builder().template(id("fixture_outer_route"))
                    .allowDimensions(0).rotations(Rotation.NONE).chance(0).spacing(0).build());
            // A flat slab with no clearance, so only the overlap and entrance rules can refuse it.
            event.register(id("fixture_slab"), StructureTypeSpec.builder().template(id("fixture_slab"))
                    .allowDimensions(0).rotations(Rotation.NONE).chance(0).spacing(0).build());
            // A slab for uneven ground: it sits on the highest ground and its foundation reaches up
            // to 8 blocks down, so its foundation can reach into another placement.
            event.register(id("fixture_foundation"), StructureTypeSpec.builder().template(id("fixture_foundation"))
                    .allowDimensions(0).rotations(Rotation.NONE).chance(0).spacing(0).maxGroundVariation(8).foundationDepth(8).build());
            // A platform whose entrance route, outside its blocks, is in none of its own spaces. It
            // may dig in, so it can be placed on ground a foundation fixture has changed.
            event.register(id("fixture_open_route"), StructureTypeSpec.builder().template(id("fixture_open_route"))
                    .allowDimensions(0).rotations(Rotation.NONE).chance(0).spacing(0).maxGroundVariation(8).hillsideExcavation(true).build());
            // The ruin with a loot handler that always throws, for the marker failure rule.
            event.register(id("fixture_failing_loot"), StructureTypeSpec.builder().template(id("ruin")).allowDimensions(0)
                    .rotations(Rotation.NONE).chance(0).spacing(0).onMarker("loot", context -> {
                        throw new IllegalStateException("fixture_failing_loot fails on purpose");
                    }).build());
            // A surface shrine and a deep dungeon in one spacing group that lets its own members
            // share columns, and the same pair in a group without that exception.
            event.register(id("fixture_shrine"), layer("fixture_shrine", "pilot_layers", true));
            event.register(id("fixture_deep_dungeon"), layer("fixture_deep_dungeon", "pilot_layers", true));
            event.register(id("fixture_shrine_plain"), layer("fixture_shrine", "pilot_plain", false));
            event.register(id("fixture_deep_dungeon_plain"), layer("fixture_deep_dungeon", "pilot_plain", false));
            // A ruin captured and declared with the library's own authoring commands in a development run,
            // copied here from the server's export folder.
            event.register(id("fixture_captured"), StructureTypeSpec.builder().template(id("fixture_captured")).allowDimensions(0)
                    .rotations(Rotation.NONE).chance(0).spacing(0).onMarker("loot", StructureAbstractionsPilotMod::fillLootChest).build());
        }

        if (INVALID_FIXTURES) {
            // The broken types get a real chance, so "none of them is ever placed" can only hold
            // because the library disables them, not because their chance roll never passes.
            event.register(id("fixture_missing_block"), StructureTypeSpec.builder().template(id("fixture_missing_block")).chance(0.5).build());
            event.register(id("fixture_empty"), StructureTypeSpec.builder().template(id("fixture_empty")).chance(0.5).build());
            event.register(id("fixture_oversized"), StructureTypeSpec.builder().template(id("fixture_oversized")).chance(0.5).build());
            event.register(id("fixture_outside"), StructureTypeSpec.builder().template(id("fixture_outside")).chance(0.5)
                    .onMarker("loot", StructureAbstractionsPilotMod::fillLootChest).build());
            event.register(id("fixture_captured_margin"), StructureTypeSpec.builder().template(id("fixture_captured_margin")).chance(0).build());
            event.register(id("fixture_no_blocks"), StructureTypeSpec.builder().template(id("fixture_no_blocks")).chance(0.5).build());
            event.register(id("fixture_bad_property"), StructureTypeSpec.builder().template(id("fixture_bad_property")).chance(0.5).build());
            event.register(id("ruin"), StructureTypeSpec.builder().template(id("ruin")).chance(0).build());
            keptEvent = event;
        }
    }

    /** Stands in for another mod's command that has the alias sa and was registered before the library's. */
    @Mod.EventHandler
    public void serverAboutToStart(FMLServerAboutToStartEvent event) {
        ClashingGenerator.reset();
        if ("early".equals(SA_COMMAND)) {
            ((CommandHandler) event.getServer().getCommandManager()).registerCommand(new PilotCommand("pilotcmd", Collections.singletonList("sa")));
        }
    }

    private static final class PilotCommand extends CommandBase {
        private final String name;
        private final List<String> aliases;

        PilotCommand(String name, List<String> aliases) {
            this.name = name;
            this.aliases = aliases;
        }

        @Override
        public String getName() {
            return name;
        }

        @Override
        public List<String> getAliases() {
            return aliases;
        }

        @Override
        public String getUsage(ICommandSender sender) {
            return "/" + name;
        }

        @Override
        public void execute(MinecraftServer server, ICommandSender sender, String[] args) {
            sender.sendMessage(new TextComponentString("pilot /" + name + " answered"));
        }
    }

    /**
     * Notes every block the world reports as changed while it listens. In loaded, populated
     * chunks the world reports each block a generator sets, so this observes Rex's writes.
     */
    private static final class WriteRecorder implements net.minecraft.world.IWorldEventListener {
        private int count;
        private int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
        private int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;

        @Override
        public void notifyBlockUpdate(World world, BlockPos pos, net.minecraft.block.state.IBlockState oldState,
                                      net.minecraft.block.state.IBlockState newState, int flags) {
            if (oldState == newState) {
                return;
            }
            count++;
            minX = Math.min(minX, pos.getX());
            minY = Math.min(minY, pos.getY());
            minZ = Math.min(minZ, pos.getZ());
            maxX = Math.max(maxX, pos.getX());
            maxY = Math.max(maxY, pos.getY());
            maxZ = Math.max(maxZ, pos.getZ());
        }

        String describe() {
            return count == 0 ? "writes 0" : "writes " + count + " within [" + minX + "," + minY + "," + minZ + " -> " + maxX + "," + maxY + "," + maxZ + "]";
        }

        @Override
        public void notifyLightSet(BlockPos pos) {
        }

        @Override
        public void markBlockRangeForRenderUpdate(int x1, int y1, int z1, int x2, int y2, int z2) {
        }

        @Override
        public void playSoundToAllNearExcept(@javax.annotation.Nullable net.minecraft.entity.player.EntityPlayer player, net.minecraft.util.SoundEvent sound,
                                             net.minecraft.util.SoundCategory category, double x, double y, double z, float volume, float pitch) {
        }

        @Override
        public void playRecord(net.minecraft.util.SoundEvent sound, BlockPos pos) {
        }

        @Override
        public void spawnParticle(int id, boolean ignoreRange, double x, double y, double z, double xSpeed, double ySpeed, double zSpeed, int... parameters) {
        }

        @Override
        public void spawnParticle(int id, boolean ignoreRange, boolean minimiseParticleLevel, double x, double y, double z, double xSpeed,
                                  double ySpeed, double zSpeed, int... parameters) {
        }

        @Override
        public void onEntityAdded(net.minecraft.entity.Entity entity) {
        }

        @Override
        public void onEntityRemoved(net.minecraft.entity.Entity entity) {
        }

        @Override
        public void broadcastSound(int soundID, BlockPos pos, int data) {
        }

        @Override
        public void playEvent(net.minecraft.entity.player.EntityPlayer player, int type, BlockPos blockPos, int data) {
        }

        @Override
        public void sendBlockBreakProgress(int breakerId, BlockPos pos, int progress) {
        }
    }

    /**
     * How many of the 5 by 5 chunks around a chunk are loaded and populated. The world reports
     * a block change to listeners only in a populated chunk, and a Rex's template reaches at most
     * 18 blocks from its position, so with all 25 populated every write is reported.
     */
    private static String populatedAround(World world, int cx, int cz) {
        int populated = 0;
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                net.minecraft.world.chunk.Chunk chunk = world.getChunkProvider().getLoadedChunk(cx + dx, cz + dz);
                if (chunk != null && chunk.isPopulated()) {
                    populated++;
                }
            }
        }
        return "chunks populated around " + populated + "/25";
    }

    /** Builds one Rex's structure through Rex's own generator; for adapter tests only. */
    private static final class RexsFixtureCommand extends CommandBase {
        @Override
        public String getName() {
            return "pilotrexs";
        }

        @Override
        public String getUsage(ICommandSender sender) {
            return "/pilotrexs <template> <x> <z> [y]";
        }

        @Override
        public void execute(MinecraftServer server, ICommandSender sender, String[] args) throws CommandException {
            if (args.length < 3) {
                throw new CommandException(getUsage(sender));
            }
            World world = sender.getEntityWorld();
            int x = parseInt(args[1]);
            int z = parseInt(args[2]);
            // Load the chunk first: an unloaded chunk reports height 0.
            world.getChunk(x >> 4, z >> 4);
            int y = args.length > 3 ? parseInt(args[3]) : world.getHeight(x, z);
            String populated = populatedAround(world, x >> 4, z >> 4);
            boolean generated;
            WriteRecorder writes = new WriteRecorder();
            world.addEventListener(writes);
            try {
                WorldGenerator generator = (WorldGenerator) Class.forName("xxrexraptorxx.additionalstructures.world.StructureGenerator")
                        .getConstructor(String.class).newInstance(args[0]);
                generated = generator.generate(world, new Random(), new BlockPos(x, y, z));
            } catch (ReflectiveOperationException | ClassCastException e) {
                throw new CommandException("pilot rexs failed: " + e);
            } finally {
                world.removeEventListener(writes);
            }
            sender.sendMessage(new TextComponentString("pilot rexs " + args[0] + " at " + x + " " + y + " " + z + ": generate returned " + generated
                    + "; " + writes.describe() + "; " + populated));
        }
    }

    @Mod.EventHandler
    public void serverStarting(FMLServerStartingEvent event) {
        if (Loader.isModLoaded("additionalstructures")) {
            event.registerServerCommand(new RexsFixtureCommand());
        }
        if ("late".equals(SA_COMMAND)) {
            // Stands in for another mod that owns /sa, registered after the library's commands.
            event.registerServerCommand(new PilotCommand("sa", Collections.<String>emptyList()));
        }
        if (keptEvent != null) {
            keptEvent.register(id("fixture_late"), StructureTypeSpec.builder().template(id("ruin")).chance(0).build());
        }
    }

    private static void fillLootChest(MarkerContext context) {
        TileEntity tile = context.world().getTileEntity(context.pos());
        if (tile instanceof TileEntityChest) {
            ((TileEntityChest) tile).setLootTable(LootTableList.CHESTS_SIMPLE_DUNGEON, context.world().rand.nextLong());
        }
        if (CLASH) {
            ClashingGenerator.consider(context.world(), context.placementId(), context.pos());
        }
    }

    private static StructureTypeSpec layer(String template, String group, boolean shareColumns) {
        StructureTypeSpec.Builder spec = StructureTypeSpec.builder().template(id(template))
                .allowDimensions(0).rotations(Rotation.NONE).chance(0).spacingGroup(group);
        if (shareColumns) {
            spec.shareColumnsWith(group);
        }
        return spec.build();
    }

    private static ResourceLocation id(String path) {
        return new ResourceLocation(MOD_ID, path);
    }
}
