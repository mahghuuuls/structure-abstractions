package com.mahghuuuls.structureabstractions.command;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import javax.annotation.Nullable;

import com.mahghuuuls.structureabstractions.api.RejectionReason;
import com.mahghuuuls.structureabstractions.api.StructureTypeSpec;
import com.mahghuuuls.structureabstractions.creatures.CreaturePlaces;
import com.mahghuuuls.structureabstractions.definition.Assembly;
import com.mahghuuuls.structureabstractions.definition.DefinitionRegistry;
import com.mahghuuuls.structureabstractions.definition.DimensionRule;
import com.mahghuuuls.structureabstractions.definition.FileState;
import com.mahghuuuls.structureabstractions.definition.LootChange;
import com.mahghuuuls.structureabstractions.definition.LootRule;
import com.mahghuuuls.structureabstractions.definition.Marker;
import com.mahghuuuls.structureabstractions.definition.StructureType;
import com.mahghuuuls.structureabstractions.definition.Template;
import com.mahghuuuls.structureabstractions.diagnostics.AdapterStatus;
import com.mahghuuuls.structureabstractions.diagnostics.DiagnosticLog;
import com.mahghuuuls.structureabstractions.diagnostics.GenerationStats;
import com.mahghuuuls.structureabstractions.generation.BuiltBlocks;
import com.mahghuuuls.structureabstractions.generation.CandidatePlanner;
import com.mahghuuuls.structureabstractions.generation.ChestLoot;
import com.mahghuuuls.structureabstractions.generation.PlacedTemplates;
import com.mahghuuuls.structureabstractions.generation.PlacementBuilder;
import com.mahghuuuls.structureabstractions.generation.PreviewTools;
import com.mahghuuuls.structureabstractions.generation.RequestService;
import com.mahghuuuls.structureabstractions.generation.ServerRunRules;
import com.mahghuuuls.structureabstractions.generation.TestPlacement;
import com.mahghuuuls.structureabstractions.geometry.Box;
import com.mahghuuuls.structureabstractions.geometry.Rotation;
import com.mahghuuuls.structureabstractions.ledger.ClashRecord;
import com.mahghuuuls.structureabstractions.ledger.ExternalRecord;
import com.mahghuuuls.structureabstractions.ledger.Ledgers;
import com.mahghuuuls.structureabstractions.ledger.LoadedChunks;
import com.mahghuuuls.structureabstractions.ledger.Part;
import com.mahghuuuls.structureabstractions.ledger.PartState;
import com.mahghuuuls.structureabstractions.ledger.Placement;
import com.mahghuuuls.structureabstractions.ledger.PlacementLedger;
import com.mahghuuuls.structureabstractions.ledger.PlacementState;
import com.mahghuuuls.structureabstractions.ledger.RequestStore;

import net.minecraft.block.state.IBlockState;
import net.minecraft.command.CommandBase;
import net.minecraft.command.CommandException;
import net.minecraft.command.ICommandSender;
import net.minecraft.command.WrongUsageException;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.text.TextComponentString;
import net.minecraft.world.World;
import net.minecraft.world.chunk.Chunk;
import net.minecraftforge.common.DimensionManager;

/**
 * {@code /structureabstractions}: operator commands to list structure types, locate and inspect
 * placements, list the keys mods requested placements under, show statistics, test-place a structure type, resolve suspended placements, and
 * capture, declare and validate templates. Every reply line also goes to the server log, so a
 * session's findings can be read back from the log. No command loads or generates terrain;
 * {@code testplace}, {@code debug resume} and {@code resolve} change the world only through the
 * planner's and builder's own rules, and {@code capture} and {@code declare} write files in the
 * export folder only.
 */
public final class RootCommand extends CommandBase {

    /**
     * The longest line that is sent. A player who is sent a text of more than 32767 bytes loses the connection,
     * and one letter can take six.
     */
    private static final int LONGEST_LINE = 5000;

    /** The short alias; another mod's command or alias of that name is always kept (see {@link CommandRegistration}). */
    public static final String ALIAS = "sa";

    private static final int MAX_LINES = 50;

    private final DefinitionRegistry definitions;
    private final PlacedTemplates templates;
    private final CandidatePlanner planner;
    private final GenerationStats stats;
    private final DiagnosticLog log;
    private final AdapterStatus adapters;
    private final boolean withAlias;
    private final AuthoringCommands authoring;
    private final PreviewTools previews;
    private final CreaturePlaces creatures;
    private final ServerRunRules rules;

    /**
     * @param withAlias whether to register {@value #ALIAS} as an alias; false when another mod
     *                  already owns that name
     */
    public RootCommand(DefinitionRegistry definitions, ServerRunRules rules, PlacedTemplates templates, CandidatePlanner planner, GenerationStats stats, DiagnosticLog log,
                       AdapterStatus adapters, boolean withAlias, PreviewTools previews, CreaturePlaces creatures) {
        this.rules = rules;
        this.creatures = creatures;
        this.adapters = adapters;
        this.previews = previews;
        this.definitions = definitions;
        this.templates = templates;
        this.planner = planner;
        this.stats = stats;
        this.log = log;
        this.withAlias = withAlias;
        this.authoring = new AuthoringCommands(definitions, rules);
    }

    @Override
    public String getName() {
        return "structureabstractions";
    }

    @Override
    public List<String> getAliases() {
        return withAlias ? Collections.singletonList(ALIAS) : Collections.<String>emptyList();
    }

    @Override
    public String getUsage(ICommandSender sender) {
        return "/structureabstractions <types|files [check [name]]|locate <type>|inspect [id]|requests [page]|stats|adapters|externals [radius]|testplace <type> <x> <z> [rotation] [seed=<number>] [big]|debug detailed <on|off>|debug resume <id|all>|debug vanilla [radius]|suspended|creatures stop <id>|resolve <release|retry> <id>|clashes|capture <name> <x1> <y1> <z1> <x2> <y2> <z2> [contents] [creatures] [replace]|declare <name> <kind> ...|validate <export|template|type> <name or id>>";
    }

    @Override
    public int getRequiredPermissionLevel() {
        return 2;
    }

    @Override
    public void execute(MinecraftServer server, ICommandSender sender, String[] args) throws CommandException {
        if (args.length == 0) {
            throw new WrongUsageException(getUsage(sender));
        }
        List<String> lines;
        switch (args[0]) {
            case "types":
                lines = types();
                break;
            case "files":
                lines = files(args);
                break;
            case "locate":
                if (args.length < 2) {
                    throw new WrongUsageException("/structureabstractions locate <type>");
                }
                lines = locate(sender, new ResourceLocation(args[1]));
                break;
            case "inspect":
                lines = inspect(sender, args.length > 1 ? parseLong(args[1]) : null);
                break;
            case "requests":
                lines = requests(sender.getEntityWorld(), args.length > 1 ? parseInt(args[1], 1) : 1);
                break;
            case "stats":
                lines = stats(sender);
                break;
            case "adapters":
                lines = adapters();
                break;
            case "externals":
                lines = externals(sender, args.length > 1 ? parseInt(args[1], 0, 1024) : 64);
                break;
            case "testplace":
                lines = testPlace(sender, args);
                break;
            case "debug":
                lines = debug(sender, args);
                break;
            case "suspended":
                lines = suspended(sender);
                break;
            case "clashes":
                lines = clashes(sender);
                break;
            case "capture":
                lines = authoring.capture(server, sender, args);
                break;
            case "declare":
                lines = authoring.declare(server, sender, args);
                break;
            case "validate":
                lines = authoring.validate(server, args);
                break;
            case "creatures":
                if (!sender.canUseCommand(3, getName())) {
                    throw new CommandException("Stopping the creatures of a structure needs operator level 3.");
                }
                lines = stopCreatures(sender, args);
                break;
            case "resolve":
                if (!sender.canUseCommand(3, getName())) {
                    throw new CommandException("Resolving a placement needs operator level 3.");
                }
                lines = resolve(sender, args);
                break;
            default:
                throw new WrongUsageException(getUsage(sender));
        }
        String command = getName() + " " + String.join(" ", args);
        for (String line : lines) {
            sender.sendMessage(new TextComponentString(line.length() <= LONGEST_LINE ? line : line.substring(0, LONGEST_LINE) + " ... (the log has the whole line)"));
            log.commandReply(command, line);
        }
    }

    @Override
    public List<String> getTabCompletions(MinecraftServer server, ICommandSender sender, String[] args, @Nullable BlockPos targetPos) {
        if (args.length == 1) {
            return getListOfStringsMatchingLastWord(args, Arrays.asList("types", "files", "locate", "inspect", "requests", "stats", "adapters", "externals", "testplace", "debug", "suspended", "resolve", "clashes", "capture", "declare", "validate", "creatures"));
        }
        if (args.length == 2 && args[0].equals("files")) {
            return getListOfStringsMatchingLastWord(args, "check");
        }
        if (args.length == 3 && args[0].equals("files")) {
            List<String> names = new ArrayList<>();
            definitions.files().forEach(file -> names.add(file.id != null ? file.id.toString() : file.name));
            return getListOfStringsMatchingLastWord(args, names);
        }
        if (args.length == 2 && args[0].equals("creatures")) {
            return getListOfStringsMatchingLastWord(args, "stop");
        }
        if (args.length >= 3 && args.length <= 4 && args[0].equals("testplace")) {
            return getTabCompletionCoordinateXZ(args, 2, targetPos);
        }
        if (args.length == 5 && args[0].equals("testplace")) {
            return getListOfStringsMatchingLastWord(args, Arrays.asList("0", "90", "180", "270", "north", "east", "south", "west", SEED, "big"));
        }
        if (args.length >= 6 && args.length <= 7 && args[0].equals("testplace")) {
            return getListOfStringsMatchingLastWord(args, args.length == 6 ? Arrays.asList(SEED, "big") : Collections.singletonList("big"));
        }
        if (args.length == 2 && (args[0].equals("locate") || args[0].equals("testplace"))) {
            List<String> ids = new ArrayList<>();
            for (StructureType type : definitions.types()) {
                ids.add(type.id().toString());
            }
            return getListOfStringsMatchingLastWord(args, ids);
        }
        return Collections.emptyList();
    }

    private String changes(StructureType type) {
        List<LootChange> changes = rules.changes(type);
        return changes.isEmpty() ? "" : ", loot changed by " + changes.stream().map(change -> change.file).collect(Collectors.joining(", "));
    }

    private String source(StructureType type) {
        return definitions.isFromFile(type.id()) ? "a structure file" : "a mod";
    }

    /** The files of the pack template folder as they were at the start, or a check of them as they are now. */
    List<String> files(String[] args) throws CommandException {
        boolean check = args.length > 1;
        if (check && !args[1].equals("check")) {
            throw new WrongUsageException("/structureabstractions files [check [name]]");
        }
        // The name of a wrong file can have a space in it.
        String one = args.length > 2 ? String.join(" ", Arrays.asList(args).subList(2, args.length)) : null;
        List<FileState> files = check ? rules.checkFiles(one) : definitions.files();
        List<String> lines = new ArrayList<>();
        if (files.isEmpty()) {
            FileState gone = one == null ? null : definitions.files().stream().filter(file -> file.isCalled(one)).findFirst().orElse(null);
            lines.add(gone != null && gone.problems.isEmpty()
                    ? "The file " + one + " is gone. What it said counts until the next start of the game or, on a dedicated server, of the server."
                    : gone != null ? "The file " + one + " is gone. It was off already, so nothing changes."
                    : one != null ? "No file has the name " + one + "; give its id, such as mypack:tower, or its name, such as mypack/tower.structure.json."
                    : "No structure files, loot files or loot changes " + (check ? "are there." : "were there at the start."));
            return lines;
        }
        for (FileState file : files) {
            String missing = check ? null : rules.missingFor(file.name);
            if (missing != null) {
                lines.add(file.name + ": off in this world");
                lines.add("  problem: " + missing);
                continue;
            }
            lines.add(file.name + ": " + (check ? file.problems.isEmpty() ? "no problems" : file.count()
                    : file.problems.isEmpty() ? "on" : "off, " + file.count()));
            // One wrong file must not push the others out of the chat.
            int most = one != null ? file.problems.size() : 3;
            for (String problem : file.problems.subList(0, Math.min(most, file.problems.size()))) {
                lines.add("  problem: " + problem);
            }
            if (file.problems.size() > most) {
                lines.add("  ... and more; see files check " + (file.id != null ? file.id : file.name));
            }
            for (String note : check ? file.notes : Collections.<String>emptyList()) {
                lines.add("  note: " + note);
            }
        }
        lines.add(check ? "The files were checked as they are now. Nothing changed in the running game: a file counts from the next start of the game or, on a dedicated server, of the server."
                : "This is how the files were when the game or the dedicated server started; files check looks at them as they are now.");
        return lines;
    }

    List<String> types() {
        List<String> lines = new ArrayList<>();
        for (StructureType type : definitions.types()) {
            List<String> against = rules.against(type);
            if (against.isEmpty()) {
                StructureTypeSpec s = type.spec();
                lines.add(type.id() + ": enabled, " + type.contents() + ", " + (s.onlyOnRequest() ? "placed only on request" : "chance " + s.chance())
                        + ", spacing " + s.spacing() + ", rotations " + type.rotations() + ", from " + source(type));
                lines.add("  " + type.id() + " settings: spacing group " + (s.spacingGroup() == null ? "none" : s.spacingGroup())
                        + ", shares columns with " + s.sharesColumnsWith() + ", occurrence limit "
                        + (s.occurrenceLimit() == StructureTypeSpec.UNLIMITED ? "unlimited" : s.occurrenceLimit() + " per " + s.limitScope())
                        + ", " + placementSettings(type)
                        + ", dimensions allowed " + DimensionRule.listed(s.allowedDimensions(), s.allowedDimensionTypes()) + " denied "
                        + DimensionRule.listed(s.deniedDimensions(), s.deniedDimensionTypes()) + ", placed in " + definitions.dimensions(type)
                        + ", biome check " + s.biomeCheck().name().toLowerCase(java.util.Locale.ROOT) + ", biomes allowed " + s.allowedBiomes()
                        + " biome types allowed " + s.allowedBiomeTypes() + " biomes denied " + s.deniedBiomes() + " biome types denied "
                        + s.deniedBiomeTypes() + ", markers " + s.markerHandlers().keySet() + ", creature places " + type.creatures().names() + changes(type));
                String tooBig = type.tooBigForRequest();
                if (tooBig != null) {
                    lines.add("  " + type.id() + " is too big for a placement request: " + tooBig);
                }
            } else {
                lines.add(type.id() + ": disabled, from " + source(type) + ": " + String.join("; ", against));
            }
        }
        if (lines.isEmpty()) {
            lines.add("No structure types registered.");
        }
        return lines;
    }

    /** How and where the type is placed: its size class and the settings of its placement mode. */
    private static String placementSettings(StructureType type) {
        StructureTypeSpec s = type.spec();
        String size = "largest side " + type.largestSide() + (type.large() ? " (large)" : "") + (type.builtInParts() ? ", built in parts" : "");
        if (s.placementMode() == StructureTypeSpec.PlacementMode.SKY) {
            return size + ", sky, lowest layer y " + s.skyMinY() + " to " + s.skyMaxY() + ", free distance " + s.skyFreeDistance();
        }
        if (s.placementMode() == StructureTypeSpec.PlacementMode.ISLAND) {
            return size + ", island, water depth " + (s.waterDepthSet() ? s.minWaterDepth() : "of the layers below its ground layer") + " to "
                    + (s.maxWaterDepth() >= StructureTypeSpec.ANY_WATER_DEPTH ? "any" : s.maxWaterDepth()) + ", fill " + s.islandFill();
        }
        if (s.placementMode() == StructureTypeSpec.PlacementMode.SHIP) {
            return size + ", ship, water depth at least " + (s.waterDepthSet() ? s.minWaterDepth() + " and " : "") + "one block below its hull";
        }
        if (s.placementMode() == StructureTypeSpec.PlacementMode.COAST) {
            return size + ", coast, sea depth at its front " + (s.waterDepthSet() ? s.minWaterDepth() : StructureTypeSpec.DEFAULT_COAST_DEPTH)
                    + ", ground variation " + type.maxGroundVariation() + ", foundation depth " + type.foundationDepth();
        }
        if (s.placementMode() == StructureTypeSpec.PlacementMode.MOUNTAIN_SIDE) {
            return size + ", mountain side, foundation depth " + type.foundationDepth();
        }
        if (s.placementMode() == StructureTypeSpec.PlacementMode.BRIDGE) {
            return size + ", bridge, ground variation " + type.maxGroundVariation() + ", foundation depth " + type.foundationDepth();
        }
        if (s.placementMode() == StructureTypeSpec.PlacementMode.UNDERGROUND) {
            return size + ", underground y " + s.undergroundMinY() + " to " + s.undergroundMaxY() + ", shell " + s.undergroundShell()
                    + ", cover " + s.undergroundCover() + (s.longestCavePath() == 0 ? "" : ", cave path up to " + s.longestCavePath() + " long")
                    + (s.longestSurfacePath() == 0 ? "" : ", surface path up to " + s.longestSurfacePath() + " long")
                    + (s.longestCavePath() == 0 && s.longestSurfacePath() == 0 ? "" : ", way in " + s.wayWidth() + " wide, " + s.wayHeight() + " high" + (s.wayLining() == null ? "" : ", lined with " + s.wayLining()));
        }
        if (s.placementMode() == StructureTypeSpec.PlacementMode.CAVE_FLOOR) {
            return size + ", cave floor y " + s.caveFloorMinY() + " to " + s.caveFloorMaxY() + ", ground variation " + type.maxGroundVariation()
                    + ", foundation depth " + type.foundationDepth();
        }
        if (s.placementMode() == StructureTypeSpec.PlacementMode.CEILING) {
            return size + ", ceiling y " + s.ceilingMinY() + " to " + s.ceilingMaxY() + ", free distance " + s.ceilingFreeDistance()
                    + ", ceiling variation " + type.maxGroundVariation();
        }
        return size + ", ground surface, ground variation " + type.maxGroundVariation() + ", foundation depth " + type.foundationDepth()
                + (type.slopeWidth() == 0 ? "" : ", soft slope up to " + type.slopeWidth() + " wide") + ", hillside excavation " + (s.hillsideExcavation() ? "on" : "off") + ", water " + (s.allowWater() ? "allowed" : "refused")
                + (s.groundHeightsSet() ? ", below a roof ground y " + s.groundMinY() + " to " + s.groundMaxY() : "");
    }

    private List<String> locate(ICommandSender sender, ResourceLocation type) throws CommandException {
        World world = sender.getEntityWorld();
        PlacementLedger ledger = ledger(world);
        if (definitions.get(type) == null && ledger.ofType(type).isEmpty()) {
            // Records of a type whose mod was removed are still listed; only a name nobody knows is refused.
            return Collections.singletonList("Unknown structure type " + type + "; see /" + getName() + " types.");
        }
        BlockPos from = sender.getPosition();
        List<Placement> found = new ArrayList<>();
        for (Placement p : ledger.ofType(type)) {
            if (p.state() == PlacementState.COMPLETED) {
                found.add(p);
            }
        }
        found.sort(Comparator.comparingDouble(p -> p.anchor().distanceSq(from)));
        List<String> lines = new ArrayList<>();
        lines.add(found.size() + " completed placement(s) of " + type + " in dimension " + world.provider.getDimension() + ", nearest first:");
        for (Placement p : found.subList(0, Math.min(found.size(), MAX_LINES))) {
            Box b = p.structureSpace().bounds();
            lines.add("#" + p.id() + " anchor " + xyz(p.anchorX(), p.anchorY(), p.anchorZ()) + " rotation " + p.libraryRotation().label()
                    + " spans " + xyz(b.minX(), b.minY(), b.minZ()) + " to " + xyz(b.maxX(), b.maxY(), b.maxZ())
                    + (p.test() ? " (test)" : ""));
        }
        if (found.size() > MAX_LINES) {
            lines.add("... and " + (found.size() - MAX_LINES) + " more");
        }
        return lines;
    }

    private List<String> inspect(ICommandSender sender, @Nullable Long id) throws CommandException {
        World world = sender.getEntityWorld();
        PlacementLedger ledger = ledger(world);
        Placement p;
        if (id != null) {
            p = ledger.get(id);
            if (p == null) {
                return Collections.singletonList("No placement #" + id + " in dimension " + world.provider.getDimension() + ".");
            }
        } else {
            BlockPos at = sender.getPosition();
            List<Placement> here = ledger.at(at.getX(), at.getY(), at.getZ());
            if (here.isEmpty()) {
                List<ExternalRecord> external = ledger.externalsAt(at.getX(), at.getY(), at.getZ());
                if (!external.isEmpty()) {
                    List<String> lines = new ArrayList<>();
                    for (ExternalRecord e : external) {
                        lines.add(external(e));
                    }
                    return lines;
                }
                return Collections.singletonList("No placement at " + xyz(at.getX(), at.getY(), at.getZ()) + ".");
            }
            p = here.get(0);
        }
        List<String> lines = new ArrayList<>();
        lines.add("#" + p.id() + " " + p.structureType() + " template " + p.template() + " state " + p.state()
                + (p.stateReason().isEmpty() ? "" : " (" + p.stateReason() + ")") + (p.test() ? " test" : ""));
        if (p.request() != null) {
            lines.add("requested under key " + p.request().key());
        }
        lines.add("anchor " + xyz(p.anchorX(), p.anchorY(), p.anchorZ()) + " rotation " + p.libraryRotation().label() + " dimension " + p.dimension()
                + " (" + world.provider.getDimensionType().getName() + ")");
        lines.add("placement mode " + p.mode().name().toLowerCase(java.util.Locale.ROOT) + (p.air() == null ? "" : ", " + p.airText())
                + (p.island() == null ? "" : ", " + p.island()) + (p.slope() == 0 ? "" : ", soft slope up to " + p.slope() + " wide")
                + (p.work().isEmpty() ? "" : ", " + p.work()));
        if (!p.assembly().isPlain()) {
            List<Assembly.Piece> pieces = p.assembly().pieces();
            lines.add("made of " + (pieces.size() == 1 ? pieces.toString() : pieces.size() + " pieces"));
            for (int i = 0; pieces.size() > 1 && i < pieces.size(); i++) {
                lines.add("piece " + (i + 1) + " " + pieces.get(i));
            }
        }
        if (p.way() != null) {
            List<Box> dug = p.work().dug();
            lines.add(p.way() + ", " + dug.size() + " long, floor y " + dug.get(0).minY() + " at the door and " + dug.get(dug.size() - 1).minY() + " at its end"
                    + (p.way().lining() == null ? "" : ", lined with " + p.way().lining()));
        }
        lines.add("structure space " + p.structureSpace().boxes());
        lines.add("terrain-change space " + p.terrainChangeSpace().boxes());
        for (int i = 0; i < p.accessRoutes().size(); i++) {
            lines.add("access route " + (i + 1) + " " + p.accessRoutes().get(i));
        }
        lines.add("access support " + p.accessSupport().boxes());
        lines.add("spacing " + p.spacing());
        lines.add(parts(p));
        if (p.builtInParts() && p.partsPending() > 0) {
            StringBuilder pending = new StringBuilder("pending parts (population area of chunk):");
            for (Part part : p.parts()) {
                if (part.state() == PartState.PENDING) {
                    pending.append(' ').append(part.chunkX()).append(',').append(part.chunkZ());
                }
            }
            lines.add(pending.toString());
        }
        for (Part part : p.parts()) {
            if (part.state() == PartState.FAILED || !part.change().isEmpty()) {
                lines.add("part " + part.chunkX() + " " + part.chunkZ() + " " + part.state().name().toLowerCase(java.util.Locale.ROOT)
                        + (part.change().isEmpty() ? "" : ": " + part.change()));
            }
        }
        Template template = templates.template(p);
        if (template == null) {
            lines.add("markers unknown: the structure type or template is not loaded, or no longer the one it was planned with");
        } else {
            lines.addAll(markers(world, p, template));
        }
        String chests = ChestLoot.report(p);
        if (chests != null) {
            lines.add(chests);
        }
        lines.addAll(creatures.report(world, p, template));
        return lines;
    }

    /** The markers of a placement, and what became of each. */
    List<String> markers(World world, Placement p, Template template) {
        List<String> lines = new ArrayList<>();
        LootRule loot = rules.loot(world, definitions.get(p.structureType()));
        for (Marker m : template.view(p.libraryRotation()).markers()) {
            lines.add("marker " + m.name() + " at " + xyz(p.anchorX() + m.x(), p.anchorY() + m.y(), p.anchorZ() + m.z())
                    + " facing " + EnumFacing.byHorizontalIndex(m.facingIndex()).getName()
                    + (p.markersHandedOff().contains(m.name()) ? ", handed off"
                            : p.pendingHandoffs().stream().anyMatch(h -> h.marker().equals(m.name())) ? ", waiting for its chunk to load"
                            : definitions.get(p.structureType()).spec().markerHandlers().containsKey(p.markerName(m.name()).name) ? ", not handed off"
                            : ChestLoot.isLootChest(p, m.name(), new BlockPos(p.anchorX() + m.x(), p.anchorY() + m.y(), p.anchorZ() + m.z()), loot) ? ", a loot chest" : ", no handler"));
        }
        return lines;
    }

    /** {@code creatures stop <id>}: nothing arrives any more in the places of one structure. */
    private List<String> stopCreatures(ICommandSender sender, String[] args) throws CommandException {
        if (args.length != 3 || !args[1].equals("stop")) {
            throw new WrongUsageException("/" + getName() + " creatures stop <id>");
        }
        World world = sender.getEntityWorld();
        Placement p = ledger(world).get(parseInt(args[2], 1));
        if (p == null) {
            return Collections.singletonList("No placement #" + args[2] + " in dimension " + world.provider.getDimension() + ".");
        }
        String structure = "placement #" + p.id() + " of " + p.structureType();
        return Collections.singletonList(creatures.stop(world, p) ? "Nothing arrives any more in the creature places of " + structure
                + ", also after a restart. Creatures that live there stay." : "The creature places of " + structure + " are stopped already.");
    }

    /** The keys mods used in the dimension, with the answer a lookup gives for each. */
    private static List<String> requests(World world, int page) {
        RequestStore requests = Ledgers.requests(world);
        int dimension = world.provider.getDimension();
        if (requests.unreadableReason() != null) {
            return Collections.singletonList("The saved keys cannot be read, so no structure is placed in any dimension: " + requests.unreadableReason());
        }
        return requestLines(dimension, requests.in(dimension), page);
    }

    /** One page of the keys, in the order their builds started. */
    static List<String> requestLines(int dimension, List<Placement> requested, int page) {
        int pages = Math.max(1, (requested.size() + MAX_LINES - 1) / MAX_LINES);
        int shown = Math.min(page, pages);
        List<String> lines = new ArrayList<>();
        lines.add(requested.size() + " key(s) used in dimension " + dimension + ", oldest first" + (pages == 1 ? ":" : ", page " + shown + " of " + pages + ":"));
        for (Placement p : requested.subList((shown - 1) * MAX_LINES, Math.min(requested.size(), shown * MAX_LINES))) {
            lines.add("key " + p.request().key() + ": " + RequestService.answer(p) + " | " + p.structureType() + " at anchor "
                    + xyz(p.anchorX(), p.anchorY(), p.anchorZ()) + " rotation " + p.libraryRotation().label());
        }
        return lines;
    }

    /** How a placement is built and how far: its parts by state. */
    private static String parts(Placement p) {
        return (p.builtInParts() ? "built in parts: " : "built in one step: ") + p.partsBuilt() + " built, " + p.partsPending() + " pending, "
                + p.countParts(PartState.FAILED) + " failed, of " + p.parts().size() + " part(s)";
    }

    /** Each adapter's state and its promise (REQ-064). */
    private List<String> adapters() {
        List<String> lines = new ArrayList<>();
        for (AdapterStatus.Row r : adapters.rows()) {
            lines.add(r.adapter + " (" + r.mod + "): " + r.state);
            lines.add("  library first: " + r.libraryFirst + "; external first: " + r.externalFirst + "; known limits: " + r.limits);
        }
        return lines;
    }

    /** The external decisions whose envelope lies within the radius of the operator, in this dimension. */
    private List<String> externals(ICommandSender sender, int radius) throws CommandException {
        World world = sender.getEntityWorld();
        PlacementLedger ledger = ledger(world);
        BlockPos at = sender.getPosition();
        Box near = Box.between(at.getX() - radius, 0, at.getZ() - radius, at.getX() + radius, 255, at.getZ() + radius);
        List<String> lines = new ArrayList<>();
        int total = 0;
        for (ExternalRecord e : ledger.externals()) {
            total++;
            if (e.envelope().sharesColumnsWith(near)) {
                lines.add(external(e));
            }
        }
        lines.add(0, lines.size() + " of " + total + " external decisions in dimension " + world.provider.getDimension()
                + " within " + radius + " blocks of " + xyz(at.getX(), at.getY(), at.getZ()) + ":");
        return lines;
    }

    private static String external(ExternalRecord e) {
        return "external " + e.adapter() + " " + e.key() + " " + (e.holdsSpace() ? "recorded" : "cancelled") + " envelope " + e.envelope()
                + (e.entrances().isEmpty() ? "" : " entrances " + e.entrances());
    }

    /** The placements of the sender's dimension reported changed by later world generation, and how many are still watched. */
    private List<String> clashes(ICommandSender sender) throws CommandException {
        World world = sender.getEntityWorld();
        PlacementLedger ledger = ledger(world);
        List<String> lines = new ArrayList<>();
        int watched = 0;
        for (Placement p : ledger.all()) {
            ClashRecord c = p.clash();
            if (c == null) {
                continue;
            }
            if (c.state() == ClashRecord.State.WATCHING) {
                watched++;
            } else if (c.state() == ClashRecord.State.CHANGED) {
                lines.add("#" + p.id() + " " + p.structureType() + " at anchor " + xyz(p.anchorX(), p.anchorY(), p.anchorZ()) + ": changed by later"
                        + " world generation, " + c.changedColumns() + " of " + c.totalColumns() + " columns (first at " + c.firstX() + " "
                        + c.firstZ() + ")");
            }
        }
        int reported = lines.size();
        if (reported > MAX_LINES) {
            lines.subList(MAX_LINES, reported).clear();
            lines.add("and " + (reported - MAX_LINES) + " more; inspect <id> shows each placement.");
        }
        lines.add(0, reported + " placement(s) in dimension " + world.provider.getDimension() + " reported changed by later world"
                + " generation; " + watched + " still watched.");
        return lines;
    }

    private List<String> stats(ICommandSender sender) {
        List<String> lines = new ArrayList<>();
        lines.add("eligible chunks " + stats.eligibleChunks() + ", candidates " + stats.candidates() + ", approved " + stats.approvals()
                + ", completed " + stats.completions() + ", rejected " + stats.totalRejections());
        StringBuilder reasons = new StringBuilder("rejections:");
        for (RejectionReason reason : RejectionReason.values()) {
            reasons.append(' ').append(reason.displayName()).append(' ').append(stats.rejections(reason)).append(',');
        }
        lines.add(reasons.substring(0, reasons.length() - 1));
        // Unfinished: of the approvals of this server run with no counted outcome, those whose records
        // still say approved or under construction. Whether a placement is still unfinished comes
        // from the records, not from the counters, so approvals = completed + suspended + unfinished
        // can fail. Dimensions are not loaded for this.
        long unfinished = 0;
        long notReadable = 0;
        for (Map.Entry<Integer, Set<Long>> e : stats.openApprovals().entrySet()) {
            World world = DimensionManager.getWorld(e.getKey());
            PlacementLedger records = world == null ? null : Ledgers.of(world);
            if (records == null) {
                notReadable += e.getValue().size();
            } else {
                unfinished += records.unfinishedAmong(e.getValue());
            }
        }
        lines.add("suspended " + stats.suspensions() + ", unfinished " + unfinished
                + (notReadable > 0 ? " (" + notReadable + " more approvals in dimensions not loaded or with unreadable records)" : "")
                + ", markers handed off " + stats.markersHandedOff() + ", adapter cancellations " + stats.adapterCancellations()
                + ", adapter records " + stats.adapterRecords() + ", clash reports " + stats.clashReports()
                + (stats.earlierRunPlacementsFinished() > 0 ? ", placements from earlier runs finished " + stats.earlierRunPlacementsFinished() : ""));
        lines.add(String.format("checks %.1f ms total, worst %.3f ms; construction %.1f ms total, worst %.3f ms",
                stats.checkNanos() / 1e6, stats.worstCheckNanos() / 1e6, stats.buildNanos() / 1e6, stats.worstBuildNanos() / 1e6));
        // Placements with pending parts: read from the records of the dimensions that are loaded, all runs.
        long pending = 0;
        long[] parts = new long[3];
        for (World world : sender.getServer() == null ? new World[0] : sender.getServer().worlds) {
            PlacementLedger records = Ledgers.of(world);
            if (records != null) {
                pending += records.withPendingParts();
                for (Placement p : records.all()) {
                    if (p.builtInParts() && p.holdsSpace()) {
                        parts[0] += p.partsBuilt();
                        parts[1] += p.partsPending();
                        parts[2] += p.countParts(PartState.FAILED);
                    }
                }
            }
        }
        lines.add("parts of placements built in parts, in loaded dimensions: " + parts[0] + " built, " + parts[1] + " pending, " + parts[2]
                + " failed");
        lines.add(String.format("placements with pending parts %d, parts built %d (%.1f ms total, worst %.3f ms), markers queued for their chunk %d,"
                + " lakes, springs and lava pockets kept away %d", pending, stats.partsBuilt(), stats.partNanos() / 1e6, stats.worstPartNanos() / 1e6,
                stats.handoffsQueued(), stats.featuresDenied()));
        lines.add(String.format("previews %d (%d during another chunk's population), failed %d, %.1f ms total, worst %.3f ms", stats.previews(),
                stats.nestedPreviews(), stats.previewFailures(), stats.previewNanos() / 1e6, stats.worstPreviewNanos() / 1e6));
        lines.addAll(stats.siteDecisionsReport());
        lines.add("parts written by placement mode: " + stats.partsByModeReport());
        lines.add("chunks whose other features were kept away from placements: " + stats.decorationDeniedReport());
        lines.add("large candidates by the foundation depth they need: " + stats.foundationReport());
        return lines;
    }

    /**
     * {@code debug detailed on|off}: per-candidate log lines until the next change or restart.
     * {@code debug resume <id|all>}: paused builds go on. {@code debug vanilla [radius]}: the
     * vanilla structure pieces near the sender with the boxes the library counts.
     * {@code debug preview <chunkX> <chunkZ> [radius]} and {@code debug preview report}: the
     * terrain preview check.
     */
    private List<String> debug(ICommandSender sender, String[] args) throws CommandException {
        if (args.length >= 2 && args[1].equals("preview")) {
            if (args.length == 3 && args[2].equals("report")) {
                return previews.check().report();
            }
            if (args.length == 4 || args.length == 5) {
                int cx = parseInt(args[2]);
                int cz = parseInt(args[3]);
                int radius = args.length == 5 ? parseInt(args[4], 0, 8) : 0;
                if (sender.getServer() == null || !sender.getServer().isCallingFromMinecraftThread()) {
                    // The chunk generator belongs to the server thread; remote console commands run on another one.
                    throw new CommandException("Run debug preview in game or at the server console; it uses the world generator, which"
                            + " only the server thread may use.");
                }
                int n = previews.check().previewSquare(sender.getEntityWorld(), cx, cz, radius);
                return Collections.singletonList("Previewed " + n + " chunk(s) not generated yet around chunk " + cx + " " + cz
                        + "; each is compared when the game generates it. See /" + getName() + " debug preview report.");
            }
            throw new WrongUsageException("/" + getName() + " debug preview <chunkX> <chunkZ> [radius] | debug preview report");
        }
        if ((args.length == 2 || args.length == 3) && args[1].equals("vanilla")) {
            int radius = args.length == 3 ? parseInt(args[2], 1, 512) : 64;
            BlockPos at = sender.getPosition();
            World world = sender.getEntityWorld();
            Box near = Box.between(at.getX() - radius, 0, at.getZ() - radius, at.getX() + radius, world.getHeight() - 1, at.getZ() + radius);
            List<String> lines = planner.vanillaPiecesNear(world, near);
            lines.add(0, lines.size() + " vanilla structure piece(s) in dimension " + world.provider.getDimension() + " within " + radius
                    + " blocks of " + xyz(at.getX(), at.getY(), at.getZ()) + " (saved box, and the box the library keeps clear of):");
            return lines;
        }
        if (args.length == 3 && args[1].equals("verify")) {
            if (args[2].equals("all")) {
                // Completed placements whose every template block lies in a loaded chunk, one line each.
                List<String> lines = new ArrayList<>();
                for (Placement p : ledger(sender.getEntityWorld()).all()) {
                    if (p.state() == PlacementState.COMPLETED) {
                        List<String> one = verify(sender, (int) p.id());
                        if (one.get(0).endsWith(" 0 in chunks not loaded")) {
                            lines.addAll(one);
                        }
                    }
                }
                lines.add(0, lines.size() + " line(s) for completed placements whose chunks are all loaded:");
                return lines;
            }
            return verify(sender, parseInt(args[2], 1));
        }
        if (args.length == 3 && args[1].equals("resume")) {
            Long id = args[2].equals("all") ? null : (long) parseInt(args[2], 1);
            List<Long> queued = planner.builder().requestResume(id);
            if (queued.isEmpty()) {
                return Collections.singletonList("No paused build " + (id == null ? "" : "#" + id + " ") + "to resume; builds pause only with"
                        + " developer pause points on.");
            }
            return Collections.singletonList("Resuming at the end of this tick: " + queued + ". The log says where each one stops.");
        }
        if (args.length != 3 || !args[1].equals("detailed") || !(args[2].equals("on") || args[2].equals("off"))) {
            throw new WrongUsageException("/" + getName() + " debug detailed <on|off> | debug resume <id|all> | debug vanilla [radius]"
                    + " | debug preview <chunkX> <chunkZ> [radius] | debug preview report | debug verify <id|all>");
        }
        log.setDetailed(args[2].equals("on"));
        return Collections.singletonList("Detailed logging is " + (log.detailed() ? "on" : "off") + " until the next change or restart.");
    }

    /**
     * {@code debug verify <id>}: compares a placement's template blocks with the world, in loaded
     * chunks only; changes nothing and loads no chunk.
     */
    private List<String> verify(ICommandSender sender, int id) throws CommandException {
        World world = sender.getEntityWorld();
        Placement p = ledger(world).get(id);
        if (p == null) {
            return Collections.singletonList("No placement #" + id + " in dimension " + world.provider.getDimension() + ".");
        }
        PlacedTemplates.Found found = templates.find(p);
        Template template = found.template;
        if (template == null) {
            return Collections.singletonList("Placement #" + id + " cannot be compared: " + found.detail + ".");
        }
        BuiltBlocks placed = BuiltBlocks.ofTemplateOnly(template, p);
        Box columns = placed.columns();
        int[] counts = new int[3];
        List<String> differ = new ArrayList<>();
        for (int cx = columns.minX() >> 4; cx <= columns.maxX() >> 4; cx++) {
            for (int cz = columns.minZ() >> 4; cz <= columns.maxZ() >> 4; cz++) {
                Chunk chunk = LoadedChunks.get(world, cx, cz);
                placed.in(cx, cz).forEach((x, y, z, state) -> {
                    IBlockState now = chunk == null ? null : chunk.getBlockState(x, y, z);
                    if (now == null) {
                        counts[2]++;
                    } else if (now.getBlock() == state.getBlock()) {
                        counts[0]++;
                    } else if (counts[1]++ < 5) {
                        differ.add(xyz(x, y, z) + " is " + now.getBlock().getRegistryName() + ", template " + state.getBlock().getRegistryName());
                    }
                });
            }
        }
        List<String> lines = new ArrayList<>();
        lines.add("Placement #" + id + " (" + p.state() + ", " + parts(p) + "): " + (counts[0] + counts[1] + counts[2]) + " template blocks, "
                + counts[0] + " as placed, " + counts[1] + " different, " + counts[2] + " in chunks not loaded");
        lines.addAll(differ);
        return lines;
    }

    /** The suspended placements of the operator's dimension, with their reasons. */
    private List<String> suspended(ICommandSender sender) {
        World world = sender.getEntityWorld();
        PlacementLedger ledger = Ledgers.of(world);
        if (ledger == null) {
            return Collections.singletonList("The placement records of dimension " + world.provider.getDimension() + " cannot be read.");
        }
        List<String> lines = new ArrayList<>();
        for (Placement p : ledger.all()) {
            if (p.state() == PlacementState.SUSPENDED) {
                StringBuilder failed = new StringBuilder();
                for (Part part : p.parts()) {
                    if (p.builtInParts() && part.state() == PartState.FAILED) {
                        failed.append(", part ").append(part.chunkX()).append(' ').append(part.chunkZ())
                                .append(part.change().isEmpty() ? "" : " (" + part.change() + ")");
                    }
                }
                lines.add("#" + p.id() + " " + p.structureType() + " at anchor " + xyz(p.anchorX(), p.anchorY(), p.anchorZ()) + ": " + p.stateReason()
                        + failed + (p.builtInParts() ? ", " + p.partsBuilt() + " of " + p.parts().size() + " parts built" : "")
                        + (p.test() ? " (test)" : ""));
            }
        }
        lines.add(0, lines.size() + " suspended placement(s) in dimension " + world.provider.getDimension()
                + (lines.isEmpty() ? "." : "; resolve one with /" + getName() + " resolve release|retry <id>:"));
        return lines;
    }

    /**
     * {@code resolve release <id>} frees a suspended placement's space and occurrence slot and
     * changes no block; {@code resolve retry <id>} lets it go on when the world still holds what its
     * build expects.
     */
    private List<String> resolve(ICommandSender sender, String[] args) throws CommandException {
        if (args.length != 3 || !(args[1].equals("release") || args[1].equals("retry"))) {
            throw new WrongUsageException("/" + getName() + " resolve <release|retry> <id>");
        }
        World world = sender.getEntityWorld();
        PlacementLedger ledger = Ledgers.of(world);
        if (ledger == null) {
            return Collections.singletonList("The placement records of dimension " + world.provider.getDimension() + " cannot be read.");
        }
        Placement p = ledger.get(parseInt(args[2], 1));
        if (p == null || p.state() != PlacementState.SUSPENDED) {
            return Collections.singletonList("No suspended placement #" + args[2] + " in dimension " + world.provider.getDimension() + "; see /"
                    + getName() + " suspended.");
        }
        if (args[1].equals("release")) {
            ledger.release(p);
            return Collections.singletonList("Placement #" + p.id() + " released: its space and occurrence slot are free; no block was changed.");
        }
        // Two retries: a placement built in one step goes on from the step it recorded; one built in
        // parts has each part not yet built checked again on the real blocks, in its own population
        // area. One path, with a one-step placement as a placement of one part, would change how
        // one-step placements are saved and recovered, also in worlds saved by 1.0.0.
        if (p.builtInParts()) {
            return Collections.singletonList(planner.parts().retry(world, ledger, p));
        }
        PlacedTemplates.Found found = templates.find(p);
        if (found.template == null) {
            return Collections.singletonList("Placement #" + p.id() + " stays suspended: " + found.detail + ".");
        }
        if (p.progress().isEmpty()) {
            return Collections.singletonList("Placement #" + p.id() + " stays suspended: its build recorded no step to go on from; release it"
                    + " instead.");
        }
        Box all = found.template.view(p.libraryRotation()).extent().offset(p.anchorX(), p.anchorY(), p.anchorZ());
        if (!world.isAreaLoaded(new BlockPos(all.minX(), all.minY(), all.minZ()), new BlockPos(all.maxX(), all.maxY(), all.maxZ()))) {
            return Collections.singletonList("Placement #" + p.id() + " stays suspended for now: stand near it, so its chunks are loaded, and"
                    + " retry.");
        }
        PlacementBuilder.Step stop = planner.builder().recover(world, ledger, p, definitions.get(p.structureType()), found);
        if (stop == null) {
            return Collections.singletonList("Placement #" + p.id() + " stays suspended (" + p.stateReason() + "); the log says why.");
        }
        return Collections.singletonList("Placement #" + p.id() + (p.completed() ? " completed." : " goes on: paused " + stop.label + "."));
    }

    /**
     * {@code testplace <type> <x> <z> [rotation] [seed=<number>] [big]}: x and z are the anchor columns, the rotated
     * template's lowest corner as {@code inspect} shows it, and accept {@code ~}; the height
     * comes from the ground as in generation. The rotation is a clockwise angle seen from above or
     * its compass name; without it the planner draws one from the allowed rotations. The seed
     * arranges the rooms of a type with random rooms; without it the spot gives one. The word
     * {@code big} at the end builds a structure that is too big for a request, while the server waits.
     */
    private List<String> testPlace(ICommandSender sender, String[] args) throws CommandException {
        boolean anySize = args.length > 4 && args[args.length - 1].equals("big");
        int given = anySize ? args.length - 1 : args.length;
        Long seed = null;
        if (given > 4 && args[given - 1].startsWith(SEED)) {
            seed = parseLong(args[given - 1].substring(SEED.length()));
            given--;
        }
        if (given < 4 || given > 5) {
            throw new WrongUsageException("/" + getName() + " testplace <type> <x> <z> [0|90|180|270|north|east|south|west] [seed=<number>] [big]");
        }
        ResourceLocation id = new ResourceLocation(args[1]);
        StructureType type = definitions.get(id);
        if (type == null) {
            return Collections.singletonList("Unknown structure type " + id + "; see /" + getName() + " types.");
        }
        int x = MathHelper.floor(parseCoordinate(sender.getPositionVector().x, args[2], false).getResult());
        int z = MathHelper.floor(parseCoordinate(sender.getPositionVector().z, args[3], false).getResult());
        Rotation rotation = null;
        if (given == 5) {
            rotation = parseRotation(args[4]);
        }
        World world = sender.getEntityWorld();
        return testPlaced(type, planner.testPlace(world, ledger(world), type, x, z, rotation, anySize, seed));
    }

    /** What the seed for random rooms begins with in a command. */
    private static final String SEED = "seed=";

    private List<String> testPlaced(StructureType type, TestPlacement result) {
        if (result.notAttempted() != null) {
            return Collections.singletonList("Not attempted: " + result.notAttempted() + ".");
        }
        if (result.reason() != null) {
            return Collections.singletonList("Refused: " + result.reason().displayName() + (result.detail() == null ? "" : " (" + result.detail() + ")")
                    + ". Nothing was recorded or built." + (result.reason() == RejectionReason.TOO_BIG
                    ? " Add the word big at the end to build it anyway; the server waits until it is done." : ""));
        }
        Placement p = result.placement();
        String where = " at anchor " + xyz(p.anchorX(), p.anchorY(), p.anchorZ()) + " rotation " + p.libraryRotation().label() + " in dimension "
                + p.dimension() + "; it is marked test and reserves its space.";
        if (result.pausedAt() != null) {
            return Collections.singletonList("Test placement #" + p.id() + " of " + type.id() + " reserved and paused " + result.pausedAt() + where
                    + " Resume it with /" + getName() + " debug resume " + p.id() + ".");
        }
        if (p.state() == PlacementState.SUSPENDED) {
            return Collections.singletonList("Test placement #" + p.id() + " of " + type.id() + " built but suspended (" + p.stateReason() + ")" + where);
        }
        return Collections.singletonList("Test placement #" + p.id() + " of " + type.id() + " built" + where);
    }

    private static Rotation parseRotation(String text) throws CommandException {
        Rotation rotation = Rotation.parse(text);
        if (rotation == null) {
            throw new WrongUsageException("Rotation must be 0, 90, 180 or 270 (clockwise seen from above), or north, east, south or west.");
        }
        return rotation;
    }

    private static PlacementLedger ledger(World world) throws CommandException {
        PlacementLedger ledger = Ledgers.of(world);
        if (ledger == null) {
            throw new CommandException("The placement records of this dimension cannot be read: " + Ledgers.unreadableReason(world));
        }
        return ledger;
    }

    private static String xyz(int x, int y, int z) {
        return x + " " + y + " " + z;
    }
}
