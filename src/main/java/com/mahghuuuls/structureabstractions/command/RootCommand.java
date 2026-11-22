package com.mahghuuuls.structureabstractions.command;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

import javax.annotation.Nullable;

import org.apache.logging.log4j.Logger;

import com.mahghuuuls.structureabstractions.api.RejectionReason;
import com.mahghuuuls.structureabstractions.definition.DefinitionRegistry;
import com.mahghuuuls.structureabstractions.definition.Marker;
import com.mahghuuuls.structureabstractions.definition.StructureType;
import com.mahghuuuls.structureabstractions.definition.Template;
import com.mahghuuuls.structureabstractions.diagnostics.GenerationStats;
import com.mahghuuuls.structureabstractions.generation.CandidatePlanner;
import com.mahghuuuls.structureabstractions.generation.TestPlacement;
import com.mahghuuuls.structureabstractions.geometry.Box;
import com.mahghuuuls.structureabstractions.geometry.Rotation;
import com.mahghuuuls.structureabstractions.ledger.Ledgers;
import com.mahghuuuls.structureabstractions.ledger.Placement;
import com.mahghuuuls.structureabstractions.ledger.PlacementLedger;
import com.mahghuuuls.structureabstractions.ledger.PlacementState;

import net.minecraft.command.CommandBase;
import net.minecraft.command.CommandException;
import net.minecraft.command.ICommandSender;
import net.minecraft.command.WrongUsageException;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.text.TextComponentString;
import net.minecraft.world.World;

/**
 * {@code /structureabstractions}: operator commands to list structure types, locate and inspect
 * placements, show statistics, and test-place a structure type. Every reply line also goes to the
 * server log, so a session's findings can be read back from the log. No command loads or
 * generates terrain; only {@code testplace} changes anything, through the planner's own rules.
 */
public final class RootCommand extends CommandBase {

    private static final int MAX_LINES = 50;

    private final DefinitionRegistry definitions;
    private final CandidatePlanner planner;
    private final GenerationStats stats;
    private final Logger logger;

    public RootCommand(DefinitionRegistry definitions, CandidatePlanner planner, GenerationStats stats, Logger logger) {
        this.definitions = definitions;
        this.planner = planner;
        this.stats = stats;
        this.logger = logger;
    }

    @Override
    public String getName() {
        return "structureabstractions";
    }

    @Override
    public String getUsage(ICommandSender sender) {
        return "/structureabstractions <types|locate <type>|inspect [id]|stats|testplace <type> <x> <z> [rotation]>";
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
            case "locate":
                if (args.length < 2) {
                    throw new WrongUsageException("/structureabstractions locate <type>");
                }
                lines = locate(sender, new ResourceLocation(args[1]));
                break;
            case "inspect":
                lines = inspect(sender, args.length > 1 ? parseLong(args[1]) : null);
                break;
            case "stats":
                lines = stats();
                break;
            case "testplace":
                lines = testPlace(sender, args);
                break;
            default:
                throw new WrongUsageException(getUsage(sender));
        }
        String prefix = "[/" + getName() + " " + String.join(" ", args) + "] ";
        for (String line : lines) {
            sender.sendMessage(new TextComponentString(line));
            logger.info(prefix + line);
        }
    }

    @Override
    public List<String> getTabCompletions(MinecraftServer server, ICommandSender sender, String[] args, @Nullable BlockPos targetPos) {
        if (args.length == 1) {
            return getListOfStringsMatchingLastWord(args, Arrays.asList("types", "locate", "inspect", "stats", "testplace"));
        }
        if (args.length >= 3 && args.length <= 4 && args[0].equals("testplace")) {
            return getTabCompletionCoordinateXZ(args, 2, targetPos);
        }
        if (args.length == 5 && args[0].equals("testplace")) {
            return getListOfStringsMatchingLastWord(args, Arrays.asList("0", "90", "180", "270", "north", "east", "south", "west"));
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

    private List<String> types() {
        List<String> lines = new ArrayList<>();
        for (StructureType type : definitions.types()) {
            if (type.enabled()) {
                lines.add(type.id() + ": enabled, " + type.templates().size() + " template(s), chance " + type.spec().chance()
                        + ", spacing " + type.spec().spacing() + ", rotations " + type.rotations());
            } else {
                lines.add(type.id() + ": disabled: " + String.join("; ", type.disabledReasons()));
            }
        }
        if (lines.isEmpty()) {
            lines.add("No structure types registered.");
        }
        return lines;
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
                return Collections.singletonList("No placement at " + xyz(at.getX(), at.getY(), at.getZ()) + ".");
            }
            p = here.get(0);
        }
        List<String> lines = new ArrayList<>();
        lines.add("#" + p.id() + " " + p.structureType() + " template " + p.template() + " state " + p.state()
                + (p.stateReason().isEmpty() ? "" : " (" + p.stateReason() + ")") + (p.test() ? " test" : ""));
        lines.add("anchor " + xyz(p.anchorX(), p.anchorY(), p.anchorZ()) + " rotation " + p.libraryRotation().label() + " dimension " + p.dimension());
        lines.add("structure space " + p.structureSpace().boxes());
        lines.add("terrain-change space " + p.terrainChangeSpace().boxes());
        for (int i = 0; i < p.accessRoutes().size(); i++) {
            lines.add("access route " + (i + 1) + " " + p.accessRoutes().get(i));
        }
        lines.add("access support " + p.accessSupport().boxes());
        lines.add("spacing " + p.spacing());
        Template template = template(p);
        if (template == null) {
            lines.add("markers unknown: the structure type or template is not loaded");
        } else {
            for (Marker m : template.view(p.libraryRotation()).markers()) {
                lines.add("marker " + m.name() + " at " + xyz(p.anchorX() + m.x(), p.anchorY() + m.y(), p.anchorZ() + m.z())
                        + " facing " + EnumFacing.byHorizontalIndex(m.facingIndex()).getName());
            }
        }
        return lines;
    }

    private List<String> stats() {
        List<String> lines = new ArrayList<>();
        lines.add("eligible chunks " + stats.eligibleChunks() + ", candidates " + stats.candidates() + ", approved " + stats.approvals()
                + ", completed " + stats.completions() + ", rejected " + stats.totalRejections());
        StringBuilder reasons = new StringBuilder("rejections:");
        for (RejectionReason reason : RejectionReason.values()) {
            reasons.append(' ').append(reason.displayName()).append(' ').append(stats.rejections(reason)).append(',');
        }
        lines.add(reasons.substring(0, reasons.length() - 1));
        lines.add(String.format("checks %.1f ms total, worst %.3f ms; construction %.1f ms total, worst %.3f ms",
                stats.checkNanos() / 1e6, stats.worstCheckNanos() / 1e6, stats.buildNanos() / 1e6, stats.worstBuildNanos() / 1e6));
        return lines;
    }

    /**
     * {@code testplace <type> <x> <z> [rotation]}: x and z are the anchor columns, the rotated
     * template's lowest corner as {@code inspect} shows it, and accept {@code ~}; the height
     * comes from the ground as in generation. The rotation is a clockwise angle seen from above or
     * its compass name; without it the planner draws one from the allowed rotations.
     */
    private List<String> testPlace(ICommandSender sender, String[] args) throws CommandException {
        if (args.length < 4 || args.length > 5) {
            throw new WrongUsageException("/" + getName() + " testplace <type> <x> <z> [0|90|180|270|north|east|south|west]");
        }
        ResourceLocation id = new ResourceLocation(args[1]);
        StructureType type = definitions.get(id);
        if (type == null) {
            return Collections.singletonList("Unknown structure type " + id + "; see /" + getName() + " types.");
        }
        int x = MathHelper.floor(parseCoordinate(sender.getPositionVector().x, args[2], false).getResult());
        int z = MathHelper.floor(parseCoordinate(sender.getPositionVector().z, args[3], false).getResult());
        Rotation rotation = null;
        if (args.length == 5) {
            rotation = parseRotation(args[4]);
        }
        World world = sender.getEntityWorld();
        TestPlacement result = planner.testPlace(world, ledger(world), type, x, z, rotation);
        if (result.notAttempted() != null) {
            return Collections.singletonList("Not attempted: " + result.notAttempted() + ".");
        }
        if (result.reason() != null) {
            return Collections.singletonList("Refused: " + result.reason().displayName() + ". Nothing was recorded or built.");
        }
        Placement p = result.placement();
        return Collections.singletonList("Test placement #" + p.id() + " of " + type.id() + " built at anchor " + xyz(p.anchorX(), p.anchorY(), p.anchorZ())
                + " rotation " + p.libraryRotation().label() + " in dimension " + p.dimension() + "; it is marked test and reserves its space.");
    }

    private static Rotation parseRotation(String text) throws CommandException {
        Rotation rotation = Rotation.parse(text);
        if (rotation == null) {
            throw new WrongUsageException("Rotation must be 0, 90, 180 or 270 (clockwise seen from above), or north, east, south or west.");
        }
        return rotation;
    }

    @Nullable
    private Template template(Placement p) {
        StructureType type = definitions.get(p.structureType());
        if (type == null) {
            return null;
        }
        for (Template t : type.templates()) {
            if (t.id().equals(p.template())) {
                return t;
            }
        }
        return null;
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
