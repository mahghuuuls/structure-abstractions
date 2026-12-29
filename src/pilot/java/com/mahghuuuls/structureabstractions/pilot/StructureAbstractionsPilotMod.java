package com.mahghuuuls.structureabstractions.pilot;

import com.mahghuuuls.structureabstractions.api.CreatureEntry;
import com.mahghuuuls.structureabstractions.api.CreatureSet;
import com.mahghuuuls.structureabstractions.api.MarkerContext;
import com.mahghuuuls.structureabstractions.api.PieceFile;
import com.mahghuuuls.structureabstractions.api.RoomSet;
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
import net.minecraftforge.fml.common.FMLCommonHandler;
import net.minecraftforge.fml.common.Loader;
import net.minecraft.world.storage.loot.LootTableList;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.registry.GameRegistry;
import net.minecraftforge.fml.common.event.FMLPreInitializationEvent;
import net.minecraftforge.fml.common.event.FMLServerAboutToStartEvent;
import net.minecraftforge.fml.common.event.FMLServerStartedEvent;
import net.minecraftforge.fml.common.event.FMLServerStartingEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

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
 * {@code structureabstractions.pilot.hall=<chance>} registers a 48 by 48 hall built in parts, in the
 * dimensions of {@code structureabstractions.pilot.halldims} (default 0) and with the occurrence
 * limit of {@code structureabstractions.pilot.halllimit} and the ground variation and foundation depth
 * of {@code structureabstractions.pilot.hallground=<variation>,<depth>} when given;
 * {@code structureabstractions.pilot.crypt=<chance>} registers a 32 by 32 crypt placed underground
 * in y 10 to 40 and built in parts, in the overworld;
 * {@code structureabstractions.pilot.large=<chance>} registers a 64 by 64 surface slab that accepts
 * ground variation and foundation depth 12, and {@code structureabstractions.pilot.largedeep=<chance>}
 * the same slab underground in y 10 to 40, both in the overworld;
 * {@code structureabstractions.pilot.noload=true} makes the supported mods' fixture commands skip
 * loading and ticking the chunks around their spot; {@code /pilotgenerated} counts the chunks of a
 * box that exist, without loading any; {@code /pilotgo} moves the
 * player to another dimension.
 * {@code structureabstractions.pilot.big=<name>:<surface|underground|sky>:<chance>,...} registers types
 * whose files a test run brings itself, see {@link #registerBig}, and
 * {@code structureabstractions.pilot.group=<name>} puts them into one spacing group.
 * {@code structureabstractions.pilot.solid=true} makes land without caves and ravines, and
 * {@code structureabstractions.pilot.frozen=true} makes every ocean a frozen ocean.
 * {@code structureabstractions.pilot.features=true} logs each Nether feature a chunk is allowed to make.
 * {@code structureabstractions.pilot.rotations=north} allows the ruin only its built ("north")
 * rotation; {@code structureabstractions.pilot.requests=true} adds the types and commands of
 * {@link RequestPilot}, which places structures on request;
 * {@code structureabstractions.pilot.sacommand=late} registers a command named
 * {@code sa} after the library's, and {@code =early} a command with the alias {@code sa} before
 * it, standing in for another mod that owns that name. When Rex's Additional Structures is
 * installed, {@code /pilotrexs <template> <x> <z> [y]} makes Rex's own generator build one of
 * its structures there, called by reflection, so adapter tests can force an external structure;
 * when Dungeons2 is installed, {@code /pilotdungeons2 <x> <z>} does the same with a Dungeons2
 * dungeon planned at that site, and {@code /pilotdungeons2queue <x> <z>} adds a site to
 * Dungeons2's own queue; when Ancient Warfare 2 is installed, {@code /pilotaw2 <template> <x> <z> [face]}
 * places and builds one of its structures and {@code /pilotaw2town <x> <z>} lets it place and build a
 * town; when Castle Dungeons is installed, {@code /pilotcastle <x> <z>} lets it lay out and build a
 * castle in that chunk; when Chocolate Quest Repoured is installed, {@code /pilotcqr <dungeon> <x> <z>}
 * lets it build one of its dungeons there and finds its writes by comparing the area before and
 * after; when Doomlike Dungeons is installed, {@code /pilotdld <x> <z>} lets it build the dungeon
 * centered in that chunk, and {@code /pilotdldpart <x> <z> <part x> <part z>} only that dungeon's
 * part in the chunk of the second spot, the way its world generation does; when Recurrent
 * Complex is installed, {@code /pilotrc <structure> <x> <z>} lets it generate one of its
 * structures centered there, the way its natural generation does; when Ice and Fire is installed,
 * {@code /pilotiaf <family> <x> <z>} lets one of its generators build that family's structure
 * there, and {@code /pilotiafsearch <structure>} starts its own structure search. The pilot keeps
 * no compile dependency on these mods.
 */
@Mod(modid = StructureAbstractionsPilotMod.MOD_ID, name = "Structure Abstractions Pilot", version = "1.0.0",
        dependencies = "required-after:structureabstractions", acceptableRemoteVersions = "*")
public class StructureAbstractionsPilotMod {

    public static final String MOD_ID = "structureabstractionspilot";

    /** Not the server's own logInfo: Forge leaves that method out of a single-player game. */
    static final Logger LOG = LogManager.getLogger("Structure Abstractions Pilot");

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
        RequestPilot.start();
        if ("true".equals(System.getProperty("structureabstractions.pilot.solid"))) {
            MinecraftForge.TERRAIN_GEN_BUS.register(SolidRock.class);
        }
        if ("true".equals(System.getProperty("structureabstractions.pilot.frozen"))) {
            MinecraftForge.TERRAIN_GEN_BUS.register(FrozenSeas.class);
        }
        if ("true".equals(System.getProperty("structureabstractions.pilot.features"))) {
            MinecraftForge.TERRAIN_GEN_BUS.register(new AllowedFeatures());
        }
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
        // Test only: types that take their template and its declarations from the pack template folder, by name.
        for (String pack : System.getProperty("structureabstractions.pilot.pack", "").split(",")) {
            if (!pack.isEmpty()) {
                StructureTypeSpec.Builder spec = StructureTypeSpec.builder().packTemplate(id(pack)).allowDimensions(0).chance(0).spacing(0)
                        .onMarker("loot", StructureAbstractionsPilotMod::fillLootChest);
                guards(spec, pack);
                event.register(id(pack), spec.build());
            }
        }
        String hall = System.getProperty("structureabstractions.pilot.hall");
        if (hall != null) {
            // Test-only: a 48 by 48 hall, built in parts. Its dimensions default to the overworld.
            StructureTypeSpec.Builder spec = StructureTypeSpec.builder().template(id("hall")).chance(Double.parseDouble(hall))
                    .onMarker("loot", StructureAbstractionsPilotMod::fillLootChest).onMarker("loot_far", StructureAbstractionsPilotMod::fillLootChest);
            for (String d : System.getProperty("structureabstractions.pilot.halldims", "0").split(",")) {
                spec.allowDimensions(Integer.parseInt(d.trim()));
            }
            String hallGround = System.getProperty("structureabstractions.pilot.hallground");
            if (hallGround != null) {
                // Test-only: a ground variation and foundation depth that let the hall stand on rough land, so fixtures find halls.
                String[] ground = hallGround.split(",");
                spec.maxGroundVariation(Integer.parseInt(ground[0].trim())).foundationDepth(Integer.parseInt(ground[1].trim()));
            }
            String hallLimit = System.getProperty("structureabstractions.pilot.halllimit");
            if (hallLimit != null) {
                spec.occurrenceLimit(Integer.parseInt(hallLimit), StructureTypeSpec.LimitScope.SAVE);
            }
            event.register(id("hall"), spec.build());
        }
        String crypt = System.getProperty("structureabstractions.pilot.crypt");
        if (crypt != null) {
            // Test-only: a 32 by 32 crypt underground, built in parts.
            event.register(id("crypt"), StructureTypeSpec.builder().template(id("crypt")).allowDimensions(0).chance(Double.parseDouble(crypt))
                    .underground(10, 40).onMarker("loot", StructureAbstractionsPilotMod::fillLootChest).build());
        }
        String large = System.getProperty("structureabstractions.pilot.large");
        if (large != null) {
            // Test-only: a 64 by 64 surface slab, built in parts, that stands on rough land. No spacing, so a candidate next to
            // an earlier slab still reaches the vanilla check.
            event.register(id("large"), StructureTypeSpec.builder().template(id("fixture_large")).allowDimensions(0).chance(Double.parseDouble(large))
                    .spacing(0).maxGroundVariation(12).foundationDepth(12).build());
        }
        String largeDeep = System.getProperty("structureabstractions.pilot.largedeep");
        if (largeDeep != null) {
            // Test-only: the same 64 by 64 slab underground, wide enough to reach a mineshaft the world has not recorded yet.
            // No spacing, as above.
            event.register(id("large_deep"), StructureTypeSpec.builder().template(id("fixture_large")).allowDimensions(0)
                    .chance(Double.parseDouble(largeDeep)).spacing(0).underground(10, 40).build());
        }
        for (String big : System.getProperty("structureabstractions.pilot.big", "").split(",")) {
            if (!big.isEmpty()) {
                registerBig(event, big.split(":"));
            }
        }
        if (CLASH) {
            event.register(id("clash_sand"), StructureTypeSpec.builder().template(id("fixture_sand")).allowDimensions(0)
                    .chance(Double.parseDouble(System.getProperty("structureabstractions.pilot.clashsand", "0.3"))).build());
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
            // The crypt in narrow ranges, so a test placement puts it at a chosen depth: y 10 to 25 (well below a
            // village), and its only height 4 blocks under a desert temple's hidden chamber (y 38 to 45) or 12
            // blocks under it (y 30 to 37).
            event.register(id("fixture_crypt_deep"), crypt(10, 25));
            event.register(id("fixture_crypt_near_temple"), crypt(38, 45));
            event.register(id("fixture_crypt_below_temple"), crypt(30, 37));
            // Its only height y 25, so its space ends at y 32, 20 blocks under a piece whose floor is at y 53 (a
            // village well on the superflat test world); and its only height y 5, so its shell lies in the bedrock at y 4.
            event.register(id("fixture_crypt_village20"), crypt(25, 32));
            event.register(id("fixture_crypt_bedrock"), crypt(5, 12));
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
            // Not broken: a 64 by 64 type, the largest without wider defaults, with the terrain defaults for its size.
            event.register(id("fixture_large"), StructureTypeSpec.builder().template(id("fixture_large")).chance(0).build());
            event.register(id("fixture_no_blocks"), StructureTypeSpec.builder().template(id("fixture_no_blocks")).chance(0.5).build());
            event.register(id("fixture_bad_property"), StructureTypeSpec.builder().template(id("fixture_bad_property")).chance(0.5).build());
            event.register(id("ruin"), StructureTypeSpec.builder().template(id("ruin")).chance(0).build());
            keptEvent = event;
        }
    }

    /** Test only: oceans freeze over. This version of the game has the frozen ocean biome but never makes one by itself. */
    public static final class FrozenSeas {
        @SubscribeEvent
        public static void biomes(net.minecraftforge.event.terraingen.WorldTypeEvent.InitBiomeGens event) {
            net.minecraft.world.gen.layer.GenLayer[] layers = event.getNewBiomeGens().clone();
            for (int i = 0; i < layers.length; i++) {
                net.minecraft.world.gen.layer.GenLayer sea = layers[i];
                layers[i] = new net.minecraft.world.gen.layer.GenLayer(1) {
                    @Override
                    public int[] getInts(int x, int z, int width, int height) {
                        int[] ids = sea.getInts(x, z, width, height).clone();
                        for (int k = 0; k < ids.length; k++) {
                            if (ids[k] == 0 || ids[k] == 24) {
                                ids[k] = 10;
                            }
                        }
                        return ids;
                    }
                };
            }
            event.setNewBiomeGens(layers);
        }
    }

    /** Test only: a world without caves and ravines, where a big underground structure has room. */
    public static final class SolidRock {
        @SubscribeEvent
        public static void mapGen(net.minecraftforge.event.terraingen.InitMapGenEvent event) {
            if (event.getType() == net.minecraftforge.event.terraingen.InitMapGenEvent.EventType.CAVE
                    || event.getType() == net.minecraftforge.event.terraingen.InitMapGenEvent.EventType.RAVINE) {
                event.setNewGen(new net.minecraft.world.gen.MapGenBase());
            }
        }
    }

    /**
     * Test only: a structure whose files a test run puts into the pack folder as {@code big/<name>},
     * given as name, "surface", "underground", "sky", "island", "mountain", "ship" or "coast" (these two with their lowest water depth), and chance. The name may have its
     * dimensions after an @, as numbers and type names joined by +, or "any" for a type without a list;
     * without them it is for the overworld. After a ! come the biomes it allows, joined by +, as
     * namespace/name or as a kind of biome; after a = the file it lists when that is not its name. An
     * type on the ground with a slope is "slope" and may have its ground variation, foundation depth and spacing. An
     * underground type may have its range and then "cave" with the longest cave path, "surf" with the longest surface path, "size" with its
     * width, an x and its height, and the name of its lining; a sky type also has its lowest and highest y and may have its free distance; an island may have its smallest and largest
     * water depth and then the name of its fill block. A "bridge" has its most middles, and may have its longest length and its ground variation; its files
     * are the name with _a, _m and _b for the first end, the middle and the second end. Big files stay out of the pilot this way.
     * "rooms" has its fewest and most rooms, and may have "w" with its largest width, "h" with its largest height, "cave" and "surf" as an
     * underground type, "y" with its lowest and highest y joined by a -; a room named in config/pilot-without.txt is left out; its files are the name with _start and the
     * names of {@link #ROOMS}.
     */
    private static void registerBig(StructureRegistrationEvent event, String[] big) {
        StructureTypeSpec.Builder spec = StructureTypeSpec.builder().chance(Double.parseDouble(big[2]));
        String[] file = big[0].split("=");
        String[] biomes = file[0].split("!");
        String[] at = biomes[0].split("@");
        String from = "big/" + (file.length > 1 ? file[1] : at[0]);
        if (big[1].equals("bridge")) {
            spec.bridge(PieceFile.pack(id(from + "_a")), PieceFile.pack(id(from + "_m")), PieceFile.pack(id(from + "_b")), Integer.parseInt(big[3]))
                    .onMarker("loot", StructureAbstractionsPilotMod::fillLootChest);
            if (big.length > 4) {
                spec.bridgeLength(Integer.parseInt(big[4]));
            }
            if (big.length > 5) {
                spec.maxGroundVariation(Integer.parseInt(big[5]));
            }
        } else if (big[1].equals("rooms")) {
            rooms(spec, from, big);
            // One with k is compared with a type from a file, which has no code.
            if (!at[0].startsWith("k")) {
                spec.onMarker("loot", StructureAbstractionsPilotMod::fillLootChest);
            }
        } else {
            spec.packTemplate(id(from));
        }
        if (at[0].startsWith("d") || at[0].startsWith("w")) {
            spec.onMarker("loot", StructureAbstractionsPilotMod::fillLootChest);
        }
        for (String dimension : (at.length > 1 ? at[1] : "0").split("\\+")) {
            if (dimension.matches("-?\\d+")) {
                spec.allowDimensions(Integer.parseInt(dimension));
            } else if (!dimension.equals("any")) {
                spec.allowDimensionTypes(dimension);
            }
        }
        for (String biome : biomes.length > 1 ? biomes[1].split("\\+") : new String[0]) {
            if (biome.contains("/")) {
                spec.allowBiomes(new ResourceLocation(biome.replace('/', ':')));
            } else {
                spec.allowBiomeTypes(biome);
            }
        }
        if (big[1].equals("underground")) {
            spec.underground(big.length > 4 ? Integer.parseInt(big[3]) : 6, big.length > 4 ? Integer.parseInt(big[4]) : 60);
            for (int i = 5; i < big.length; i++) {
                if (big[i].startsWith("cave")) {
                    spec.cavePath(Integer.parseInt(big[i].substring(4)));
                } else if (big[i].startsWith("surf")) {
                    spec.surfacePath(Integer.parseInt(big[i].substring(4)));
                } else if (big[i].startsWith("size")) {
                    spec.waySize(Integer.parseInt(big[i].substring(4, 5)), Integer.parseInt(big[i].substring(6)));
                } else {
                    spec.wayLining(net.minecraft.block.Block.getBlockFromName(big[i]).getDefaultState());
                }
            }
        } else if (big[1].equals("cave")) {
            spec.caveFloor(big.length > 4 ? Integer.parseInt(big[3]) : 6, big.length > 4 ? Integer.parseInt(big[4]) : 60);
        } else if (big[1].equals("ceiling")) {
            spec.ceiling(Integer.parseInt(big[3]), Integer.parseInt(big[4]));
            if (big.length > 5) {
                spec.ceilingFreeDistance(Integer.parseInt(big[5]));
            }
        } else if (big[1].equals("slope")) {
            spec.softSlope();
            if (big.length > 3) {
                spec.maxGroundVariation(Integer.parseInt(big[3]));
            }
            if (big.length > 4) {
                spec.foundationDepth(Integer.parseInt(big[4]));
            }
            if (big.length > 5) {
                spec.spacing(Integer.parseInt(big[5]));
            }
        } else if (big[1].equals("ground") && big.length > 4) {
            spec.groundHeights(Integer.parseInt(big[3]), Integer.parseInt(big[4]));
        } else if (big[1].equals("sky")) {
            spec.sky(Integer.parseInt(big[3]), Integer.parseInt(big[4]));
            if (big.length > 5) {
                spec.skyFreeDistance(Integer.parseInt(big[5]));
            }
        } else if (big[1].equals("mountain")) {
            spec.mountainSide();
        } else if (big[1].equals("ship") || big[1].equals("coast")) {
            if (big[1].equals("ship")) {
                spec.ship();
            } else {
                spec.coast();
            }
            if (big.length > 3) {
                spec.waterDepth(Integer.parseInt(big[3]), StructureTypeSpec.ANY_WATER_DEPTH);
            }
        } else if (big[1].equals("island")) {
            spec.island();
            if (big.length > 4) {
                spec.waterDepth(Integer.parseInt(big[3]), Integer.parseInt(big[4]));
            }
            if (big.length > 5) {
                spec.islandFill(net.minecraft.block.Block.getBlockFromName(big[5]).getDefaultState());
            }
        }
        guards(spec, at[0]);
        String group = System.getProperty("structureabstractions.pilot.group", "");
        if (!group.isEmpty()) {
            spec.spacingGroup(group);
        }
        event.register(id("big_" + at[0]), spec.build());
    }

    /**
     * Test only: creatures given in code. {@code structureabstractions.pilot.guards=<type>/<place>=<creature>*<number>,...} with
     * "&lt;creature&gt;*&lt;number&gt;*&lt;total&gt;" for creatures that return, at most number at a time.
     */
    private static void guards(StructureTypeSpec.Builder spec, String type) {
        for (String guard : System.getProperty("structureabstractions.pilot.guards", "").split(",")) {
            String[] g = guard.split("=");
            if (g[0].startsWith(type + "/")) {
                String[] what = g[1].split("\\*");
                int number = Integer.parseInt(what[1]);
                CreatureSet.Builder set = what.length > 2 ? CreatureSet.returning(Integer.parseInt(what[2])).mostAlive(number).wait(1, 2) : CreatureSet.once();
                spec.creatures(g[0].substring(type.length() + 1), set.group(1, CreatureEntry.of(new ResourceLocation(what[0].replace('/', ':'))).count(number, number).data("{CustomName:\"code\"}")).build());
            }
        }
    }

    /** The rooms to choose from: name, weight, fewest and most times; -1 for no limit. */
    private static final String[] ROOMS = {"hall 4 0 -1", "cross 2 0 -1", "corner 3 0 -1", "tee 2 0 -1", "big 1 0 2", "stairs 1 0 2", "cell 2 0 -1", "treasure 1 1 1"};

    private static String without() {
        java.nio.file.Path file = java.nio.file.Paths.get("config", "pilot-without.txt");
        try {
            return java.nio.file.Files.exists(file) ? new String(java.nio.file.Files.readAllBytes(file), java.nio.charset.StandardCharsets.UTF_8).trim() : "";
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    private static void rooms(StructureTypeSpec.Builder spec, String from, String[] big) {
        RoomSet.Builder set = RoomSet.builder(PieceFile.pack(id(from + "_start"))).rooms(Integer.parseInt(big[3]), Integer.parseInt(big[4]));
        String without = without();
        int width = RoomSet.DEFAULT_WIDTH;
        int height = 0;
        int minY = 10;
        int maxY = 60;
        for (int i = 5; i < big.length; i++) {
            if (big[i].startsWith("cave")) {
                spec.cavePath(Integer.parseInt(big[i].substring(4)));
            } else if (big[i].startsWith("surf")) {
                spec.surfacePath(Integer.parseInt(big[i].substring(4)));
            } else if (big[i].startsWith("w")) {
                width = Integer.parseInt(big[i].substring(1));
            } else if (big[i].startsWith("h")) {
                height = Integer.parseInt(big[i].substring(1));
            } else {
                minY = Integer.parseInt(big[i].substring(1).split("-")[0]);
                maxY = Integer.parseInt(big[i].split("-")[1]);
            }
        }
        for (String room : ROOMS) {
            String[] r = room.split(" ");
            if (!r[0].equals(without)) {
                int most = Integer.parseInt(r[3]);
                set.room(PieceFile.pack(id(from + "_" + r[0])), Integer.parseInt(r[1]), Integer.parseInt(r[2]), most < 0 ? RoomSet.NO_LIMIT : most);
            }
        }
        spec.randomRooms(set.size(width, height).build()).underground(minY, maxY);
    }

    /** The crypt for test placements only, in the given range, in its built rotation and with no spacing. */
    private static StructureTypeSpec crypt(int minY, int maxY) {
        return StructureTypeSpec.builder().template(id("crypt")).allowDimensions(0).rotations(Rotation.NONE).chance(0).spacing(0)
                .underground(minY, maxY).onMarker("loot", StructureAbstractionsPilotMod::fillLootChest).build();
    }

    /** Stands in for another mod's command that has the alias sa and was registered before the library's. */
    @Mod.EventHandler
    public void serverAboutToStart(FMLServerAboutToStartEvent event) {
        ClashingGenerator.reset();
        if ("early".equals(SA_COMMAND)) {
            ((CommandHandler) event.getServer().getCommandManager()).registerCommand(new PilotCommand("pilotcmd", Collections.singletonList("sa")));
        }
    }

    /**
     * {@code /pilotgo <dimension> [x y z]}: moves the player who runs it to another dimension, at
     * the given position or at 0 100 0, without a portal; test runs use it to explore the Nether.
     */
    private static final class GoCommand extends CommandBase {
        @Override
        public String getName() {
            return "pilotgo";
        }

        @Override
        public String getUsage(ICommandSender sender) {
            return "/pilotgo <dimension> [x y z]";
        }

        @Override
        public void execute(MinecraftServer server, ICommandSender sender, String[] args) throws CommandException {
            if (args.length != 1 && args.length != 4) {
                throw new net.minecraft.command.WrongUsageException(getUsage(sender));
            }
            int dimension = parseInt(args[0]);
            double x = args.length == 4 ? parseDouble(args[1]) : 0.5;
            double y = args.length == 4 ? parseDouble(args[2]) : 100;
            double z = args.length == 4 ? parseDouble(args[3]) : 0.5;
            net.minecraft.entity.player.EntityPlayerMP player = getCommandSenderAsPlayer(sender);
            player.changeDimension(dimension, (world, entity, yaw) -> entity.setLocationAndAngles(x, y, z, yaw, entity.rotationPitch));
            sender.sendMessage(new TextComponentString("pilot moved the player to dimension " + dimension + " at " + x + " " + y + " " + z));
        }
    }

    /**
     * {@code /pilotplace <x> <y> <z> [block]}: puts a block (cobblestone by default) at a position,
     * as the player who runs it places one, with the game's own place event, so whatever watches
     * player placements sees it. It reaches any loaded position; test runs use it where a player
     * could not stand without the area around it being generated.
     */
    private static final class PlaceCommand extends CommandBase {
        @Override
        public String getName() {
            return "pilotplace";
        }

        @Override
        public String getUsage(ICommandSender sender) {
            return "/pilotplace <x> <y> <z> [block]";
        }

        @Override
        public void execute(MinecraftServer server, ICommandSender sender, String[] args) throws CommandException {
            if (args.length != 3 && args.length != 4) {
                throw new net.minecraft.command.WrongUsageException(getUsage(sender));
            }
            net.minecraft.entity.player.EntityPlayerMP player = getCommandSenderAsPlayer(sender);
            BlockPos at = parseBlockPos(sender, args, 0, false);
            World world = player.world;
            if (!world.isBlockLoaded(at)) {
                throw new CommandException("pilot: " + at + " is not loaded");
            }
            net.minecraft.block.Block block = args.length == 4 ? getBlockByText(sender, args[3]) : net.minecraft.init.Blocks.COBBLESTONE;
            net.minecraftforge.common.util.BlockSnapshot before = net.minecraftforge.common.util.BlockSnapshot.getBlockSnapshot(world, at);
            world.setBlockState(at, block.getDefaultState(), 3);
            net.minecraftforge.event.world.BlockEvent.PlaceEvent placed = net.minecraftforge.event.ForgeEventFactory.onPlayerBlockPlace(player, before,
                    net.minecraft.util.EnumFacing.UP, net.minecraft.util.EnumHand.MAIN_HAND);
            if (placed.isCanceled()) {
                before.restore(true, false);
                throw new CommandException("pilot: the place event at " + at + " was cancelled");
            }
            sender.sendMessage(new TextComponentString("pilot placed " + block.getRegistryName() + " at " + at.getX() + " " + at.getY() + " " + at.getZ()));
        }
    }

    /**
     * Counts the chunks of a box of chunk positions that exist (loaded, or saved in the world's
     * files) and that are loaded, without loading or generating any; for tests only.
     */
    private static final class GeneratedCommand extends CommandBase {
        @Override
        public String getName() {
            return "pilotgenerated";
        }

        @Override
        public String getUsage(ICommandSender sender) {
            return "/pilotgenerated <chunkX1> <chunkZ1> <chunkX2> <chunkZ2>";
        }

        @Override
        public void execute(MinecraftServer server, ICommandSender sender, String[] args) throws CommandException {
            if (args.length != 4) {
                throw new net.minecraft.command.WrongUsageException(getUsage(sender));
            }
            int x1 = parseInt(args[0]);
            int z1 = parseInt(args[1]);
            int x2 = parseInt(args[2]);
            int z2 = parseInt(args[3]);
            net.minecraft.world.gen.ChunkProviderServer provider = ((net.minecraft.world.WorldServer) sender.getEntityWorld()).getChunkProvider();
            int exist = 0;
            int loaded = 0;
            for (int cx = Math.min(x1, x2); cx <= Math.max(x1, x2); cx++) {
                for (int cz = Math.min(z1, z2); cz <= Math.max(z1, z2); cz++) {
                    if (provider.isChunkGeneratedAt(cx, cz)) {
                        exist++;
                    }
                    if (provider.getLoadedChunk(cx, cz) != null) {
                        loaded++;
                    }
                }
            }
            String text = "pilot generated in chunks " + x1 + "," + z1 + " to " + x2 + "," + z2 + ": " + exist + " exist, " + loaded + " loaded";
            sender.sendMessage(new TextComponentString(text));
            LOG.info(text);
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
        /** The first write that reached each side: west, down, north, east, up, south. */
        private final String[] edges = new String[6];
        /** When set: the box the external mod planned, as min x, y, z, max x, y, z. */
        @javax.annotation.Nullable
        private int[] planned;
        private int beyond;
        /** For writes outside the planned box: the method that made them, its count and farthest reach sideways and up or down. */
        private final java.util.Map<String, int[]> beyondBy = new java.util.TreeMap<>();
        /** Every written column, by x, its z values in order. */
        private final java.util.TreeMap<Integer, java.util.TreeSet<Integer>> columns = new java.util.TreeMap<>();

        @Override
        public void notifyBlockUpdate(World world, BlockPos pos, net.minecraft.block.state.IBlockState oldState,
                                      net.minecraft.block.state.IBlockState newState, int flags) {
            if (oldState == newState) {
                return;
            }
            count++;
            columns.computeIfAbsent(pos.getX(), k -> new java.util.TreeSet<>()).add(pos.getZ());
            String write = pos.getX() + "," + pos.getY() + "," + pos.getZ() + " " + newState.getBlock().getRegistryName();
            if (pos.getX() < minX) {
                edges[0] = write;
            }
            if (pos.getY() < minY) {
                edges[1] = write;
            }
            if (pos.getZ() < minZ) {
                edges[2] = write;
            }
            if (pos.getX() > maxX) {
                edges[3] = write;
            }
            if (pos.getY() > maxY) {
                edges[4] = write;
            }
            if (pos.getZ() > maxZ) {
                edges[5] = write;
            }
            if (planned != null) {
                int side = Math.max(Math.max(planned[0] - pos.getX(), pos.getX() - planned[3]), Math.max(planned[2] - pos.getZ(), pos.getZ() - planned[5]));
                int vertical = Math.max(planned[1] - pos.getY(), pos.getY() - planned[4]);
                if (side > 0 || vertical > 0) {
                    beyond++;
                    // The innermost method of the external mod that made the write, and the innermost game
                    // method that is not plain world or chunk code (such as a chunk's population).
                    String writer = "unknown";
                    String game = null;
                    for (StackTraceElement frame : new Throwable().getStackTrace()) {
                        String c = frame.getClassName();
                        String name = c.substring(c.lastIndexOf('.') + 1) + "." + frame.getMethodName() + ":" + frame.getLineNumber();
                        if (c.startsWith("com.mahghuuuls.") || c.startsWith("java.") || c.startsWith("jdk.") || c.startsWith("sun.")) {
                            continue;
                        }
                        if (c.startsWith("net.minecraft.") || c.startsWith("net.minecraftforge.")) {
                            String simple = c.substring(c.lastIndexOf('.') + 1);
                            if (game == null && !simple.equals("World") && !simple.equals("WorldServer") && !simple.equals("Chunk")) {
                                game = name;
                            }
                            continue;
                        }
                        writer = name;
                        break;
                    }
                    if (game != null) {
                        writer = writer + " via " + game;
                    }
                    if (writer.equals("unknown")) {
                        writer = "unknown (" + newState.getBlock().getRegistryName() + ")";
                    }
                    int[] w = beyondBy.computeIfAbsent(writer, k -> new int[3]);
                    w[0]++;
                    w[1] = Math.max(w[1], side);
                    w[2] = Math.max(w[2], vertical);
                }
            }
            minX = Math.min(minX, pos.getX());
            minY = Math.min(minY, pos.getY());
            minZ = Math.min(minZ, pos.getZ());
            maxX = Math.max(maxX, pos.getX());
            maxY = Math.max(maxY, pos.getY());
            maxZ = Math.max(maxZ, pos.getZ());
        }

        /** The writes outside the planned box and the methods that made them. */
        String beyond() {
            if (planned == null) {
                return "";
            }
            StringBuilder b = new StringBuilder("; planned box [" + planned[0] + "," + planned[1] + "," + planned[2] + " -> "
                    + planned[3] + "," + planned[4] + "," + planned[5] + "]; writes beyond it " + beyond);
            for (java.util.Map.Entry<String, int[]> e : beyondBy.entrySet()) {
                b.append("; ").append(e.getKey()).append(" ").append(e.getValue()[0]).append(" writes, sideways up to ")
                        .append(e.getValue()[1]).append(", up or down up to ").append(e.getValue()[2]);
            }
            return b.toString();
        }

        /** The first write that reached each side of the box, for finding what wrote there. */
        String edges() {
            return count == 0 ? "" : "; edge writes west " + edges[0] + ", down " + edges[1] + ", north " + edges[2]
                    + ", east " + edges[3] + ", up " + edges[4] + ", south " + edges[5];
        }

        String describe() {
            return count == 0 ? "writes 0" : "writes " + count + " within [" + minX + "," + minY + "," + minZ + " -> " + maxX + "," + maxY + "," + maxZ + "]";
        }

        /** The written columns, as {@code x:z1-z2,z3;...}: for each x, its runs of z. */
        String columns() {
            StringBuilder b = new StringBuilder();
            for (java.util.Map.Entry<Integer, java.util.TreeSet<Integer>> e : columns.entrySet()) {
                if (b.length() > 0) {
                    b.append(';');
                }
                b.append(e.getKey()).append(':');
                Integer start = null;
                Integer last = null;
                boolean first = true;
                for (int z : e.getValue()) {
                    if (start != null && z == last + 1) {
                        last = z;
                        continue;
                    }
                    if (start != null) {
                        b.append(first ? "" : ",").append(start.equals(last) ? "" + start : start + "-" + last);
                        first = false;
                    }
                    start = z;
                    last = z;
                }
                b.append(first ? "" : ",").append(start.equals(last) ? "" + start : start + "-" + last);
            }
            return b.toString();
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

    /**
     * Plans one Dungeons2 dungeon at a site through Dungeons2's own planner and, when it plans
     * one, builds it at once; for adapter tests only. It first loads the 15 by 15 chunks around
     * the site's chunk, so the 13 by 13 inside them get their terrain populated, and ticks those
     * once, as the game ticks chunks near a player: only then does the game count them as
     * populated. The world reports a block change to listeners only in a populated chunk,
     * Dungeons2 plans only where its chunks count as populated, and it plans within 48 blocks of
     * the site (plus the walls and the entrance doorway), so every write lies well inside them.
     */
    private static final class DungeonsFixtureCommand extends CommandBase {
        private static final int LOAD_RADIUS = 7;
        private static final int COUNT_RADIUS = LOAD_RADIUS - 1;

        @Override
        public String getName() {
            return "pilotdungeons2";
        }

        @Override
        public String getUsage(ICommandSender sender) {
            return "/pilotdungeons2 <x> <z>";
        }

        @Override
        public void execute(MinecraftServer server, ICommandSender sender, String[] args) throws CommandException {
            if (args.length < 2) {
                throw new CommandException(getUsage(sender));
            }
            World world = sender.getEntityWorld();
            int x = parseInt(args[0]);
            int z = parseInt(args[1]);
            int cx = x >> 4;
            int cz = z >> 4;
            int[] counts = loadAndTick(world, cx, cz, LOAD_RADIUS, COUNT_RADIUS);
            int populated = counts[0];
            int total = counts[1];
            boolean planned;
            WriteRecorder writes = new WriteRecorder();
            world.addEventListener(writes);
            try {
                Class<?> job = Class.forName("com.someguyssoftware.dungeons2.generator.DungeonGenerationJob");
                Class<?> coords = Class.forName("com.someguyssoftware.gottschcore.positional.ICoords");
                Object site = Class.forName("com.someguyssoftware.gottschcore.positional.Coords")
                        .getConstructor(int.class, int.class, int.class).newInstance(x, 64, z);
                Object plan = job.getMethod("plan", World.class, coords).invoke(null, world, site);
                planned = plan != null;
                if (planned) {
                    writes.planned = plannedBox(job, plan);
                    job.getMethod("finish").invoke(plan);
                    job.getMethod("complete").invoke(plan);
                }
            } catch (java.lang.reflect.InvocationTargetException e) {
                throw new CommandException("pilot dungeons2 failed: " + e.getCause());
            } catch (ReflectiveOperationException e) {
                throw new CommandException("pilot dungeons2 failed: " + e);
            } finally {
                world.removeEventListener(writes);
            }
            sender.sendMessage(new TextComponentString("pilot dungeons2 at " + x + " " + z + ": planned " + planned + "; " + writes.describe()
                    + "; chunks populated " + populated + "/" + total + " in [" + (cx - COUNT_RADIUS) * 16 + "," + (cz - COUNT_RADIUS) * 16
                    + " -> " + ((cx + COUNT_RADIUS + 1) * 16 - 1) + "," + ((cz + COUNT_RADIUS + 1) * 16 - 1) + "]" + writes.edges() + writes.beyond()));
        }

        /** The box of the plan's rooms and its entrance room, read from the job by reflection. */
        private static int[] plannedBox(Class<?> job, Object plan) throws ReflectiveOperationException {
            java.lang.reflect.Field field = job.getDeclaredField("dungeon");
            field.setAccessible(true);
            Object dungeon = field.get(plan);
            Object entrance = dungeon.getClass().getMethod("getEntrance").invoke(dungeon);
            String[] names = {"getMinX", "getMinY", "getMinZ", "getMaxX", "getMaxY", "getMaxZ"};
            int[] box = new int[6];
            for (int i = 0; i < 6; i++) {
                int room = ((Number) entrance.getClass().getMethod(names[i]).invoke(entrance)).intValue();
                int rooms = ((Number) dungeon.getClass().getMethod(names[i]).invoke(dungeon)).intValue();
                box[i] = i < 3 ? Math.min(room, rooms) : Math.max(room, rooms);
            }
            return box;
        }
    }

    /**
     * Loads the chunks within the load radius of a chunk, so those within one chunk less get
     * their terrain populated, and ticks those once, as the game ticks chunks near a player: only
     * then does the game count them as populated. Returns how many of them count as populated,
     * and how many there are.
     */
    private static int[] loadAndTick(World world, int cx, int cz, int loadRadius, int countRadius) {
        if (Boolean.getBoolean("structureabstractions.pilot.noload")) {
            // Test-only: the mod's own generation runs on the chunks as they are, loading only what it reads itself.
            return new int[] {0, 0};
        }
        for (int dx = -loadRadius; dx <= loadRadius; dx++) {
            for (int dz = -loadRadius; dz <= loadRadius; dz++) {
                world.getChunk(cx + dx, cz + dz);
            }
        }
        int populated = 0;
        int total = 0;
        for (int dx = -countRadius; dx <= countRadius; dx++) {
            for (int dz = -countRadius; dz <= countRadius; dz++) {
                net.minecraft.world.chunk.Chunk chunk = world.getChunkProvider().getLoadedChunk(cx + dx, cz + dz);
                total++;
                if (chunk != null) {
                    chunk.onTick(false);
                }
                if (chunk != null && chunk.isPopulated()) {
                    populated++;
                }
            }
        }
        return new int[] {populated, total};
    }

    /**
     * Places one Ancient Warfare 2 structure through Ancient Warfare 2's own placement attempt
     * (its height, its own checks, its validation) and, when it is placed, builds every queued
     * Ancient Warfare 2 structure at once; for adapter tests only. Loads and ticks the 15 by 15
     * chunks around the spot first, as the Dungeons2 command does.
     */
    private static final class AncientWarfareFixtureCommand extends CommandBase {
        private static final int LOAD_RADIUS = 7;
        private static final int COUNT_RADIUS = LOAD_RADIUS - 1;

        @Override
        public String getName() {
            return "pilotaw2";
        }

        @Override
        public String getUsage(ICommandSender sender) {
            return "/pilotaw2 <template> <x> <z> [north|east|south|west]";
        }

        @Override
        public void execute(MinecraftServer server, ICommandSender sender, String[] args) throws CommandException {
            if (args.length < 3) {
                throw new CommandException(getUsage(sender));
            }
            World world = sender.getEntityWorld();
            String name = args[0];
            int x = parseInt(args[1]);
            int z = parseInt(args[2]);
            net.minecraft.util.EnumFacing face = net.minecraft.util.EnumFacing.byName(args.length > 3 ? args[3] : "north");
            if (face == null || face.getAxis() == net.minecraft.util.EnumFacing.Axis.Y) {
                throw new CommandException(getUsage(sender));
            }
            int[] counts = loadAndTick(world, x >> 4, z >> 4, LOAD_RADIUS, COUNT_RADIUS);
            boolean generated;
            // Reported as false when nothing was placed: then there was nothing to build.
            boolean emptied = false;
            int y;
            WriteRecorder writes = new WriteRecorder();
            try {
                String root = "net.shadowmage.ancientwarfare.structure.";
                Class<?> generatorClass = Class.forName(root + "worldgen.WorldStructureGenerator");
                Class<?> templateClass = Class.forName(root + "template.StructureTemplate");
                Class<?> mapClass = Class.forName(root + "gamedata.StructureMap");
                Class<?> bbClass = Class.forName(root + "template.build.StructureBB");
                java.util.Optional<?> found = (java.util.Optional<?>) Class.forName(root + "template.StructureTemplateManager")
                        .getMethod("getTemplate", String.class).invoke(null, name);
                if (!found.isPresent()) {
                    throw new CommandException("pilot aw2: no template " + name);
                }
                Object template = found.get();
                Object generator = generatorClass.getField("INSTANCE").get(null);
                y = (Integer) generatorClass.getMethod("getTargetY", World.class, int.class, int.class, boolean.class).invoke(null, world, x, z, false) + 1;
                // Where Ancient Warfare 2 will put it: its own height adjustment, as in its placement attempt.
                Object size = templateClass.getMethod("getSize").invoke(template);
                Object offset = templateClass.getMethod("getOffset").invoke(template);
                Object bb = bbClass.getConstructor(BlockPos.class, net.minecraft.util.EnumFacing.class, net.minecraft.util.math.Vec3i.class,
                        net.minecraft.util.math.Vec3i.class).newInstance(new BlockPos(x, y, z), face, size, offset);
                Object validator = templateClass.getMethod("getValidationSettings").invoke(template);
                int adjusted = (Integer) validator.getClass().getMethod("getAdjustedSpawnY", World.class, int.class, int.class, int.class,
                        net.minecraft.util.EnumFacing.class, templateClass, bbClass).invoke(validator, world, x, y, z, face, template, bb);
                BlockPos min = (BlockPos) bbClass.getField("min").get(bb);
                BlockPos max = (BlockPos) bbClass.getField("max").get(bb);
                writes.planned = new int[] {min.getX(), min.getY() + adjusted - y, min.getZ(), max.getX(), max.getY() + adjusted - y, max.getZ()};
                Object map = Class.forName("net.shadowmage.ancientwarfare.core.gamedata.AWGameData").getField("INSTANCE").get(null).getClass()
                        .getMethod("getPerWorldData", World.class, Class.class)
                        .invoke(Class.forName("net.shadowmage.ancientwarfare.core.gamedata.AWGameData").getField("INSTANCE").get(null), world, mapClass);
                java.lang.reflect.Method attempt = generatorClass.getDeclaredMethod("attemptStructureGenerationAt", World.class, BlockPos.class,
                        net.minecraft.util.EnumFacing.class, templateClass, mapClass);
                attempt.setAccessible(true);
                world.addEventListener(writes);
                try {
                    generated = (Boolean) attempt.invoke(generator, world, new BlockPos(x, y, z), face, template, map);
                    if (generated) {
                        emptied = buildQueuedAncientWarfare();
                    }
                } finally {
                    world.removeEventListener(writes);
                }
                y = adjusted;
            } catch (java.lang.reflect.InvocationTargetException e) {
                throw new CommandException("pilot aw2 failed: " + e.getCause());
            } catch (ReflectiveOperationException | ClassCastException e) {
                throw new CommandException("pilot aw2 failed: " + e);
            }
            int cx = x >> 4;
            int cz = z >> 4;
            sender.sendMessage(new TextComponentString("pilot aw2 " + name + " at " + x + " " + y + " " + z + ": generated " + generated + "; "
                    + writes.describe() + "; chunks populated " + counts[0] + "/" + counts[1] + " in [" + (cx - COUNT_RADIUS) * 16 + ","
                    + (cz - COUNT_RADIUS) * 16 + " -> " + ((cx + COUNT_RADIUS + 1) * 16 - 1) + "," + ((cz + COUNT_RADIUS + 1) * 16 - 1) + "]"
                    + writes.edges() + writes.beyond() + "; queues emptied " + emptied));
        }
    }

    /**
     * Runs Ancient Warfare 2's build step, which it otherwise runs on later server ticks, until
     * both of its structure queues are empty. Returns whether they emptied within 200 steps.
     */
    private static boolean buildQueuedAncientWarfare() throws ReflectiveOperationException {
        Object handler = Class.forName("net.shadowmage.ancientwarfare.structure.worldgen.WorldGenTickHandler").getField("INSTANCE").get(null);
        java.lang.reflect.Method build = handler.getClass().getDeclaredMethod("genStructures");
        java.lang.reflect.Field queued = handler.getClass().getDeclaredField("structuresToGen");
        java.lang.reflect.Field fresh = handler.getClass().getDeclaredField("newStructureGenTickets");
        build.setAccessible(true);
        queued.setAccessible(true);
        fresh.setAccessible(true);
        for (int i = 0; i < 200; i++) {
            build.invoke(handler);
            if (((java.util.List<?>) queued.get(handler)).isEmpty() && ((java.util.List<?>) fresh.get(handler)).isEmpty()) {
                return true;
            }
        }
        return false;
    }

    /**
     * Lets Castle Dungeons lay out and build a castle in the chunk of a spot, through its own
     * generator (its random spot, size, theme and ground checks); for adapter tests only. Castle
     * Dungeons builds in one chunk of each section, picked from the world seed, so the command
     * passes a seed value that picks this chunk, and for the call it sets the generator to
     * the reference modpack's configuration (the test runtimes turn natural castles off in theirs). Loads and
     * ticks the 15 by 15 chunks around the chunk first, as the Dungeons2 command does.
     */
    private static final class CastleFixtureCommand extends CommandBase {
        private static final int LOAD_RADIUS = 7;
        private static final int COUNT_RADIUS = LOAD_RADIUS - 1;
        /** The reference modpack's {@code config/castle_dungeons/config.cfg}, in the order of {@code Generator.setConfig}. */
        private static final int[] TESTPACK = {128, 16, 16, 15, 8, 6};
        private static final String[] FIELDS = {"MAX_Y", "MIN_Y", "MAX_FOUNDATION_THICKNESS", "SECTION_SIZE", "MAX_CASTLE_SIZE", "MIN_CASTLE_SIZE"};

        @Override
        public String getName() {
            return "pilotcastle";
        }

        @Override
        public String getUsage(ICommandSender sender) {
            return "/pilotcastle <x> <z> [x1 y1 z1 x2 y2 z2]";
        }

        @Override
        public void execute(MinecraftServer server, ICommandSender sender, String[] args) throws CommandException {
            if (args.length < 2) {
                throw new CommandException(getUsage(sender));
            }
            World world = sender.getEntityWorld();
            int cx = parseInt(args[0]) >> 4;
            int cz = parseInt(args[1]) >> 4;
            int[] counts = loadAndTick(world, cx, cz, LOAD_RADIUS, COUNT_RADIUS);
            WriteRecorder writes = new WriteRecorder();
            if (args.length >= 8) {
                // A box to trace writes beyond, for a probe: the writer of each write outside it is reported.
                writes.planned = new int[6];
                for (int i = 0; i < 6; i++) {
                    writes.planned[i] = parseInt(args[2 + i]);
                }
            }
            long seed;
            try {
                Object mod = Loader.instance().getIndexedModList().get("castle_dungeons").getMod();
                java.lang.reflect.Field field = mod.getClass().getDeclaredField("generator");
                field.setAccessible(true);
                Object generator = field.get(mod);
                Class<?> base = Class.forName("net.puffish.castle.builder.Generator");
                int[] saved = new int[FIELDS.length];
                for (int i = 0; i < FIELDS.length; i++) {
                    java.lang.reflect.Field f = base.getDeclaredField(FIELDS[i]);
                    f.setAccessible(true);
                    saved[i] = f.getInt(generator);
                }
                java.lang.reflect.Method configure = base.getMethod("setConfig", int.class, int.class, int.class, int.class, int.class, int.class);
                java.lang.reflect.Method check = base.getDeclaredMethod("checkChunk", long.class, int.class, int.class);
                check.setAccessible(true);
                configure.invoke(generator, TESTPACK[0], TESTPACK[1], TESTPACK[2], TESTPACK[3], TESTPACK[4], TESTPACK[5]);
                try {
                    seed = 0;
                    while (!(Boolean) check.invoke(generator, seed, cx, cz)) {
                        seed++;
                    }
                    java.util.Random random = new java.util.Random(cx * 341873128712L + cz * 132897987541L);
                    Class<?> editorType = Class.forName("net.puffish.castle.builder.WorldEditor");
                    Object editor = Class.forName("net.puffish.castle.ForgeWorldEditor")
                            .getConstructor(mod.getClass(), World.class, java.util.Random.class).newInstance(mod, world, random);
                    java.lang.reflect.Method generate = base.getMethod("generate", java.util.Random.class, int.class, int.class, long.class, editorType);
                    world.addEventListener(writes);
                    try {
                        generate.invoke(generator, random, cx, cz, seed, editor);
                    } finally {
                        world.removeEventListener(writes);
                    }
                } finally {
                    configure.invoke(generator, saved[0], saved[1], saved[2], saved[3], saved[4], saved[5]);
                }
            } catch (java.lang.reflect.InvocationTargetException e) {
                throw new CommandException("pilot castle failed: " + e.getCause());
            } catch (ReflectiveOperationException e) {
                throw new CommandException("pilot castle failed: " + e);
            }
            sender.sendMessage(new TextComponentString("pilot castle at chunk " + cx + " " + cz + ": seed value " + seed + "; " + writes.describe()
                    + "; chunks populated " + counts[0] + "/" + counts[1] + " in [" + (cx - COUNT_RADIUS) * 16 + "," + (cz - COUNT_RADIUS) * 16
                    + " -> " + ((cx + COUNT_RADIUS + 1) * 16 - 1) + "," + ((cz + COUNT_RADIUS + 1) * 16 - 1) + "]" + writes.edges() + writes.beyond()));
        }
    }

    /**
     * Every block state of a square of loaded chunks, saved so a later comparison finds what changed
     * in between, however it was written: Chocolate Quest Repoured writes most blocks straight into
     * chunk storage, which a world listener does not see.
     */
    private static final class Snapshot {
        private final int cx;
        private final int cz;
        private final int radius;
        private final char[][] states;

        Snapshot(World world, int cx, int cz, int radius) {
            this.cx = cx;
            this.cz = cz;
            this.radius = radius;
            int side = radius * 2 + 1;
            states = new char[side * side][];
            for (int dx = -radius; dx <= radius; dx++) {
                for (int dz = -radius; dz <= radius; dz++) {
                    net.minecraft.world.chunk.Chunk chunk = world.getChunkProvider().getLoadedChunk(cx + dx, cz + dz);
                    if (chunk == null) {
                        continue;
                    }
                    char[] column = new char[16 * 256 * 16];
                    for (int i = 0; i < column.length; i++) {
                        column[i] = (char) net.minecraft.block.Block.getStateId(chunk.getBlockState(i & 15, i >> 8, (i >> 4) & 15));
                    }
                    states[(dx + radius) * side + dz + radius] = column;
                }
            }
        }

        /**
         * Reports every block that differs now to the recorder, as a write of its new state; within
         * one command every change comes from the build. Changes outside the box, when one is given,
         * are also listed (the first 30) with their old and new states.
         */
        void compareInto(World world, WriteRecorder writes, @javax.annotation.Nullable int[] box, StringBuilder outside) {
            int listed = 0;
            int side = radius * 2 + 1;
            for (int dx = -radius; dx <= radius; dx++) {
                for (int dz = -radius; dz <= radius; dz++) {
                    char[] column = states[(dx + radius) * side + dz + radius];
                    net.minecraft.world.chunk.Chunk chunk = world.getChunkProvider().getLoadedChunk(cx + dx, cz + dz);
                    if (column == null || chunk == null) {
                        continue;
                    }
                    for (int i = 0; i < column.length; i++) {
                        int x = i & 15;
                        int y = i >> 8;
                        int z = (i >> 4) & 15;
                        net.minecraft.block.state.IBlockState now = chunk.getBlockState(x, y, z);
                        int id = net.minecraft.block.Block.getStateId(now);
                        if (id != column[i]) {
                            net.minecraft.block.state.IBlockState old = net.minecraft.block.Block.getStateById(column[i]);
                            BlockPos pos = new BlockPos(((cx + dx) << 4) + x, y, ((cz + dz) << 4) + z);
                            writes.notifyBlockUpdate(world, pos, old, now, 3);
                            if (box != null && (pos.getX() < box[0] || pos.getY() < box[1] || pos.getZ() < box[2]
                                    || pos.getX() > box[3] || pos.getY() > box[4] || pos.getZ() > box[5])) {
                                if (listed++ < 30) {
                                    outside.append("; ").append(pos.getX()).append(',').append(pos.getY()).append(',').append(pos.getZ()).append(' ')
                                            .append(old).append(" -> ").append(now);
                                }
                            }
                        }
                    }
                }
            }
            if (box != null) {
                outside.insert(0, "; outside [" + box[0] + "," + box[1] + "," + box[2] + " -> " + box[3] + "," + box[4] + "," + box[5] + "]: " + listed);
            }
        }
    }

    /**
     * Lets Chocolate Quest Repoured build one of its dungeons at a spot, through the dungeon's own
     * generation (its height choice and its plan), for adapter tests only; {@code /pilotcqr list}
     * names the dungeons it has loaded. The test runtimes turn its threaded preparation off, so the
     * dungeon is built within the command. Loads and ticks the 25 by 25 chunks around the spot,
     * saves the 23 by 23 in the middle, and reports what changed there; with a box after the spot,
     * it also lists the changes outside the box.
     */
    private static final class ChocolateQuestFixtureCommand extends CommandBase {
        private static final int LOAD_RADIUS = 12;
        private static final int COUNT_RADIUS = LOAD_RADIUS - 1;

        @Override
        public String getName() {
            return "pilotcqr";
        }

        @Override
        public String getUsage(ICommandSender sender) {
            return "/pilotcqr <dungeon> <x> <z> [x1 y1 z1 x2 y2 z2] | /pilotcqr list";
        }

        @Override
        public void execute(MinecraftServer server, ICommandSender sender, String[] args) throws CommandException {
            try {
                Class<?> registryType = Class.forName("team.cqr.cqrepoured.world.structure.generation.DungeonRegistry");
                Object registry = registryType.getMethod("getInstance").invoke(null);
                if (args.length == 1 && "list".equals(args[0])) {
                    StringBuilder names = new StringBuilder("pilot cqr dungeons:");
                    for (Object d : (java.util.Collection<?>) registryType.getMethod("getDungeons").invoke(registry)) {
                        names.append(' ').append(d);
                    }
                    sender.sendMessage(new TextComponentString(names.toString()));
                    return;
                }
                if (args.length < 3) {
                    throw new CommandException(getUsage(sender));
                }
                World world = sender.getEntityWorld();
                String name = args[0];
                int x = parseInt(args[1]);
                int z = parseInt(args[2]);
                Object dungeon = registryType.getMethod("getDungeon", String.class).invoke(registry, name);
                if (dungeon == null) {
                    throw new CommandException("pilot cqr: no dungeon named " + name);
                }
                int cx = x >> 4;
                int cz = z >> 4;
                int[] counts = loadAndTick(world, cx, cz, LOAD_RADIUS, COUNT_RADIUS);
                Class<?> spawnType = Class.forName("team.cqr.cqrepoured.world.structure.generation.DungeonDataManager$DungeonSpawnType");
                Object generation = spawnType.getField("DUNGEON_GENERATION").get(null);
                java.lang.reflect.Method generate = dungeon.getClass().getMethod("generate", World.class, int.class, int.class, java.util.Random.class, spawnType);
                Snapshot before = new Snapshot(world, cx, cz, COUNT_RADIUS);
                generate.invoke(dungeon, world, x, z, new java.util.Random(x * 341873128712L + z * 132897987541L), generation);
                WriteRecorder writes = new WriteRecorder();
                int[] box = null;
                if (args.length >= 9) {
                    box = new int[6];
                    for (int i = 0; i < 6; i++) {
                        box[i] = parseInt(args[3 + i]);
                    }
                }
                StringBuilder outside = new StringBuilder();
                before.compareInto(world, writes, box, outside);
                sender.sendMessage(new TextComponentString("pilot cqr " + name + " at " + x + " " + z + ": " + writes.describe()
                        + "; chunks populated " + counts[0] + "/" + counts[1] + " in [" + (cx - COUNT_RADIUS) * 16 + "," + (cz - COUNT_RADIUS) * 16
                        + " -> " + ((cx + COUNT_RADIUS + 1) * 16 - 1) + "," + ((cz + COUNT_RADIUS + 1) * 16 - 1) + "]" + writes.edges() + outside));
            } catch (java.lang.reflect.InvocationTargetException e) {
                throw new CommandException("pilot cqr failed: " + e.getCause());
            } catch (ReflectiveOperationException e) {
                throw new CommandException("pilot cqr failed: " + e);
            }
        }
    }

    /**
     * Lets Doomlike Dungeons plan and build the dungeon centered in the chunk of a spot, through its
     * own builder (its plan from the world seed, that chunk and the theme it picks for the biome), every part
     * at once; for adapter tests only. Loads and ticks the 23 by 23 chunks around the chunk first,
     * so the 21 by 21 in the middle count as populated, and reports the writes the world listener
     * saw.
     */
    private static final class DoomlikeFixtureCommand extends CommandBase {
        private static final int LOAD_RADIUS = 11;
        private static final int COUNT_RADIUS = LOAD_RADIUS - 1;

        @Override
        public String getName() {
            return "pilotdld";
        }

        @Override
        public String getUsage(ICommandSender sender) {
            return "/pilotdld <x> <z>";
        }

        @Override
        public void execute(MinecraftServer server, ICommandSender sender, String[] args) throws CommandException {
            if (args.length < 2) {
                throw new CommandException(getUsage(sender));
            }
            World world = sender.getEntityWorld();
            int cx = parseInt(args[0]) >> 4;
            int cz = parseInt(args[1]) >> 4;
            int[] counts = loadAndTick(world, cx, cz, LOAD_RADIUS, COUNT_RADIUS);
            WriteRecorder writes = new WriteRecorder();
            world.addEventListener(writes);
            try {
                Class.forName("jaredbgreat.dldungeons.builder.Builder").getMethod("placeDungeon", int.class, int.class, World.class)
                        .invoke(null, cx, cz, world);
            } catch (java.lang.reflect.InvocationTargetException e) {
                throw new CommandException("pilot dld failed: " + e.getCause());
            } catch (ReflectiveOperationException e) {
                throw new CommandException("pilot dld failed: " + e);
            } finally {
                world.removeEventListener(writes);
            }
            sender.sendMessage(new TextComponentString("pilot dld at chunk " + cx + " " + cz + ": " + writes.describe()
                    + "; chunks populated " + counts[0] + "/" + counts[1] + " in [" + (cx - COUNT_RADIUS) * 16 + "," + (cz - COUNT_RADIUS) * 16
                    + " -> " + ((cx + COUNT_RADIUS + 1) * 16 - 1) + "," + ((cz + COUNT_RADIUS + 1) * 16 - 1) + "]" + writes.edges()));
        }
    }

    /**
     * Lets Doomlike Dungeons build one chunk's part of the dungeon centered in the chunk of a spot,
     * through the path its world generation takes (its cached plan, made again after a restart);
     * for adapter tests only. Loads and ticks the 7 by 7 chunks around the part's chunk first and
     * reports the writes the world listener saw.
     */
    private static final class DoomlikePartCommand extends CommandBase {
        @Override
        public String getName() {
            return "pilotdldpart";
        }

        @Override
        public String getUsage(ICommandSender sender) {
            return "/pilotdldpart <x> <z> <part x> <part z>";
        }

        @Override
        public void execute(MinecraftServer server, ICommandSender sender, String[] args) throws CommandException {
            if (args.length < 4) {
                throw new CommandException(getUsage(sender));
            }
            World world = sender.getEntityWorld();
            int cx = parseInt(args[0]) >> 4;
            int cz = parseInt(args[1]) >> 4;
            int px = parseInt(args[2]) >> 4;
            int pz = parseInt(args[3]) >> 4;
            int[] counts = loadAndTick(world, px, pz, 3, 2);
            WriteRecorder writes = new WriteRecorder();
            world.addEventListener(writes);
            try {
                Class<?> coords = Class.forName("jaredbgreat.dldungeons.util.cache.Coords");
                Object center = coords.getConstructor(int.class, int.class, int.class).newInstance(cx, cz, world.provider.getDimension());
                Class.forName("jaredbgreat.dldungeons.builder.Builder").getMethod("buildDungeonChunk", int.class, int.class, coords, World.class)
                        .invoke(null, px, pz, center, world);
            } catch (java.lang.reflect.InvocationTargetException e) {
                throw new CommandException("pilot dld part failed: " + e.getCause());
            } catch (ReflectiveOperationException e) {
                throw new CommandException("pilot dld part failed: " + e);
            } finally {
                world.removeEventListener(writes);
            }
            sender.sendMessage(new TextComponentString("pilot dld part of chunk " + cx + " " + cz + " in chunk " + px + " " + pz + ": "
                    + writes.describe() + "; chunks populated " + counts[0] + "/" + counts[1]));
        }
    }

    /**
     * Lets Ancient Warfare 2 look for a town around a spot through its own town attempt (its area
     * search, its template choice) and, when it places one, builds it and every queued part at
     * once; for adapter tests only. Towns are large, so it loads and ticks the 29 by 29 chunks
     * around the spot first.
     */
    private static final class AncientWarfareTownCommand extends CommandBase {
        private static final int LOAD_RADIUS = 14;
        private static final int COUNT_RADIUS = LOAD_RADIUS - 1;

        @Override
        public String getName() {
            return "pilotaw2town";
        }

        @Override
        public String getUsage(ICommandSender sender) {
            return "/pilotaw2town <x> <z>";
        }

        @Override
        public void execute(MinecraftServer server, ICommandSender sender, String[] args) throws CommandException {
            if (args.length < 2) {
                throw new CommandException(getUsage(sender));
            }
            World world = sender.getEntityWorld();
            int x = parseInt(args[0]);
            int z = parseInt(args[1]);
            int cx = x >> 4;
            int cz = z >> 4;
            int[] counts = loadAndTick(world, cx, cz, LOAD_RADIUS, COUNT_RADIUS);
            WriteRecorder writes = new WriteRecorder();
            boolean emptied;
            world.addEventListener(writes);
            try {
                Object towns = Class.forName("net.shadowmage.ancientwarfare.structure.town.WorldTownGenerator").getField("INSTANCE").get(null);
                towns.getClass().getMethod("attemptGeneration", World.class, int.class, int.class).invoke(towns, world, x, z);
                emptied = buildQueuedAncientWarfare();
            } catch (java.lang.reflect.InvocationTargetException e) {
                throw new CommandException("pilot aw2town failed: " + e.getCause());
            } catch (ReflectiveOperationException | ClassCastException e) {
                throw new CommandException("pilot aw2town failed: " + e);
            } finally {
                world.removeEventListener(writes);
            }
            sender.sendMessage(new TextComponentString("pilot aw2town at " + x + " " + z + ": " + writes.describe() + "; chunks populated "
                    + counts[0] + "/" + counts[1] + " in [" + (cx - COUNT_RADIUS) * 16 + "," + (cz - COUNT_RADIUS) * 16 + " -> "
                    + ((cx + COUNT_RADIUS + 1) * 16 - 1) + "," + ((cz + COUNT_RADIUS + 1) * 16 - 1) + "]" + writes.edges() + "; queues emptied " + emptied));
        }
    }

    /**
     * Adds a site to Dungeons2's own queue, as its world generator does when a chunk is
     * populated; Dungeons2 then plans it on a later tick, near a player, by itself. For adapter
     * tests that need a library placement in place before Dungeons2 plans.
     */
    private static final class DungeonsQueueCommand extends CommandBase {
        @Override
        public String getName() {
            return "pilotdungeons2queue";
        }

        @Override
        public String getUsage(ICommandSender sender) {
            return "/pilotdungeons2queue <x> <z>";
        }

        @Override
        public void execute(MinecraftServer server, ICommandSender sender, String[] args) throws CommandException {
            if (args.length < 2) {
                throw new CommandException(getUsage(sender));
            }
            int x = parseInt(args[0]);
            int z = parseInt(args[1]);
            try {
                Class<?> coords = Class.forName("com.someguyssoftware.gottschcore.positional.ICoords");
                Object site = Class.forName("com.someguyssoftware.gottschcore.positional.Coords")
                        .getConstructor(int.class, int.class, int.class).newInstance(x, 64, z);
                Class.forName("com.someguyssoftware.dungeons2.worldgen.DungeonGenQueue").getMethod("add", coords).invoke(null, site);
            } catch (ReflectiveOperationException e) {
                throw new CommandException("pilot dungeons2 queue failed: " + e);
            }
            sender.sendMessage(new TextComponentString("pilot dungeons2 queued site " + x + " 64 " + z));
        }
    }

    /**
     * Lets Recurrent Complex generate one of its structures centered on a spot, the way its natural
     * generation does (suggested first, then built one population cell at a time; the cells
     * around are populated first, so it completes them at once); for adapter tests only. With
     * {@code first} it builds it the way its own command does: all at once, without suggesting it.
     * Called by reflection. Replies with the result, the structure's box, the writes the world
     * listener saw, and, in a second line, every written column.
     */
    private static final class RecurrentComplexFixtureCommand extends CommandBase {
        private static final int LOAD_RADIUS = 7;
        private static final int COUNT_RADIUS = LOAD_RADIUS - 1;
        private static final String RC = "ivorius.reccomplex.world.gen.feature.";

        @Override
        public String getName() {
            return "pilotrc";
        }

        @Override
        public String getUsage(ICommandSender sender) {
            return "/pilotrc <structure> <x> <z> [first]";
        }

        @Override
        public void execute(MinecraftServer server, ICommandSender sender, String[] args) throws CommandException {
            if (args.length < 3) {
                throw new CommandException(getUsage(sender));
            }
            String name = args[0];
            int x = parseInt(args[1]);
            int z = parseInt(args[2]);
            boolean suggest = !(args.length > 3 && "first".equals(args[3]));
            World world = sender.getEntityWorld();
            // The population cell that holds the spot: a chunk shifted by 8, as Recurrent Complex's own.
            int cx = (x - 8) >> 4;
            int cz = (z - 8) >> 4;
            int[] counts = loadAndTick(world, cx, cz, LOAD_RADIUS, COUNT_RADIUS);
            WriteRecorder writes = new WriteRecorder();
            String result;
            String box = "";
            world.addEventListener(writes);
            try {
                Class<?> registryClass = Class.forName(RC + "structure.StructureRegistry");
                Object structure = registryClass.getMethod("get", String.class).invoke(registryClass.getField("INSTANCE").get(null), name);
                if (structure == null) {
                    throw new CommandException("pilot rc: no structure " + name);
                }
                Class<?> structureClass = Class.forName(RC + "structure.Structure");
                Object type = null;
                for (String t : new String[] {"NaturalGeneration", "VanillaDecorationGeneration", "GenerationType"}) {
                    java.util.List<?> types = (java.util.List<?>) structureClass.getMethod("generationTypes", Class.class)
                            .invoke(structure, Class.forName(RC + "structure.generic.generation." + t));
                    if (!types.isEmpty()) {
                        type = types.get(0);
                        break;
                    }
                }
                if (type == null) {
                    throw new CommandException("pilot rc: " + name + " has no generation type");
                }
                Class<?> typeClass = Class.forName(RC + "structure.generic.generation.GenerationType");
                Class<?> placerClass = Class.forName(RC + "structure.Placer");
                Class<?> surfaceClass = Class.forName("ivorius.ivtoolkit.blocks.BlockSurfacePos");
                Class<?> maturityClass = Class.forName(RC + "structure.context.StructureSpawnContext$GenerateMaturity");
                Class<?> generatorClass = Class.forName(RC + "StructureGenerator");
                Object g = generatorClass.getConstructor(structureClass).newInstance(structure);
                g = generatorClass.getMethod("world", net.minecraft.world.WorldServer.class).invoke(g, world);
                g = generatorClass.getMethod("generationInfo", typeClass).invoke(g, type);
                g = generatorClass.getMethod("seed", Long.class).invoke(g, new Random(x * 341873128712L + z * 132897987541L).nextLong());
                @SuppressWarnings({"unchecked", "rawtypes"})
                Object maturity = Enum.valueOf((Class) maturityClass, suggest ? "SUGGEST" : "FIRST");
                g = generatorClass.getMethod("maturity", maturityClass).invoke(g, maturity);
                Object surface = surfaceClass.getMethod("from", BlockPos.class).invoke(null, new BlockPos(x, 0, z));
                g = generatorClass.getMethod("randomPosition", surfaceClass, placerClass).invoke(g, surface, type.getClass().getMethod("placer").invoke(type));
                g = generatorClass.getMethod("fromCenter", boolean.class).invoke(g, true);
                if (suggest) {
                    g = generatorClass.getMethod("partially", boolean.class, net.minecraft.util.math.ChunkPos.class).invoke(g, true, new net.minecraft.util.math.ChunkPos(cx, cz));
                }
                Object r = generatorClass.getMethod("generate").invoke(g);
                boolean ok = (Boolean) r.getClass().getMethod("succeeded").invoke(r);
                result = ok ? "generated" : "failed " + failure(r);
                try {
                    Object sight = r.getClass().getField("sight").get(r);
                    net.minecraft.world.gen.structure.StructureBoundingBox bb =
                            (net.minecraft.world.gen.structure.StructureBoundingBox) sight.getClass().getMethod("getBoundingBox").invoke(sight);
                    box = "; structure box [" + bb.minX + "," + bb.minY + "," + bb.minZ + " -> " + bb.maxX + "," + bb.maxY + "," + bb.maxZ + "]";
                } catch (NoSuchFieldException e) {
                    // Not a new structure: nothing more to say.
                }
            } catch (java.lang.reflect.InvocationTargetException e) {
                throw new CommandException("pilot rc failed: " + e.getCause());
            } catch (ReflectiveOperationException e) {
                throw new CommandException("pilot rc failed: " + e);
            } finally {
                world.removeEventListener(writes);
            }
            sender.sendMessage(new TextComponentString("pilot rc " + name + " at " + x + " " + z + ": " + result + box + "; " + writes.describe()
                    + "; chunks populated " + counts[0] + "/" + counts[1] + " in [" + (cx - COUNT_RADIUS) * 16 + "," + (cz - COUNT_RADIUS) * 16
                    + " -> " + ((cx + COUNT_RADIUS + 1) * 16 - 1) + "," + ((cz + COUNT_RADIUS + 1) * 16 - 1) + "]" + writes.edges()));
            sender.sendMessage(new TextComponentString("pilot rc columns " + name + " at " + x + " " + z + ": " + writes.columns()));
        }

        /** The name Recurrent Complex gives a failure (placement, outOfBounds, structureOverlap, cancel), or its class. */
        private static String failure(Object r) {
            for (java.lang.reflect.Field f : r.getClass().getFields()) {
                try {
                    if (java.lang.reflect.Modifier.isStatic(f.getModifiers()) && f.get(null) == r) {
                        return f.getName();
                    }
                } catch (IllegalAccessException e) {
                    // Not a named failure.
                }
            }
            return r.getClass().getSimpleName();
        }
    }

    /**
     * Lets one Ice and Fire generator build its structure at a spot, called by reflection; for
     * adapter tests only. Families: fire_dragon_den, ice_dragon_den, lightning_dragon_den (at y
     * 30), fire_dragon_roost, ice_dragon_roost, lightning_dragon_roost, hydra_cave, mausoleum,
     * pixie_village (at the surface), jungle_myrmex_hive and desert_myrmex_hive (20 blocks under the
     * lowest surface, at least 15). A mausoleum builds only on dry, even ground, so it is tried at
     * spots 16 blocks apart, up to 48 from the given one, nearest first, until one builds; a try that
     * finds no site writes nothing. A graveyard has no generator of its own: graveyard runs Ice and
     * Fire's own chunk generator once for the chunk holding the spot, with every other structure,
     * ore and spawn of Ice and Fire off and a graveyard chance of 1 for that call only (Ice and
     * Fire builds one only in a plains biome, on even ground, centered on the chunk's center; its
     * snowy, hot and jungle biomes can also get a lily there). Loads and ticks the chunks
     * around the spot first (hives: 29 by 29, others: 15 by 15) and replies with what the generator
     * returned (for a graveyard: whether it wrote blocks), the writes and every written column.
     */
    private static final class IceAndFireFixtureCommand extends CommandBase {
        private static final String GEN = "com.github.alexthe666.iceandfire.world.gen.";

        @Override
        public String getName() {
            return "pilotiaf";
        }

        @Override
        public String getUsage(ICommandSender sender) {
            return "/pilotiaf <family> <x> <z>";
        }

        @Override
        public void execute(MinecraftServer server, ICommandSender sender, String[] args) throws CommandException {
            if (args.length < 3) {
                throw new CommandException(getUsage(sender));
            }
            String family = args[0];
            int x = parseInt(args[1]);
            int z = parseInt(args[2]);
            World world = sender.getEntityWorld();
            boolean hive = family.endsWith("_myrmex_hive");
            int load = hive ? 14 : 7;
            int[] counts = loadAndTick(world, x >> 4, z >> 4, load, load - 1);
            Random rand = new Random(x * 341873128712L + z * 132897987541L);
            BlockPos surface = world.getHeight(new BlockPos(x, 0, z));
            WriteRecorder writes = new WriteRecorder();
            List<Object[]> tries = new java.util.ArrayList<>();
            try {
                if (family.equals("graveyard")) {
                    tries.add(new Object[] {(java.util.function.BooleanSupplier) () -> graveyardChunk(world, x >> 4, z >> 4, writes),
                            world.getHeight(new BlockPos((x >> 4) * 16 + 8, 0, (z >> 4) * 16 + 8))});
                } else if (family.endsWith("_dragon_den")) {
                    tries.add(new Object[] {Class.forName(GEN + "WorldGen" + capital(family.replace("_dragon_den", "")) + "DragonCave").getConstructor().newInstance(),
                            new BlockPos(x, 30, z)});
                } else if (family.endsWith("_dragon_roost")) {
                    tries.add(new Object[] {Class.forName(GEN + "WorldGen" + capital(family.replace("_dragon_roost", "")) + "DragonRoosts").getConstructor().newInstance(), surface});
                } else if (family.equals("hydra_cave")) {
                    tries.add(new Object[] {Class.forName(GEN + "WorldGenHydraCave").getConstructor().newInstance(), surface});
                } else if (family.equals("mausoleum")) {
                    net.minecraft.util.EnumFacing[] facings = {net.minecraft.util.EnumFacing.NORTH, net.minecraft.util.EnumFacing.EAST,
                            net.minecraft.util.EnumFacing.SOUTH, net.minecraft.util.EnumFacing.WEST};
                    for (int ring = 0; ring <= 3; ring++) {
                        for (int dx = -ring; dx <= ring; dx++) {
                            for (int dz = -ring; dz <= ring; dz++) {
                                if (Math.max(Math.abs(dx), Math.abs(dz)) == ring) {
                                    tries.add(new Object[] {Class.forName(GEN + "WorldGenMausoleum").getConstructor(net.minecraft.util.EnumFacing.class)
                                            .newInstance(facings[rand.nextInt(4)]), world.getHeight(new BlockPos(x + 16 * dx, 0, z + 16 * dz))});
                                }
                            }
                        }
                    }
                } else if (family.equals("pixie_village")) {
                    tries.add(new Object[] {Class.forName("com.github.alexthe666.iceandfire.world.village.MapGenPixieVillage").getConstructor().newInstance(), surface});
                } else if (hive) {
                    int lowest = world.getChunksLowestHorizon(x, z);
                    tries.add(new Object[] {Class.forName(GEN + "WorldGenMyrmexHive").getConstructor(boolean.class, boolean.class)
                            .newInstance(false, family.startsWith("jungle")), new BlockPos(x, Math.max(15, lowest - 20 + rand.nextInt(10)), z)});
                } else {
                    throw new CommandException("pilot iaf: no family " + family);
                }
            } catch (ReflectiveOperationException e) {
                throw new CommandException("pilot iaf failed: " + e);
            }
            boolean returned = false;
            BlockPos at = null;
            int tried = 0;
            world.addEventListener(writes);
            try {
                for (Object[] t : tries) {
                    at = (BlockPos) t[1];
                    tried++;
                    returned = t[0] instanceof WorldGenerator ? ((WorldGenerator) t[0]).generate(world, rand, at)
                            : ((java.util.function.BooleanSupplier) t[0]).getAsBoolean();
                    if (returned) {
                        break;
                    }
                }
            } finally {
                world.removeEventListener(writes);
            }
            int cx = x >> 4;
            int cz = z >> 4;
            int r = load - 1;
            sender.sendMessage(new TextComponentString("pilot iaf " + family + " at " + x + " " + z + ": started at " + at.getX() + " " + at.getY() + " "
                    + at.getZ() + "; generate returned " + returned + "; " + writes.describe() + "; chunks populated " + counts[0] + "/" + counts[1] + " in ["
                    + (cx - r) * 16 + "," + (cz - r) * 16 + " -> " + ((cx + r + 1) * 16 - 1) + "," + ((cz + r + 1) * 16 - 1) + "]" + writes.edges()));
            sender.sendMessage(new TextComponentString("pilot iaf columns " + family + " at " + x + " " + z + ": " + writes.columns()));
            if (tries.size() > 1) {
                sender.sendMessage(new TextComponentString("pilot iaf tries " + family + " at " + x + " " + z + ": " + tried + " of " + tries.size()));
            }
        }

        private static String capital(String s) {
            return Character.toUpperCase(s.charAt(0)) + s.substring(1);
        }

        /**
         * Runs Ice and Fire's chunk generator for one chunk with only graveyards on, at a chance of
         * 1, and puts its config back after; returns whether that wrote blocks.
         */
        private static boolean graveyardChunk(World world, int cx, int cz, WriteRecorder writes) {
            int before = writes.count;
            try {
                Object config = Class.forName("com.github.alexthe666.iceandfire.IceAndFire").getField("CONFIG").get(null);
                java.util.Map<java.lang.reflect.Field, Object> saved = new java.util.HashMap<>();
                for (java.lang.reflect.Field f : config.getClass().getFields()) {
                    if (f.getType() == boolean.class && (f.getName().startsWith("generate") || f.getName().startsWith("spawn"))) {
                        saved.put(f, f.get(config));
                        f.setBoolean(config, f.getName().equals("generateGraveyards"));
                    }
                }
                java.lang.reflect.Field chance = config.getClass().getField("generateGraveyardChance");
                saved.put(chance, chance.get(config));
                chance.setInt(config, 1);
                try {
                    net.minecraft.world.gen.ChunkProviderServer provider = ((net.minecraft.world.WorldServer) world).getChunkProvider();
                    ((net.minecraftforge.fml.common.IWorldGenerator) Class.forName("com.github.alexthe666.iceandfire.event.WorldGenEvents").getConstructor().newInstance())
                            .generate(new Random(cx * 341873128712L + cz * 132897987541L), cx, cz, world, provider.chunkGenerator, provider);
                } finally {
                    for (java.util.Map.Entry<java.lang.reflect.Field, Object> e : saved.entrySet()) {
                        e.getKey().set(config, e.getValue());
                    }
                }
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException("pilot iaf graveyard failed", e);
            }
            return writes.count > before;
        }
    }

    /**
     * Starts Ice and Fire's own structure search for one family, as its structure teleporter does,
     * called by reflection; for adapter tests only. The search makes chunks it generates try that
     * family through Ice and Fire's own world generation, then moves the player to the first one
     * built. It runs only while the player is in creative mode.
     */
    private static final class IceAndFireSearchCommand extends CommandBase {
        @Override
        public String getName() {
            return "pilotiafsearch";
        }

        @Override
        public String getUsage(ICommandSender sender) {
            return "/pilotiafsearch <structure>";
        }

        @Override
        public void execute(MinecraftServer server, ICommandSender sender, String[] args) throws CommandException {
            if (args.length < 1) {
                throw new CommandException(getUsage(sender));
            }
            net.minecraft.entity.player.EntityPlayerMP player = getCommandSenderAsPlayer(sender);
            try {
                Class<?> structure = Class.forName("com.github.alexthe666.iceandfire.world.LocatableStructure");
                Object target = null;
                for (Object c : structure.getEnumConstants()) {
                    if (((Enum<?>) c).name().equalsIgnoreCase(args[0])) {
                        target = c;
                    }
                }
                if (target == null) {
                    throw new CommandException("pilot iaf search: no structure " + args[0]);
                }
                Object started = Class.forName("com.github.alexthe666.iceandfire.event.StructureSearch")
                        .getMethod("start", net.minecraft.entity.player.EntityPlayerMP.class, structure, boolean.class).invoke(null, player, target, true);
                sender.sendMessage(new TextComponentString("pilot iaf search " + args[0] + " from " + player.getPosition().getX() + " "
                        + player.getPosition().getZ() + ": started " + started));
            } catch (ReflectiveOperationException e) {
                throw new CommandException("pilot iaf search failed: " + e);
            }
        }
    }

    @Mod.EventHandler
    public void serverStarted(FMLServerStartedEvent event) {
        RequestPilot.serverStarted(FMLCommonHandler.instance().getMinecraftServerInstance());
    }

    @Mod.EventHandler
    public void serverStarting(FMLServerStartingEvent event) {
        event.registerServerCommand(new GoCommand());
        event.registerServerCommand(new PlaceCommand());
        event.registerServerCommand(new GeneratedCommand());
        RequestPilot.registerCommands(event);
        if (Loader.isModLoaded("additionalstructures")) {
            event.registerServerCommand(new RexsFixtureCommand());
        }
        if (Loader.isModLoaded("dungeons2")) {
            event.registerServerCommand(new DungeonsFixtureCommand());
            event.registerServerCommand(new DungeonsQueueCommand());
        }
        if (Loader.isModLoaded("ancientwarfarestructure")) {
            event.registerServerCommand(new AncientWarfareFixtureCommand());
            event.registerServerCommand(new AncientWarfareTownCommand());
        }
        if (Loader.isModLoaded("castle_dungeons")) {
            event.registerServerCommand(new CastleFixtureCommand());
        }
        if (Loader.isModLoaded("cqrepoured")) {
            event.registerServerCommand(new ChocolateQuestFixtureCommand());
        }
        if (Loader.isModLoaded("dldungeonsjbg")) {
            event.registerServerCommand(new DoomlikeFixtureCommand());
            event.registerServerCommand(new DoomlikePartCommand());
        }
        if (Loader.isModLoaded("reccomplex")) {
            event.registerServerCommand(new RecurrentComplexFixtureCommand());
        }
        if (Loader.isModLoaded("iceandfire")) {
            event.registerServerCommand(new IceAndFireFixtureCommand());
            event.registerServerCommand(new IceAndFireSearchCommand());
        }
        if ("late".equals(SA_COMMAND)) {
            // Stands in for another mod that owns /sa, registered after the library's commands.
            event.registerServerCommand(new PilotCommand("sa", Collections.<String>emptyList()));
        }
        if (keptEvent != null) {
            keptEvent.register(id("fixture_late"), StructureTypeSpec.builder().template(id("ruin")).chance(0).build());
        }
    }

    static void fillLootChest(MarkerContext context) {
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

    static ResourceLocation id(String path) {
        return new ResourceLocation(MOD_ID, path);
    }
}
