package com.mahghuuuls.structureabstractions.command;

import java.util.Map;

import com.mahghuuuls.structureabstractions.creatures.CreaturePlaces;
import com.mahghuuuls.structureabstractions.definition.DefinitionRegistry;
import com.mahghuuuls.structureabstractions.diagnostics.AdapterStatus;
import com.mahghuuuls.structureabstractions.diagnostics.DiagnosticLog;
import com.mahghuuuls.structureabstractions.diagnostics.GenerationStats;
import com.mahghuuuls.structureabstractions.generation.CandidatePlanner;
import com.mahghuuuls.structureabstractions.generation.PlacedTemplates;
import com.mahghuuuls.structureabstractions.generation.ServerRunRules;
import com.mahghuuuls.structureabstractions.generation.PreviewTools;

import net.minecraft.command.ICommand;
import net.minecraft.server.MinecraftServer;
import net.minecraftforge.fml.common.event.FMLServerStartingEvent;

/**
 * Registers the root command and owns the short-alias rule: {@value RootCommand#ALIAS} is an
 * alias only when no command or alias of that name exists when the library registers, so a mod
 * that registered it earlier keeps it; a mod that registers it later replaces the library's
 * alias (vanilla keeps a later registration of an alias that is not its command's own name).
 * Either way one INFO line says that the other mod's command is kept.
 */
public final class CommandRegistration {

    private final DefinitionRegistry definitions;
    private final CandidatePlanner planner;
    private final GenerationStats stats;
    private final DiagnosticLog log;
    private final AdapterStatus adapters;
    private final PreviewTools previews;
    private final PlacedTemplates templates;
    private final CreaturePlaces creatures;
    private RootCommand command;
    private boolean reported;

    private final ServerRunRules rules;

    public CommandRegistration(DefinitionRegistry definitions, ServerRunRules rules, PlacedTemplates templates, CandidatePlanner planner, GenerationStats stats, DiagnosticLog log,
                               AdapterStatus adapters, PreviewTools previews, CreaturePlaces creatures) {
        this.rules = rules;
        this.creatures = creatures;
        this.adapters = adapters;
        this.previews = previews;
        this.definitions = definitions;
        this.templates = templates;
        this.planner = planner;
        this.stats = stats;
        this.log = log;
    }

    /** At server starting: registers the root command, with the alias when its name is free. */
    public void register(FMLServerStartingEvent event) {
        reported = false;
        boolean aliasFree = !event.getServer().getCommandManager().getCommands().containsKey(RootCommand.ALIAS);
        command = new RootCommand(definitions, rules, templates, planner, stats, log, adapters, aliasFree, previews, creatures);
        event.registerServerCommand(command);
        if (!aliasFree) {
            reportAliasKept();
        }
    }

    /** At server started, once every mod registered its commands: reports a later owner of the alias. */
    public void checkAfterStart(MinecraftServer server) {
        Map<String, ICommand> commands = server.getCommandManager().getCommands();
        ICommand owner = commands.get(RootCommand.ALIAS);
        if (owner != null && owner != command) {
            reportAliasKept();
        }
    }

    private void reportAliasKept() {
        if (!reported) {
            reported = true;
            log.startup("Another mod owns /" + RootCommand.ALIAS + "; it is kept. Use /" + command.getName() + " for this library.");
        }
    }
}
