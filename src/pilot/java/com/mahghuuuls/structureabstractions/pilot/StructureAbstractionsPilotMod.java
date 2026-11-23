package com.mahghuuuls.structureabstractions.pilot;

import com.mahghuuuls.structureabstractions.api.MarkerContext;
import com.mahghuuuls.structureabstractions.api.StructureRegistrationEvent;
import com.mahghuuuls.structureabstractions.api.StructureTypeSpec;

import java.util.Collections;
import java.util.List;

import net.minecraft.command.CommandBase;
import net.minecraft.command.CommandHandler;
import net.minecraft.command.ICommandSender;
import net.minecraft.server.MinecraftServer;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.text.TextComponentString;
import net.minecraft.tileentity.TileEntityChest;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.Rotation;
import net.minecraft.world.storage.loot.LootTableList;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.Mod;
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
 * it registers a structure type meant only for test placements.
 * {@code structureabstractions.pilot.chance} overrides the ruin's chance for test runs, and
 * {@code structureabstractions.pilot.rotations=north} allows the ruin only its built ("north")
 * rotation; {@code structureabstractions.pilot.sacommand=late} registers a command named
 * {@code sa} after the library's, and {@code =early} a command with the alias {@code sa} before
 * it, standing in for another mod that owns that name.
 */
@Mod(modid = StructureAbstractionsPilotMod.MOD_ID, name = "Structure Abstractions Pilot", version = "1.0.0",
        dependencies = "required-after:structureabstractions", acceptableRemoteVersions = "*")
public class StructureAbstractionsPilotMod {

    public static final String MOD_ID = "structureabstractionspilot";

    private static final boolean INVALID_FIXTURES = "invalid".equals(System.getProperty("structureabstractions.pilot.fixtures"));
    private static final boolean TESTPLACE_FIXTURES = "testplace".equals(System.getProperty("structureabstractions.pilot.fixtures"));
    /** "late": a command named sa, registered after the library's; "early": a command with the alias sa, registered before it. */
    private static final String SA_COMMAND = System.getProperty("structureabstractions.pilot.sacommand", "");
    private static final boolean NORTH_ONLY = "north".equals(System.getProperty("structureabstractions.pilot.rotations"));

    private StructureRegistrationEvent keptEvent;

    @Mod.EventHandler
    public void preInit(FMLPreInitializationEvent event) {
        MinecraftForge.EVENT_BUS.register(this);
    }

    @SubscribeEvent
    public void registerStructures(StructureRegistrationEvent event) {
        StructureTypeSpec.Builder ruin = StructureTypeSpec.builder()
                .template(id("ruin"))
                .allowDimensions(0)
                .chance(Double.parseDouble(System.getProperty("structureabstractions.pilot.chance", "0.02")))
                .onMarker("loot", StructureAbstractionsPilotMod::fillLootChest);
        if (NORTH_ONLY) {
            ruin.rotations(Rotation.NONE);
        }
        event.register(id("ruin"), ruin.build());

        if (TESTPLACE_FIXTURES) {
            // Placed only by /structureabstractions testplace: its entrance route reaches past its
            // blocks, so a test placement can put only the route into another chunk.
            event.register(id("fixture_outer_route"), StructureTypeSpec.builder().template(id("fixture_outer_route"))
                    .allowDimensions(0).rotations(Rotation.NONE).chance(0).spacing(0).build());
            // A flat slab with no clearance, so only the overlap and entrance rules can refuse it.
            event.register(id("fixture_slab"), StructureTypeSpec.builder().template(id("fixture_slab"))
                    .allowDimensions(0).rotations(Rotation.NONE).chance(0).spacing(0).build());
            // A surface shrine and a deep dungeon in one spacing group that lets its own members
            // share columns, and the same pair in a group without that exception.
            event.register(id("fixture_shrine"), layer("fixture_shrine", "pilot_layers", true));
            event.register(id("fixture_deep_dungeon"), layer("fixture_deep_dungeon", "pilot_layers", true));
            event.register(id("fixture_shrine_plain"), layer("fixture_shrine", "pilot_plain", false));
            event.register(id("fixture_deep_dungeon_plain"), layer("fixture_deep_dungeon", "pilot_plain", false));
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

    @Mod.EventHandler
    public void serverStarting(FMLServerStartingEvent event) {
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
