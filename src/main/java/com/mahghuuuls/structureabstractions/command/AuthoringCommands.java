package com.mahghuuuls.structureabstractions.command;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import javax.annotation.Nullable;

import com.mahghuuuls.structureabstractions.api.CreatureEntry;
import com.mahghuuuls.structureabstractions.api.CreatureSet;
import com.mahghuuuls.structureabstractions.definition.AccessVolume;
import com.mahghuuuls.structureabstractions.definition.CapturedCreatures;
import com.mahghuuuls.structureabstractions.definition.CreaturePlace;
import com.mahghuuuls.structureabstractions.definition.Declarations;
import com.mahghuuuls.structureabstractions.definition.DefinitionEnvironment;
import com.mahghuuuls.structureabstractions.definition.DefinitionRegistry;
import com.mahghuuuls.structureabstractions.definition.Door;
import com.mahghuuuls.structureabstractions.definition.Exports;
import com.mahghuuuls.structureabstractions.definition.ForgeDefinitionEnvironment;
import com.mahghuuuls.structureabstractions.definition.JarTemplates;
import com.mahghuuuls.structureabstractions.definition.LootChests;
import com.mahghuuuls.structureabstractions.definition.Marker;
import com.mahghuuuls.structureabstractions.definition.StructureType;
import com.mahghuuuls.structureabstractions.definition.Template;
import com.mahghuuuls.structureabstractions.generation.OwnLootTables;
import com.mahghuuuls.structureabstractions.generation.ServerRunRules;
import com.mahghuuuls.structureabstractions.geometry.Box;
import com.mahghuuuls.structureabstractions.geometry.VolumeSet;

import net.minecraft.command.CommandBase;
import net.minecraft.command.CommandException;
import net.minecraft.command.ICommandSender;
import net.minecraft.command.WrongUsageException;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

/**
 * {@code capture}, {@code declare} and {@code validate}: an operator captures an area as a
 * template, adds or removes its declarations, and checks templates and structure types the way
 * registration does, without placing anything. This class reads arguments and writes replies; the
 * export files and their rules belong to {@link Exports}, the checks to {@link DefinitionRegistry}.
 */
final class AuthoringCommands {

    private static final String CAPTURE_USAGE = "/structureabstractions capture <name> <x1> <y1> <z1> <x2> <y2> <z2> [contents] [creatures] [replace]";
    private static final String DECLARE_USAGE = "/structureabstractions declare <name> marker <marker> <x> <y> <z> [facing]"
            + " | access <x1> <y1> <z1> <x2> <y2> <z2> [<support x1> <y1> <z1> <x2> <y2> <z2>]"
            + " | creature <place> <x> <y> <z> <facing> <entity id>"
            + " | door <door> <x1> <y1> <z1> <x2> <y2> <z2> [way_in|<kind>]"
            + " | clear|preserve|terrain_change|structure_space <x1> <y1> <z1> <x2> <y2> <z2> | ground_level <y> | front <north|south|east|west>"
            + " | remove marker <marker> | remove creature <place> | remove door <door> | remove access <number> | remove front <side> | remove clear|preserve|terrain_change|structure_space <number>";
    private static final String VALIDATE_USAGE = "/structureabstractions validate export <name> | template <id> | type <id>";

    private final DefinitionRegistry definitions;
    private final DefinitionEnvironment game = new ForgeDefinitionEnvironment(OwnLootTables::problem);

    private final ServerRunRules rules;

    AuthoringCommands(DefinitionRegistry definitions, ServerRunRules rules) {
        this.rules = rules;
        this.definitions = definitions;
    }

    private static Exports exports(MinecraftServer server) {
        return Exports.inServerFolder(server.getDataDirectory());
    }

    List<String> capture(MinecraftServer server, ICommandSender sender, String[] args) throws CommandException {
        if (args.length < 8) {
            throw new WrongUsageException(CAPTURE_USAGE);
        }
        String name = name(args[1]);
        Box box = box(sender, args, 2);
        boolean contents = false;
        boolean creatures = false;
        boolean replace = false;
        for (int i = 8; i < args.length; i++) {
            if (args[i].equals("contents")) {
                contents = true;
            } else if (args[i].equals("creatures")) {
                creatures = true;
            } else if (args[i].equals("replace")) {
                replace = true;
            } else {
                throw new WrongUsageException(CAPTURE_USAGE);
            }
        }
        World world = sender.getEntityWorld();
        Exports exports = exports(server);
        Exports.Captured captured;
        try {
            captured = exports.captureAndSave(name, world, box, contents, creatures, replace);
        } catch (Exports.ExportException e) {
            throw new CommandException(e.getMessage());
        }
        List<String> lines = new ArrayList<>();
        Exports.CaptureInfo info = captured.info;
        lines.add("Captured " + name + ": " + info.size.sizeX() + " by " + info.size.sizeY() + " by " + info.size.sizeZ() + " blocks from "
                + info.originX + " " + info.originY + " " + info.originZ + " (template 0 0 0) in dimension " + info.dimension
                + "; " + (contents ? "container contents kept" : captured.emptied + " container(s) emptied (add contents to keep them)")
                + "; " + (creatures ? captured.creatures.saved() + " creature(s) saved in " + captured.creatures.places().size() + " place(s); " : "")
                + captured.creatures.leftOut() + (creatures ? "" : " (add creatures to save the creatures)") + ". Files: "
                + exports.template(name) + ", .sa.json, .capture.json.");
        if (!captured.itemsKept.isEmpty()) {
            lines.add("Block data at " + String.join("; ", captured.itemsKept) + " still holds items under keys this library does not know"
                    + " as container contents; check them before you ship the template.");
        }
        for (String line : captured.creatures.refused()) {
            lines.add("Not saved: " + line + ".");
        }
        if (captured.sidecarKept) {
            lines.add("The existing sidecar " + exports.sidecar(name).getName() + " is kept" + (creatures ? ", with new places for the creatures of a capture" : earlier(exports, name))
                    + "; its declarations are checked below.");
        }
        lines.addAll(checkExport(exports, name));
        return lines;
    }

    /** Says that creatures of an earlier capture are still there, because this one did not look at them. */
    private static String earlier(Exports exports, String name) {
        try {
            long places = exports.declarations(name).creatures().stream().filter(CapturedCreatures::isCaptured).count();
            return places == 0 ? "" : ", with " + places + " creature place(s) of an earlier capture (add creatures to renew them)";
        } catch (Exports.ExportException e) {
            return ""; // the check below says what is wrong with it
        }
    }

    List<String> declare(MinecraftServer server, ICommandSender sender, String[] args) throws CommandException {
        if (args.length < 3) {
            throw new WrongUsageException(DECLARE_USAGE);
        }
        String name = name(args[1]);
        Exports exports = exports(server);
        try {
            Declarations d = exports.declarations(name);
            String what;
            Exports.CaptureInfo info = null;
            if (args[2].equals("remove")) {
                if (args.length != 5) {
                    throw new WrongUsageException(DECLARE_USAGE);
                }
                Declarations.Space space = Declarations.Space.byKey(args[3]);
                Declarations changed;
                if (args[3].equals("marker")) {
                    changed = d.withoutMarker(args[4]);
                } else if (args[3].equals("creature")) {
                    changed = d.withoutCreature(args[4]);
                } else if (args[3].equals("door")) {
                    changed = d.withoutDoor(args[4]);
                } else if (args[3].equals("front")) {
                    changed = d.front() != Declarations.NO_FRONT && d.front() == Marker.facingIndexOf(args[4]) ? d.withFront(Declarations.NO_FRONT) : null;
                } else if (args[3].equals("access")) {
                    changed = d.withoutAccess(CommandBase.parseInt(args[4], 1) - 1);
                } else if (space != null) {
                    changed = d.withoutSpace(space, CommandBase.parseInt(args[4], 1) - 1);
                } else {
                    throw new WrongUsageException(DECLARE_USAGE);
                }
                if (changed == null) {
                    throw new CommandException("Export " + name + " declares no " + args[3] + " " + args[4]
                            + "; validate export " + name + " lists what it declares.");
                }
                d = changed;
                what = "Removed " + args[3] + " " + args[4];
            } else {
                // Positions are given in the world, so adding needs the capture's origin, in its dimension.
                info = exports.captureInfo(name, sender.getEntityWorld().provider.getDimension());
                Declarations.Space space = Declarations.Space.byKey(args[2]);
                if (args[2].equals("marker")) {
                    // Two spaces make an empty name, and the file could not be read with one.
                    if (args.length < 7 || args.length > 8 || args[3].isEmpty()) {
                        throw new WrongUsageException(DECLARE_USAGE);
                    }
                    BlockPos at = CommandBase.parseBlockPos(sender, args, 4, false);
                    int facing = args.length == 8 ? Marker.facingIndexOf(args[7]) : Marker.facingIndexOf("north");
                    if (facing < 0) {
                        throw new CommandException("Facing must be north, south, east or west.");
                    }
                    if (args[3].startsWith(LootChests.RESERVED)) {
                        throw new CommandException("Marker names that begin with " + LootChests.RESERVED + " are kept for the library.");
                    }
                    int[] p = info.toTemplate(at.getX(), at.getY(), at.getZ());
                    Marker marker = new Marker(args[3], p[0], p[1], p[2], facing);
                    what = "Declared marker " + marker.name() + " at " + p[0] + "," + p[1] + "," + p[2] + " facing " + marker.facingName()
                            + (d.hasMarker(marker.name()) ? " (it replaces the earlier marker of that name)" : "");
                    d = d.withMarker(marker);
                } else if (args[2].equals("creature")) {
                    if (args.length != 9) {
                        throw new WrongUsageException(DECLARE_USAGE);
                    }
                    int facing = Marker.facingIndexOf(args[7]);
                    if (facing < 0) {
                        throw new CommandException("Facing must be north, south, east or west.");
                    }
                    BlockPos at = CommandBase.parseBlockPos(sender, args, 4, false);
                    int[] p = info.toTemplate(at.getX(), at.getY(), at.getZ());
                    CreatureSet one = CreatureSet.once().group(1, CreatureEntry.of(new ResourceLocation(args[8]))).build();
                    CreaturePlace place = new CreaturePlace(word("A creature place is", args[3]), p[0], p[1], p[2], facing, one);
                    what = "Declared creature place " + place + (d.hasCreature(place.name()) ? " (it replaces the earlier place of that name)" : "");
                    d = d.withCreature(place);
                } else if (args[2].equals("door")) {
                    if (args.length != 10 && args.length != 11) {
                        throw new WrongUsageException(DECLARE_USAGE);
                    }
                    String kind = args.length == 11 ? args[10] : Door.ROOM;
                    Door door = new Door(word("A door and its kind are", args[3]), info.toTemplate(box(sender, args, 4)), word("A door and its kind are", kind));
                    what = "Declared door " + door + (d.door(door.name()) != null ? " (it replaces the earlier door of that name)" : "");
                    d = d.withDoor(door);
                } else if (args[2].equals("front")) {
                    int side = args.length == 4 ? Marker.facingIndexOf(args[3]) : -1;
                    if (side < 0) {
                        throw new CommandException("The front is north, south, east or west.");
                    }
                    d = d.withFront(side);
                    what = "Declared the " + Marker.FACING_NAMES.get(side) + " side as the front";
                } else if (args[2].equals("access")) {
                    if (args.length != 9 && args.length != 15) {
                        throw new WrongUsageException(DECLARE_USAGE);
                    }
                    Box route = info.toTemplate(box(sender, args, 3));
                    VolumeSet support = args.length == 15 ? VolumeSet.of(info.toTemplate(box(sender, args, 9))) : VolumeSet.empty();
                    d = d.withAccess(new AccessVolume(route, support));
                    what = "Declared access " + d.access().size() + " route " + route + (support.isEmpty() ? "" : " with support " + support);
                } else if (space != null) {
                    if (args.length != 9) {
                        throw new WrongUsageException(DECLARE_USAGE);
                    }
                    Box b = info.toTemplate(box(sender, args, 3));
                    d = d.withSpace(space, b);
                    what = "Declared " + space.key() + " " + d.space(space).boxes().size() + " " + b;
                } else if (args[2].equals("ground_level")) {
                    if (args.length != 4) {
                        throw new WrongUsageException(DECLARE_USAGE);
                    }
                    int y = (int) Math.floor(CommandBase.parseCoordinate(sender.getPosition().getY(), args[3], false).getResult());
                    d = d.withGroundLevel(info.toTemplateY(y));
                    what = "Declared ground level " + d.groundLevel();
                } else {
                    throw new WrongUsageException(DECLARE_USAGE);
                }
            }
            exports.saveDeclarations(name, d);
            List<String> lines = new ArrayList<>();
            lines.add(what + " in " + name + (info == null ? "." : " (template positions, from the capture's origin " + info.originX + " "
                    + info.originY + " " + info.originZ + ")."));
            lines.addAll(checkExport(exports, name));
            return lines;
        } catch (Exports.ExportException e) {
            throw new CommandException(e.getMessage());
        }
    }

    List<String> validate(MinecraftServer server, String[] args) throws CommandException {
        if (args.length != 3) {
            throw new WrongUsageException(VALIDATE_USAGE);
        }
        switch (args[1]) {
            case "export":
                return checkExport(exports(server), name(args[2]));
            case "template": {
                ResourceLocation id = new ResourceLocation(args[2]);
                List<String> lines = describe(id.toString(), DefinitionRegistry.checkFile(id, new JarTemplates(), game), null);
                lines.add("Only templates in mod jars are checked here; for a pack template use validate type, for an export validate export.");
                return lines;
            }
            case "type": {
                ResourceLocation id = new ResourceLocation(args[2]);
                DefinitionRegistry.TypeCheck check = rules.validate(id);
                StructureType loaded = definitions.get(id);
                if (check == null || loaded == null) {
                    throw new CommandException("No structure type " + id + " is registered.");
                }
                List<String> lines = new ArrayList<>();
                lines.add("Structure type " + id + ": " + (check.problems.isEmpty() ? "no problems; it would be enabled"
                        : check.problems.size() + " problem(s); it would be disabled") + ". It is "
                        + (!loaded.enabled() ? "disabled now, as loaded at server start" : rules.against(loaded).isEmpty() ? "enabled now, as loaded at server start"
                        : "disabled in this world") + ". Nothing was placed or registered.");
                List<String> inThisWorld = loaded.enabled() ? rules.against(loaded) : Collections.<String>emptyList();
                for (String missing : inThisWorld) {
                    lines.add("problem in this world: " + missing);
                }
                lines.add("placed in " + definitions.dimensions(loaded));
                if (!check.creaturePlaces.isEmpty()) {
                    lines.add("creature places " + check.creaturePlaces);
                }
                for (String p : check.problems) {
                    if (!inThisWorld.contains(p)) {
                        lines.add("problem: " + p);
                    }
                }
                for (String w : check.warnings) {
                    lines.add("note: " + w);
                }
                return lines;
            }
            default:
                throw new WrongUsageException(VALIDATE_USAGE);
        }
    }

    private List<String> checkExport(Exports exports, String name) throws CommandException {
        if (!exports.template(name).isFile()) {
            throw new CommandException("No export " + name + " in " + exports.folder() + ".");
        }
        Declarations sidecar;
        try {
            sidecar = exports.declarations(name);
        } catch (Exports.ExportException e) {
            sidecar = null;
        }
        return describe(Exports.id(name).toString(), DefinitionRegistry.checkFile(Exports.id(name), exports.files(), game), sidecar);
    }

    /**
     * The check's result as reply lines: the template's size and numbered declarations, then every
     * problem and note, then the verdict. Declarations come from the template when it loaded, or
     * from the sidecar as read on its own.
     */
    private static List<String> describe(String id, DefinitionRegistry.TemplateCheck check, @Nullable Declarations sidecar) {
        List<String> lines = new ArrayList<>();
        Template t = check.template;
        Declarations d = t != null ? t.declarations() : sidecar;
        lines.add("Template " + id + (t != null ? ": " + t.sizeX() + " by " + t.sizeY() + " by " + t.sizeZ() : "") + ".");
        if (d != null) {
            lines.add("ground level " + d.groundLevel());
            for (Marker m : d.markers()) {
                lines.add("marker " + m.name() + " at " + m.x() + "," + m.y() + "," + m.z() + " facing " + m.facingName());
            }
            for (CreaturePlace p : d.creatures()) {
                lines.add("creature place " + p);
            }
            for (int i = 0; i < d.access().size(); i++) {
                AccessVolume a = d.access().get(i);
                lines.add("access " + (i + 1) + " route " + a.route() + (a.support().isEmpty() ? "" : " support " + a.support()));
            }
            for (Door door : d.doors()) {
                lines.add("door " + door);
            }
            if (d.front() != Declarations.NO_FRONT) {
                lines.add("front " + Marker.FACING_NAMES.get(d.front()));
            }
            for (Declarations.Space space : Declarations.Space.values()) {
                List<Box> boxes = d.space(space).boxes();
                for (int i = 0; i < boxes.size(); i++) {
                    lines.add(space.key() + " " + (i + 1) + " " + boxes.get(i));
                }
            }
        }
        for (String p : check.problems) {
            lines.add("problem: " + p);
        }
        for (String n : check.notes) {
            lines.add("note: " + n);
        }
        lines.add(check.problems.isEmpty() ? "No problems: a structure type using it would load."
                : check.problems.size() + " problem(s): a structure type using it would be disabled.");
        return lines;
    }

    /** A name as the settings file can hold it: a wrong one would make the whole file unreadable. */
    static String word(String what, String name) throws CommandException {
        if (!Door.validWord(name)) {
            throw new CommandException(what + " named with lower-case letters, digits, _ . and -, at most 64 characters.");
        }
        return name;
    }

    private static Box box(ICommandSender sender, String[] args, int at) throws CommandException {
        BlockPos a = CommandBase.parseBlockPos(sender, args, at, false);
        BlockPos b = CommandBase.parseBlockPos(sender, args, at + 3, false);
        return Box.between(a.getX(), a.getY(), a.getZ(), b.getX(), b.getY(), b.getZ());
    }

    private static String name(String name) throws CommandException {
        if (!Exports.validName(name)) {
            throw new CommandException("An export name uses lower-case letters, digits, _ . and -, starting with a letter or digit, at most 64"
                    + " characters: " + name);
        }
        return name;
    }
}
