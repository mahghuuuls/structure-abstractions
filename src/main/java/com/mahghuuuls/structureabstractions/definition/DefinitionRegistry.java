package com.mahghuuuls.structureabstractions.definition;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.ToIntFunction;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import javax.annotation.Nullable;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mahghuuuls.structureabstractions.api.PieceFile;
import com.mahghuuuls.structureabstractions.api.RoomSet;
import com.mahghuuuls.structureabstractions.api.StructureRegistrationEvent;
import com.mahghuuuls.structureabstractions.api.StructureTypeSpec;
import com.mahghuuuls.structureabstractions.geometry.Box;
import com.mahghuuuls.structureabstractions.geometry.Rotation;
import com.mahghuuuls.structureabstractions.geometry.VolumeSet;

import net.minecraft.block.BlockFalling;
import net.minecraft.block.material.Material;
import net.minecraft.block.state.IBlockState;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.BlockPos;

/**
 * Collects structure type registrations, then loads and checks every type once registration
 * closes, and after them those of the structure files in the pack template folder. A type with
 * any problem is disabled with its reasons; the other types are unaffected. It reports what it finds through a {@link Report}; it does not log by itself.
 */
public final class DefinitionRegistry implements StructureRegistrationEvent.Registrar {

    /** Receives the registry's findings. */
    public interface Report {
        void info(String message);

        void warn(String message);

        void error(String message);
    }

    private static final Report SILENT = new Report() {
        @Override
        public void info(String message) {
        }

        @Override
        public void warn(String message) {
        }

        @Override
        public void error(String message) {
        }
    };

    /** What the name of a loot table in the pack template folder ends with. */
    private static final String LOOT_ENDING = ".loot.json";

    private final Report report;
    private final Map<ResourceLocation, StructureTypeSpec> registered = new LinkedHashMap<>();
    /** The ids that a structure file in the pack template folder registered, not a mod. */
    private final Set<ResourceLocation> fromFiles = new HashSet<>();
    /** Every file as it was at the start: the structure files, then the loot files. */
    private final List<FileState> files = new ArrayList<>();
    private final Map<ResourceLocation, String> lootFiles = new LinkedHashMap<>();
    /** The sound loot changes in the order of their files. */
    private final List<LootChange> lootChanges = new ArrayList<>();
    private final Map<ResourceLocation, StructureType> types = new LinkedHashMap<>();
    /** Every template of an enabled type, by where its file lies. */
    private final Map<Assembly.Source, Map<ResourceLocation, Template>> listed = new EnumMap<>(Assembly.Source.class);
    /** The templates that only a placement names; null for one that is not there or not sound. */
    private final Map<Assembly.Source, Map<ResourceLocation, Template>> unlisted = new EnumMap<>(Assembly.Source.class);
    private boolean closed;
    private DefinitionEnvironment env;
    private TemplateFiles jars;
    private PackTemplates packs;

    public DefinitionRegistry(Report report) {
        this.report = report;
    }

    @Override
    public void register(ResourceLocation id, StructureTypeSpec spec) {
        if (closed) {
            report.error("Structure type " + id + " was registered after registration closed; it is ignored. Register during StructureRegistrationEvent.");
            return;
        }
        if (id == null || spec == null) {
            report.error("A structure type registration without an id or spec was ignored.");
            return;
        }
        if (registered.containsKey(id)) {
            report.error("Structure type " + id + " is already registered; the second registration is ignored.");
            return;
        }
        registered.put(id, spec);
    }

    /** Closes registration, then loads and checks every registered type. Call once. */
    public void closeAndLoad(DefinitionEnvironment env, TemplateFiles jars, PackTemplates packs) {
        if (closed) {
            throw new IllegalStateException("registration is already closed");
        }
        closed = true;
        this.env = env;
        this.jars = jars;
        this.packs = packs;
        for (Map.Entry<ResourceLocation, StructureTypeSpec> entry : registered.entrySet()) {
            StructureType type = add(entry.getKey(), StructureFileReader.Result.ofCode(entry.getValue()));
            if (!type.enabled()) {
                report.warn("Structure type " + type.id() + " is disabled: " + shortList(type.disabledReasons()));
            }
        }
        List<PackFiles.Found> inFolder = PackFiles.all(packs, StructureFileReader.ENDING, LOOT_ENDING, LootChangeReader.ENDING);
        for (PackFiles.Found file : inFolder) {
            if (LOOT_ENDING.equals(file.ending) || LootChangeReader.ENDING.equals(file.ending)) {
                continue;
            }
            String refused = refused(file);
            if (refused != null) {
                report.warn((file.id == null ? "" : "Structure file ") + file.place + " " + refused);
                files.add(new FileState(file.name, file.id, Collections.singletonList(refused), Collections.<String>emptyList()));
            } else {
                fromFiles.add(file.id);
                StructureType type = add(file.id, StructureFileReader.read(file.id, packs, env));
                for (String problem : type.disabledReasons()) {
                    report.warn("Structure file " + file.place + ": " + problem);
                }
                files.add(new FileState(file.name, file.id, type.disabledReasons(), Collections.<String>emptyList()));
            }
        }
        for (PackFiles.Found file : inFolder) {
            if (!LOOT_ENDING.equals(file.ending)) {
                continue;
            }
            List<String> problems = new ArrayList<>();
            String table = lootTable(file, problems);
            FileState state = new FileState(file.name, file.id, problems, Collections.<String>emptyList());
            for (String problem : state.problems) {
                report.warn((file.id == null ? "" : "Loot file ") + file.place + (file.id == null ? " " : ": ") + problem);
            }
            if (table != null) {
                lootFiles.put(file.id, table);
            }
            files.add(state);
        }
        for (FileState file : lootChanges(inFolder, types::get, lootChanges)) {
            for (String problem : file.problems) {
                report.warn((file.id == null ? "" : "Loot change ") + new File(packs.folder(), file.name).getAbsolutePath() + (file.id == null ? " " : ": ") + problem);
            }
            for (String note : file.notes) {
                report.warn("Loot change " + file.name + ": " + note);
            }
            files.add(file);
        }
        for (StructureType type : types.values()) {
            if (type.enabled()) {
                idleMarkers(type, lootChanges).forEach(report::warn);
            }
        }
        report.info(summary());
    }

    /**
     * Reads every loot change file.
     *
     * @param types a structure type by its id, or null when there is none
     * @param sound gets the changes without a problem
     */
    private List<FileState> lootChanges(List<PackFiles.Found> inFolder, Function<ResourceLocation, StructureType> types, List<LootChange> sound) {
        List<FileState> states = new ArrayList<>();
        for (PackFiles.Found file : inFolder) {
            if (!LootChangeReader.ENDING.equals(file.ending)) {
                continue;
            }
            List<String> problems = new ArrayList<>();
            List<String> notes = new ArrayList<>();
            LootChange change = LootChangeReader.read(file, packs, types, sound, problems);
            if (change != null) {
                for (LootChange first : sound) {
                    String same = first.type.equals(change.type) ? LootChests.sameChest(first, change, types.apply(change.type).files()) : null;
                    if (same != null) {
                        notes.add(same);
                        break;
                    }
                }
                sound.add(change);
            }
            states.add(new FileState(file.name, file.id, problems, notes));
        }
        return states;
    }

    /** The loot changes for a type, in the order of their files. */
    public List<LootChange> lootChanges(ResourceLocation type) {
        return lootChanges.stream().filter(change -> change.type.equals(type)).collect(Collectors.toList());
    }

    /** A type as its files are now, without a word to anybody; null when no mod and no file registers it. */
    @Nullable
    private StructureType typeNow(ResourceLocation id, List<PackFiles.Found> inFolder) {
        if (registered.containsKey(id)) {
            return types.get(id);
        }
        if (inFolder.stream().noneMatch(f -> id.equals(f.id) && StructureFileReader.ENDING.equals(f.ending))) {
            return null;
        }
        return load(id, StructureFileReader.read(id, packs, env), SILENT);
    }

    /** The text of a loot file as the game takes it, or null when there is a problem. */
    @Nullable
    private String lootTable(PackFiles.Found file, List<String> problems) {
        if (file.id == null) {
            problems.add(file.problem);
        } else if (file.id.getPath().contains(".")) {
            problems.add("the game takes no loot table with a period in its name");
        }
        if (!problems.isEmpty()) {
            return null;
        }
        try (InputStream in = packs.open(file.id, LOOT_ENDING)) {
            JsonObject json = in == null ? null : StrictJson.read(in, problems);
            if (in == null) {
                problems.add("the file cannot be opened");
            }
            if (json == null || !problems.isEmpty() || !lootForm(json, problems)) {
                return null;
            }
            String text = json.toString();
            String problem = env.lootTableProblem(file.id, text);
            if (problem != null) {
                problems.add("the game cannot read it as a loot table: " + problem);
                return null;
            }
            return text;
        } catch (IOException | RuntimeException | LinkageError e) {
            // Other mods add parts to loot tables, and their code can fail in unexpected ways.
            problems.add("the file cannot be read: " + e);
            return null;
        }
    }

    /** Finds what the game would fail at while it reads the table or makes loot of it, or take for a table that gives nothing. */
    private static boolean lootForm(JsonObject table, List<String> problems) {
        if (!table.has("pools")) {
            problems.add("it has no \"pools\"; for chests that stay empty write \"pools\": []");
        }
        lootValue(table, problems);
        return problems.isEmpty();
    }

    /** The file has at most 64 levels, so this can call itself for each. */
    private static void lootValue(JsonElement value, List<String> problems) {
        if (value.isJsonObject()) {
            for (Map.Entry<String, JsonElement> part : value.getAsJsonObject().entrySet()) {
                if (part.getValue().isJsonNull()) {
                    // The game reads it, and most of them make it fail when it makes the loot. So none is taken.
                    problems.add(StrictJson.shown(part.getKey()) + " in it is null");
                } else {
                    lootValue(part.getValue(), problems);
                }
            }
        } else if (value.isJsonArray()) {
            for (JsonElement part : value.getAsJsonArray()) {
                if (part.isJsonNull()) {
                    problems.add("a list in it has the entry null");
                } else {
                    lootValue(part, problems);
                }
            }
        } else if (value.isJsonPrimitive() && value.getAsJsonPrimitive().isString() && CreatureData.depth(value.getAsString()) > CreatureData.MAX_DEPTH) {
            // Such as the tag of an item: the game's reader of it goes one call deeper for each level.
            problems.add("the text " + StrictJson.shown(value) + " in it is nested in more than " + CreatureData.MAX_DEPTH + " levels");
        }
    }

    /** The sound loot files as they were when the game started: the text of each by the name of its table. */
    public Map<ResourceLocation, String> lootFiles() {
        return Collections.unmodifiableMap(lootFiles);
    }

    /** Why a file cannot register a type whatever it says, to follow its name; or null. */
    @Nullable
    private String refused(PackFiles.Found file) {
        return file.id == null ? file.problem : !registered.containsKey(file.id) ? null
                : "is refused: a mod registers a structure type with the same id, " + file.id + "; the type of the mod stays as it is.";
    }

    /** Every file as it was when the game started: the structure files in the order of their names, then the loot files, then the loot changes. */
    public List<FileState> files() {
        return Collections.unmodifiableList(files);
    }

    /** Whether a loot file has the name of this table, sound or not. */
    public boolean isLootFile(ResourceLocation table) {
        return files.stream().anyMatch(file -> table.equals(file.id) && file.name.endsWith(LOOT_ENDING));
    }

    /** Whether a structure file registered this type, not a mod. */
    public boolean isFromFile(ResourceLocation id) {
        return fromFiles.contains(id);
    }

    /** The name of the structure file that registered the id, as the log and the commands show it. */
    public String fileOf(ResourceLocation id) {
        return files.stream().filter(f -> id.equals(f.id) && f.name.endsWith(StructureFileReader.ENDING)).map(f -> f.name).findFirst().orElse(id.toString());
    }

    /**
     * Checks the files as they lie in the folder now, those that came after the start
     * included, and changes nothing.
     *
     * @param one    the id of a type or a loot table, or the name of a file; null for every file
     * @param others whether the world, the game or a mod has a loot table; null when there is no world to look into
     */
    public List<FileState> checkFiles(@Nullable String one, @Nullable Predicate<ResourceLocation> others) {
        List<FileState> found = new ArrayList<>();
        List<FileState> loot = new ArrayList<>();
        List<PackFiles.Found> inFolder = PackFiles.all(packs, StructureFileReader.ENDING, LOOT_ENDING, LootChangeReader.ENDING);
        // All of them, because one can stand in the way of another.
        List<LootChange> changes = new ArrayList<>();
        List<FileState> ofChanges = changesNow(inFolder, changes);
        for (PackFiles.Found file : inFolder) {
            if (LootChangeReader.ENDING.equals(file.ending)) {
                continue;
            }
            if (one != null && !FileState.isCalled(one, file.name, file.id)) {
                continue;
            }
            if (LOOT_ENDING.equals(file.ending)) {
                List<String> problems = new ArrayList<>();
                lootTable(file, problems);
                loot.add(new FileState(file.name, file.id, problems, Collections.<String>emptyList()));
                continue;
            }
            String refused = refused(file);
            if (refused != null) {
                found.add(new FileState(file.name, file.id, Collections.singletonList(refused), Collections.<String>emptyList()));
            } else {
                TypeCheck check = check(file.id, StructureFileReader.read(file.id, packs, env), changes);
                String missing = check.loot == null ? null : missing(check.loot, inFolder, others);
                found.add(new FileState(file.name, file.id, missing == null ? check.problems : Collections.singletonList(missing), check.warnings));
            }
        }
        found.addAll(loot);
        for (FileState file : ofChanges) {
            if (one != null && !FileState.isCalled(one, file.name, file.id)) {
                continue;
            }
            String missing = changes.stream().filter(change -> change.file.equals(file.name)).findFirst().map(change -> missing(change.rule, inFolder, others)).orElse(null);
            found.add(missing == null ? file : new FileState(file.name, file.id, Collections.singletonList(missing), file.notes));
        }
        return found;
    }

    /**
     * Which tables of a rule are neither in the world, the game or a mod nor in a sound loot file as
     * the files are now, in words; null when none is missing.
     */
    @Nullable
    private String missing(LootRule rule, List<PackFiles.Found> inFolder, @Nullable Predicate<ResourceLocation> others) {
        return rule.missing(table -> others == null || others.test(table) || lootFiles(inFolder, table).anyMatch(file -> lootTable(file, new ArrayList<>()) != null),
                table -> lootFiles(inFolder, table).findAny().isPresent());
    }

    private static Stream<PackFiles.Found> lootFiles(List<PackFiles.Found> inFolder, ResourceLocation table) {
        return inFolder.stream().filter(file -> table.equals(file.id) && LOOT_ENDING.equals(file.ending));
    }

    /** Reads the loot changes and the types they are for as the files are now. */
    private List<FileState> changesNow(List<PackFiles.Found> inFolder, List<LootChange> sound) {
        Map<ResourceLocation, Optional<StructureType>> now = new HashMap<>();
        return lootChanges(inFolder, id -> now.computeIfAbsent(id, i -> Optional.ofNullable(typeNow(i, inFolder))).orElse(null), sound);
    }

    /**
     * Loads a type and keeps it, sound or not.
     *
     * @param problems what is already known to be wrong with it
     */
    private StructureType add(ResourceLocation id, StructureFileReader.Result given) {
        StructureType type;
        try {
            type = load(id, given, report);
            type.sources().forEach((file, template) -> list(BridgeSet.source(file), template));
        } catch (RuntimeException | LinkageError e) {
            // Another mod's block code can fail in unexpected ways; that disables only this type.
            List<String> reasons = new ArrayList<>(given.problems);
            reasons.add("loading failed: " + e);
            type = disabled(id, given.spec, reasons);
        }
        types.put(id, type);
        return type;
    }

    private static StructureType disabled(ResourceLocation id, StructureTypeSpec spec, List<String> reasons) {
        return new StructureType(id, spec, Collections.<Template>emptyList(), EnumSet.noneOf(Rotation.class), reasons);
    }

    private void list(Assembly.Source source, Template template) {
        listed.computeIfAbsent(source, s -> new HashMap<>()).put(template.id(), template);
    }

    /**
     * Reports what is wrong with the dimensions the enabled types name. Call when a server has
     * started: mods can add dimensions until then.
     */
    public void checkDimensions() {
        for (StructureType type : types()) {
            if (type.enabled()) {
                for (String warning : DimensionRule.warnings(type.id(), type.spec(), env)) {
                    report.warn(warning);
                }
            }
        }
    }

    /** The dimensions the type can be placed in, as text for people. */
    public String dimensions(StructureType type) {
        return DimensionRule.describe(type.spec(), env);
    }

    private static final int MAX_LISTED_REASONS = 10;

    /** The lowest y an underground range may start at, above the bedrock layers. */
    static final int LOWEST_UNDERGROUND_Y = 5;
    /** What an author may set for a way in. */
    private static final int SHORTEST_WAY = 4;
    private static final int LONGEST_WAY = 64;
    private static final int WIDEST_WAY = 5;
    private static final int LOWEST_WAY = 2;
    private static final int HIGHEST_WAY = 5;
    /** The highest block of the world. */
    static final int HIGHEST_Y = 255;

    private static String shortList(List<String> reasons) {
        if (reasons.size() <= MAX_LISTED_REASONS) {
            return String.join("; ", reasons);
        }
        return String.join("; ", reasons.subList(0, MAX_LISTED_REASONS)) + "; and " + (reasons.size() - MAX_LISTED_REASONS) + " more";
    }

    public boolean closed() {
        return closed;
    }

    /** Every registered type, enabled or not, in registration order. */
    public Collection<StructureType> types() {
        return Collections.unmodifiableCollection(types.values());
    }

    /**
     * The side of the widest land that one placement of an enabled type is decided on, in columns: its
     * structure with its slope and the longest way in out of any side; 0 when none is enabled.
     */
    public int widestLand() {
        int side = 0;
        for (StructureType type : types()) {
            side = type.enabled() ? Math.max(side, type.largestSide() + 2 * type.slopeWidth()
                    + 2 * Math.max(type.spec().longestCavePath(), type.spec().longestSurfacePath())) : side;
        }
        return side;
    }

    @Nullable
    public StructureType get(ResourceLocation id) {
        return types.get(id);
    }

    /** The registered template of a structure type, or null when the type or the template is not registered. */
    @Nullable
    public Template template(ResourceLocation type, ResourceLocation template) {
        StructureType t = types.get(type);
        if (t == null) {
            return null;
        }
        for (Template candidate : t.templates()) {
            if (candidate.id().equals(template)) {
                return candidate;
            }
        }
        return null;
    }

    /**
     * The template of a piece that a placement names: the one loaded with the types, or, when no
     * type lists it any more, its file as it was when first asked for in this server run. Null
     * when there is no sound file.
     */
    @Nullable
    public Template piece(Assembly.Piece piece) {
        Template known = listed.getOrDefault(piece.source(), Collections.<ResourceLocation, Template>emptyMap()).get(piece.template());
        if (known != null) {
            return known;
        }
        Map<ResourceLocation, Template> read = unlisted.computeIfAbsent(piece.source(), s -> new HashMap<>());
        if (!read.containsKey(piece.template())) {
            TemplateCheck check = checkTemplate(piece.template(), files(piece), env);
            if (check.template == null) {
                report.warn("The " + pieceFile(piece) + ", which a placement was built from, cannot be used: " + shortList(check.problems));
            }
            read.put(piece.template(), check.template);
        }
        return read.get(piece.template());
    }

    /** Whether the file of a piece is there. Does not read it, so it can still turn out not to be sound. */
    public boolean hasPiece(Assembly.Piece piece) {
        if (listed.getOrDefault(piece.source(), Collections.<ResourceLocation, Template>emptyMap()).containsKey(piece.template())) {
            return true;
        }
        try (InputStream file = files(piece).open(piece.template(), TemplateFiles.STRUCTURE)) {
            return file != null;
        } catch (IOException e) {
            return false;
        }
    }

    /** The file of a piece, as text for people. */
    public String pieceFile(Assembly.Piece piece) {
        return files(piece).name(piece.template(), TemplateFiles.STRUCTURE);
    }

    private TemplateFiles files(Assembly.Piece piece) {
        return piece.source() == Assembly.Source.PACK ? packs : jars;
    }

    /** Forgets the files read for placements only, so the next server run reads them again. */
    public void forgetUnlisted() {
        unlisted.clear();
    }

    /** What checking one template found: the template when usable, its problems and its notes. */
    public static final class TemplateCheck {
        @Nullable
        public final Template template;
        public final List<String> problems;
        public final List<String> notes;

        TemplateCheck(@Nullable Template template, List<String> problems, List<String> notes) {
            this.template = template;
            this.problems = problems;
            this.notes = notes;
        }
    }

    /**
     * Loads and checks one template exactly as registration does, the size limit included,
     * without registering anything. Registration itself uses this check. What arrives at its
     * creature places is not part of it; {@link #checkFile} looks at that too.
     */
    public static TemplateCheck checkTemplate(ResourceLocation id, TemplateFiles files, DefinitionEnvironment env) {
        String name = files.name(id, TemplateFiles.STRUCTURE);
        TemplateReader.Result result;
        try {
            result = TemplateReader.load(id, files, env);
        } catch (RuntimeException | LinkageError e) {
            // Another mod's block code can fail in unexpected ways.
            return new TemplateCheck(null, Collections.singletonList(name + " cannot be checked: " + e), Collections.<String>emptyList());
        }
        List<String> problems = new ArrayList<>(result.problems);
        if (result.template != null) {
            checkSize(files.name(id, TemplateFiles.STRUCTURE, TemplateFiles.SIDECAR), result.template, problems);
        }
        return new TemplateCheck(problems.isEmpty() ? result.template : null, problems, result.notes);
    }

    /** As {@link #checkTemplate}, with the creatures that the file itself gives to its places. */
    public static TemplateCheck checkFile(ResourceLocation id, TemplateFiles files, DefinitionEnvironment env) {
        TemplateCheck check = checkTemplate(id, files, env);
        if (check.template == null) {
            return check;
        }
        List<String> problems = new ArrayList<>();
        List<String> notes = new ArrayList<>(check.notes);
        for (CreaturePlace p : check.template.declarations().creatures()) {
            if (p.declared() == null) {
                notes.add("creature place " + p.name() + " has no creatures in its file; a structure type can use it only when the code of its mod gives them");
            } else {
                CreatureContents.check("creature place " + p.name(), p.declared(), env, problems, notes::add, notes::add);
            }
        }
        return new TemplateCheck(problems.isEmpty() ? check.template : null, problems, notes);
    }

    /** What checking a registered structure type again found: its problems and its warnings. */
    public static final class TypeCheck {
        public final List<String> problems;
        public final List<String> warnings;
        /** The names of its creature places. */
        public final Set<String> creaturePlaces;
        /** Its own loot rule when it has no problem; null when it has none. */
        @Nullable
        private final LootRule loot;

        private TypeCheck(List<String> problems, List<String> warnings, Set<String> creaturePlaces, @Nullable LootRule loot) {
            this.loot = loot;
            this.creaturePlaces = creaturePlaces;
            this.problems = problems;
            this.warnings = warnings;
        }
    }

    /**
     * Checks a registered structure type again as registration did, each of its templates and
     * its structure file included, with the files as they are now, and changes nothing: the registered type
     * stays as it was loaded, and the findings go to the result, not to the registry's report.
     *
     * @param others whether the world, the game or a mod has a loot table; null when there is no world to look into
     * @return the findings, or null when no type of that id was registered
     */
    @Nullable
    public TypeCheck validate(ResourceLocation id, @Nullable Predicate<ResourceLocation> others) {
        StructureTypeSpec spec = registered.get(id);
        if (spec == null && !fromFiles.contains(id)) {
            return null;
        }
        List<LootChange> changes = new ArrayList<>();
        List<PackFiles.Found> inFolder = PackFiles.all(packs, StructureFileReader.ENDING, LOOT_ENDING, LootChangeReader.ENDING);
        changesNow(inFolder, changes);
        TypeCheck check = check(id, spec == null ? StructureFileReader.read(id, packs, env) : StructureFileReader.Result.ofCode(spec), changes);
        String missing = check.loot == null ? null : missing(check.loot, inFolder, others);
        return missing == null ? check : new TypeCheck(Collections.singletonList(missing), check.warnings, check.creaturePlaces, check.loot);
    }

    /** Loads a type for its findings only. */
    private TypeCheck check(ResourceLocation id, StructureFileReader.Result given, List<LootChange> changes) {
        List<String> warnings = new ArrayList<>();
        Report collect = new Report() {
            @Override
            public void info(String message) {
                warnings.add(message);
            }

            @Override
            public void warn(String message) {
                warnings.add(message);
            }

            @Override
            public void error(String message) {
                warnings.add(message);
            }
        };
        List<String> problems;
        Set<String> creaturePlaces = Collections.emptySet();
        LootRule loot = null;
        try {
            StructureType type = load(id, given, collect);
            problems = type.disabledReasons();
            if (type.enabled()) {
                warnings.addAll(idleMarkers(type, changes));
                loot = type.loot();
            }
            creaturePlaces = type.creatures().names();
        } catch (RuntimeException | LinkageError e) {
            problems = new ArrayList<>(given.problems);
            problems.add("loading failed: " + e);
        }
        warnings.addAll(DimensionRule.warnings(id, given.spec, env));
        return new TypeCheck(problems, warnings, creaturePlaces, loot);
    }

    /** Makes the type of these settings. With any problem it is disabled. */
    private StructureType load(ResourceLocation id, StructureFileReader.Result given, Report report) {
        StructureTypeSpec spec = given.spec;
        List<String> reasons = given.problems;
        if (!given.known) {
            return disabled(id, spec, StructureFileReader.named(reasons));
        }
        if (!given.wrongBuilding) {
            checkBuilding(spec, reasons);
        }
        CreatureContents.Loading creatures = new CreatureContents.Loading(env, spec.creatures(), reasons, line -> report.warn("Structure type " + id + ": " + line),
                line -> report.info("Structure type " + id + ": " + line));
        StructureType type = load(id, spec, reasons, creatures, report);
        creatures.warnUnused();
        if (!type.enabled()) {
            // Only a file has a limit for its problems: a mod author gets every one.
            boolean tooMany = !registered.containsKey(id) && StructureFileReader.enough(type.disabledReasons());
            return tooMany ? disabled(id, spec, StructureFileReader.named(type.disabledReasons())) : type;
        }
        List<String> wrong = given.loot == null ? Collections.<String>emptyList() : LootChests.problems(given.loot, type.files());
        if (!wrong.isEmpty()) {
            return disabled(id, spec, StructureFileReader.named(wrong));
        }
        warnMarkerHandlers(id, spec, type.files(), report);
        return type.withLoot(given.loot);
    }

    private StructureType load(ResourceLocation id, StructureTypeSpec spec, List<String> reasons, CreatureContents.Loading creatures, Report report) {
        checkSpec(spec, reasons);
        warnUnknownNames(id, spec, env, report);

        Set<Rotation> rotations = EnumSet.noneOf(Rotation.class);
        for (net.minecraft.util.Rotation r : spec.rotations()) {
            rotations.add(Rotations.fromMinecraft(r));
        }

        if (!spec.bridgePieces().isEmpty()) {
            BridgeSet bridge = bridge(id, spec, reasons, creatures, report);
            if (reasons.isEmpty()) {
                return withCreatures(new StructureType(id, spec, bridge, rotations), creatures, report);
            }
            return new StructureType(id, spec, Collections.<Template>emptyList(), rotations, reasons);
        }
        if (spec.randomRooms() != null) {
            LoadedRooms rooms = rooms(id, spec, spec.randomRooms(), reasons, creatures, report);
            if (reasons.isEmpty()) {
                return withCreatures(new StructureType(id, spec, rooms, rotations), creatures, report);
            }
            return new StructureType(id, spec, Collections.<Template>emptyList(), rotations, reasons);
        }
        List<Template> templates = new ArrayList<>();
        // A name that stands more than once is chosen more often, but is one building.
        Map<ResourceLocation, List<Template>> loaded = new HashMap<>();
        for (ResourceLocation template : spec.templates()) {
            templates.addAll(loaded.computeIfAbsent(template, t -> loadTemplate(id, spec, t, jars, reasons, creatures, report)));
        }
        Set<ResourceLocation> inJars = new HashSet<>(spec.templates());
        Set<ResourceLocation> inBoth = new HashSet<>();
        for (ResourceLocation template : spec.packTemplates()) {
            if (loaded.containsKey(template) && !inJars.contains(template)) {
                templates.addAll(loaded.get(template));
                continue;
            }
            String wrong = PackTemplates.nameProblem(template);
            if (wrong != null) {
                reasons.add(wrong);
            } else if (inJars.contains(template)) {
                // Placements are recorded with the template's name, which must mean one file.
                if (inBoth.add(template)) {
                    reasons.add("template " + template + " is given both as a template in a jar and as a pack template");
                }
            } else {
                loaded.put(template, loadTemplate(id, spec, template, packs, reasons, creatures, report));
                templates.addAll(loaded.get(template));
            }
        }
        if (!reasons.isEmpty()) {
            return new StructureType(id, spec, Collections.<Template>emptyList(), rotations, reasons);
        }
        StructureType type = withCreatures(new StructureType(id, spec, templates, rotations, reasons), creatures, report);
        String tooWide = slopeTooWide(type);
        return tooWide == null ? type : new StructureType(id, spec, Collections.<Template>emptyList(), rotations, Collections.singletonList(tooWide));
    }

    /** With more living creatures than this in one structure its author is warned. */
    private static final int MANY_CREATURES = 100;

    /** The last step for a sound type: the contents of its creature places, and what its author should know. */
    private static StructureType withCreatures(StructureType type, CreatureContents.Loading creatures, Report report) {
        StructureType whole = type.withCreatures(creatures.done());
        warnLoaded(whole, report);
        return whole;
    }

    /** What the author of a type that can be built should know. */
    private static void warnLoaded(StructureType type, Report report) {
        if (type.mostCreatures() > MANY_CREATURES) {
            report.warn("Structure type " + type.id() + " can have up to " + type.mostCreatures() + " living creatures at a time in one structure; more than "
                    + MANY_CREATURES + " can slow a server down.");
        }
        warnUnusedSettings(type.id(), type.spec(), report);
        if (type.spec().chance() == 0 && !type.spec().onlyOnRequest()) {
            report.info("Structure type " + type.id() + " has chance 0, so world generation never places it; only a request of a mod or a test placement does.");
        }
    }

    /** Loads and checks the pieces of a bridge; null when a reason was added. */
    @Nullable
    private BridgeSet bridge(ResourceLocation type, StructureTypeSpec spec, List<String> reasons, CreatureContents.Loading creatures, Report report) {
        if (!spec.templates().isEmpty() || !spec.packTemplates().isEmpty()) {
            reasons.add("it has both templates and the pieces of a bridge; a type has either templates or pieces");
        }
        if (spec.placementMode() != StructureTypeSpec.PlacementMode.BRIDGE) {
            reasons.add("it has the pieces of a bridge, but its placement mode is " + spec.placementMode() + "; a bridge has a placement mode of its own");
        }
        if (spec.mostMiddles() < 1) {
            reasons.add("bridge of at most " + spec.mostMiddles() + " middles is not possible; it needs 1 or more");
        }
        if (spec.longestBridge() < 1 || spec.longestBridge() > StructureType.MAX_SIZE) {
            reasons.add("bridgeLength " + spec.longestBridge() + " is outside 1 to " + StructureType.MAX_SIZE);
        }
        if (spec.randomRooms() != null) {
            reasons.add("it has both the pieces of a bridge and random rooms; a type has either of them");
        }
        Map<PieceFile, Template> loaded = pieces(type, spec.bridgePieces(), reasons, creatures, report);
        if (!reasons.isEmpty()) {
            return null;
        }
        List<Template> pieces = new ArrayList<>();
        for (PieceFile file : spec.bridgePieces()) {
            pieces.add(loaded.get(file));
        }
        same("width", "wide", spec.bridgePieces(), pieces, Template::sizeX, reasons);
        same("ground level", "at level", spec.bridgePieces(), pieces, t -> t.declarations().groundLevel(), reasons);
        int ends = pieces.get(0).sizeZ() + pieces.get(2).sizeZ();
        int room = (spec.longestBridge() - ends) / pieces.get(1).sizeZ();
        if (spec.longestBridge() < ends + pieces.get(1).sizeZ()) {
            reasons.add("bridge is " + (ends + pieces.get(1).sizeZ()) + " blocks long with one middle; bridgeLength allows " + spec.longestBridge());
        }
        if (!reasons.isEmpty()) {
            return null;
        }
        BridgeSet bridge = new BridgeSet(spec.bridgePieces(), pieces, Math.min(spec.mostMiddles(), room));
        checkSize("its longest bridge", bridge.longest(), reasons);
        return bridge;
    }

    /** Loads and checks the files of pieces, each once; one that is not sound adds a reason and is null. */
    private Map<PieceFile, Template> pieces(ResourceLocation type, Collection<PieceFile> files, List<String> reasons, CreatureContents.Loading creatures, Report report) {
        Map<PieceFile, Template> loaded = new LinkedHashMap<>();
        for (PieceFile file : new LinkedHashSet<>(files)) {
            String wrong = file.isPack() ? PackTemplates.nameProblem(file.template()) : null;
            if (wrong != null) {
                reasons.add(wrong);
                continue;
            }
            TemplateCheck check = checkTemplate(file.template(), file.isPack() ? packs : jars, env);
            reasons.addAll(check.problems);
            for (String note : check.notes) {
                report.warn("Structure type " + type + ": " + note);
            }
            loaded.put(file, check.template);
            if (check.template != null) {
                creatures.add(file, check.template);
            }
        }
        return loaded;
    }

    /** How many seeds a set of rooms is tried with when it is registered. */
    static final int TEST_SEEDS = 200;
    private static final int HIGHEST_WEIGHT = 1_000_000;

    /** Loads and checks random rooms; null when a reason was added. */
    @Nullable
    private LoadedRooms rooms(ResourceLocation type, StructureTypeSpec spec, RoomSet set, List<String> reasons, CreatureContents.Loading creatures, Report report) {
        if (!spec.templates().isEmpty() || !spec.packTemplates().isEmpty()) {
            reasons.add("it has both templates and random rooms; a type has either templates or pieces");
        }
        if (spec.placementMode() != StructureTypeSpec.PlacementMode.UNDERGROUND) {
            reasons.add("randomRooms needs underground, but its placement mode is " + spec.placementMode() + "; random rooms stand underground only");
        }
        checkNumbers(set, reasons);
        List<PieceFile> files = new ArrayList<>();
        files.add(set.start());
        for (RoomSet.Room room : set.rooms()) {
            files.add(room.file());
        }
        Map<PieceFile, Template> loaded = pieces(type, files, reasons, creatures, report);
        if (!reasons.isEmpty()) {
            return null;
        }
        String start = pieceName(set.start());
        checkUnderground(start, spec, loaded.get(set.start()), reasons);
        checkWays(start, spec, loaded.get(set.start()), reasons);
        if (asksForWay(spec) && set.width() + Math.max(spec.longestCavePath(), spec.longestSurfacePath()) > StructureType.MAX_SIZE) {
            reasons.add("randomRooms up to " + set.width() + " wide with a way in of " + Math.max(spec.longestCavePath(), spec.longestSurfacePath()) + " blocks can take more than "
                    + StructureType.MAX_SIZE + " columns; make the largest width or the way smaller");
        }
        int height = spec.undergroundMaxY() - spec.undergroundMinY() + 1;
        height = set.height() == 0 ? height : Math.min(height, set.height());
        for (Map.Entry<PieceFile, Template> room : loaded.entrySet()) {
            checkRoom(pieceName(room.getKey()), set, height, room.getValue(), reasons);
        }
        checkDoors(set, loaded, reasons);
        if (!reasons.isEmpty()) {
            return null;
        }
        LoadedRooms rooms = new LoadedRooms(set, loaded, height, asksForWay(spec) ? spec.wayWidth() : 0);
        String wrong = rooms.wrongRoom();
        if (wrong != null) {
            reasons.add(wrong);
            return null;
        }
        int none = rooms.without(TEST_SEEDS);
        if (none == TEST_SEEDS) {
            reasons.add("its rooms could not be arranged with any of " + TEST_SEEDS + " test seeds; more doors, fewer rooms or a larger size can help");
        } else if (none > TEST_SEEDS / 2) {
            report.warn("Structure type " + type + ": its rooms could not be arranged with " + none + " of " + TEST_SEEDS
                    + " test seeds, so that share of its spots is refused; more doors, fewer rooms or a larger size can help.");
        }
        return rooms;
    }

    private String pieceName(PieceFile file) {
        return (file.isPack() ? packs : jars).name(file.template(), TemplateFiles.STRUCTURE);
    }

    private static void checkNumbers(RoomSet set, List<String> reasons) {
        if (set.leastRooms() < 1 || set.leastRooms() > set.mostRooms() || set.mostRooms() > RoomSet.MOST_ROOMS) {
            reasons.add("randomRooms with a number of rooms from " + set.leastRooms() + " to " + set.mostRooms() + " is not possible; it must lie within 1 to " + RoomSet.MOST_ROOMS);
        }
        if (set.width() < 1 || set.width() > StructureType.MAX_SIZE) {
            reasons.add("randomRooms with a largest width of " + set.width() + " is outside 1 to " + StructureType.MAX_SIZE);
        }
        if (set.height() < 0) {
            reasons.add("randomRooms with a largest height of " + set.height() + " is negative; 0 or more is allowed");
        }
        if (set.rooms().isEmpty()) {
            reasons.add("randomRooms has a start room only; add rooms to choose from");
        }
        long required = 1;
        for (RoomSet.Room room : set.rooms()) {
            if (room.weight() < 1 || room.weight() > HIGHEST_WEIGHT) {
                reasons.add("randomRooms has the room " + room.file() + " with weight " + room.weight() + "; it must be 1 to " + HIGHEST_WEIGHT);
            }
            if (room.least() < 0 || room.most() < 1 || room.least() > room.most()) {
                reasons.add("randomRooms has the room " + room.file() + ", wanted from " + room.least() + " to " + room.most() + " times, which is not possible");
            }
            required += Math.max(0, room.least());
        }
        if (required > set.mostRooms()) {
            reasons.add("its start room and the smallest numbers of its rooms make " + required + " rooms; the most allowed is " + set.mostRooms());
        }
    }

    /** What one room must be: small enough for the set. That nothing it declares lies outside its template was checked with its file. */
    private static void checkRoom(String name, RoomSet set, int height, Template room, List<String> reasons) {
        if (room.sizeX() > set.width() || room.sizeZ() > set.width() || room.sizeY() > height) {
            reasons.add(name + " is " + room.sizeX() + " by " + room.sizeZ() + " and " + room.sizeY() + " high; the largest size of the whole structure is "
                    + set.width() + " by " + set.width() + " and " + height + " high");
        }
    }

    /** Every door must be able to join one of another room, and every room must be within reach of the start room. */
    private void checkDoors(RoomSet set, Map<PieceFile, Template> loaded, List<String> reasons) {
        for (Map.Entry<PieceFile, Template> room : loaded.entrySet()) {
            for (Door door : room.getValue().declarations().doors()) {
                if (RoomLayout.joins(door) && !joinsAny(room.getKey(), door, set, loaded)) {
                    reasons.add("door " + door.name() + " of " + pieceName(room.getKey()) + " joins no door of another room: none has the kind "
                            + door.kind() + " and is " + Math.max(door.cells().sizeX(), door.cells().sizeZ()) + " wide and " + door.cells().sizeY() + " high");
                }
            }
        }
        if (!reasons.isEmpty()) {
            return;
        }
        Set<PieceFile> reached = new LinkedHashSet<>(Collections.singleton(set.start()));
        boolean more = true;
        while (more) {
            more = false;
            for (RoomSet.Room room : set.rooms()) {
                if (!reached.contains(room.file()) && reached.stream().anyMatch(r -> joinable(loaded.get(r), loaded.get(room.file())))) {
                    more = reached.add(room.file());
                }
            }
        }
        for (RoomSet.Room room : set.rooms()) {
            if (!reached.contains(room.file())) {
                reasons.add(pieceName(room.file()) + " can never be joined, directly or through other rooms, to the start room");
            }
        }
    }

    private static boolean joinsAny(PieceFile of, Door door, RoomSet set, Map<PieceFile, Template> loaded) {
        List<Template> others = new ArrayList<>();
        if (!of.equals(set.start())) {
            others.add(loaded.get(set.start()));
        }
        for (RoomSet.Room room : set.rooms()) {
            // A second copy of a room is another room too.
            if (!room.file().equals(of) || room.most() > 1 || of.equals(set.start())) {
                others.add(loaded.get(room.file()));
            }
        }
        return others.stream().anyMatch(other -> other.declarations().doors().stream().anyMatch(d -> RoomLayout.fit(door, d)));
    }

    private static boolean joinable(Template a, Template b) {
        return a.declarations().doors().stream().anyMatch(d -> b.declarations().doors().stream().anyMatch(o -> RoomLayout.fit(d, o)));
    }

    /** Adds a reason when the pieces of a bridge do not agree in the number. */
    private static void same(String what, String unit, List<PieceFile> files, List<Template> pieces, ToIntFunction<Template> number, List<String> reasons) {
        List<String> each = new ArrayList<>();
        Set<Integer> found = new HashSet<>();
        for (int i = 0; i < pieces.size(); i++) {
            int n = number.applyAsInt(pieces.get(i));
            found.add(n);
            each.add(files.get(i) + " is " + unit + " " + n);
        }
        if (found.size() > 1) {
            reasons.add("the pieces of a bridge need the same " + what + ", but " + String.join(", ", each));
        }
    }

    /** Why the type is too wide with its slope, or null. */
    @Nullable
    private static String slopeTooWide(StructureType type) {
        int side = type.largestSide() + 2 * type.slopeWidth();
        return type.slopeWidth() == 0 || side <= StructureType.MAX_SIZE ? null : "its largest template is " + type.largestSide() + " columns wide, with a soft slope of "
                + type.slopeWidth() + " columns around it " + side + "; the limit is " + StructureType.MAX_SIZE;
    }

    /** @return the template, or nothing when it cannot be read */
    private List<Template> loadTemplate(ResourceLocation type, StructureTypeSpec spec, ResourceLocation id, TemplateFiles files, List<String> reasons,
                                        CreatureContents.Loading creatures, Report report) {
        TemplateCheck check = checkTemplate(id, files, env);
        reasons.addAll(check.problems);
        for (String note : check.notes) {
            report.warn("Structure type " + type + ": " + note);
        }
        if (check.template != null) {
            creatures.add(files == packs ? PieceFile.pack(id) : PieceFile.jar(id), check.template);
            checkUnderground(files.name(id, TemplateFiles.STRUCTURE), spec, check.template, reasons);
            checkWays(files.name(id, TemplateFiles.STRUCTURE, TemplateFiles.SIDECAR), spec, check.template, reasons);
            checkSky(files.name(id, TemplateFiles.STRUCTURE), spec, check.template, reasons);
            checkCaveFloor(files.name(id, TemplateFiles.STRUCTURE), spec, check.template, reasons);
            checkCeiling(files.name(id, TemplateFiles.STRUCTURE), spec, check.template, reasons);
            checkFront(files.name(id, TemplateFiles.STRUCTURE, TemplateFiles.SIDECAR), spec, check.template, reasons);
            checkInWater(type, files.name(id, TemplateFiles.STRUCTURE), spec, check.template, reasons, report);
        }
        return check.template == null ? Collections.<Template>emptyList() : Collections.singletonList(check.template);
    }

    private static void checkBuilding(StructureTypeSpec spec, List<String> reasons) {
        if (spec.templates().isEmpty() && spec.packTemplates().isEmpty() && spec.bridgePieces().isEmpty() && spec.randomRooms() == null) {
            reasons.add("no template given; it needs \"template\", \"packTemplate\", \"bridge\" or \"randomRooms\"");
        }
    }

    /** Follows a range whose first number is higher than its second. */
    private static final String EMPTY = " is empty; the first number must not be higher than the second";

    private static String shallow(StructureTypeSpec spec) {
        return "waterDepth " + spec.minWaterDepth() + " to " + spec.maxWaterDepth() + " is not possible; its first number must be 1 or more";
    }

    private static void checkSpec(StructureTypeSpec spec, List<String> reasons) {
        if (!(spec.chance() >= 0 && spec.chance() <= 1)) {
            reasons.add("chance " + spec.chance() + " is outside 0 to 1");
        }
        if (spec.spacing() < 0) {
            reasons.add("spacing " + spec.spacing() + " is negative; 0 or more is allowed");
        }
        if (spec.occurrenceLimit() < 0) {
            reasons.add("occurrenceLimit " + spec.occurrenceLimit() + " is negative; 0 or more is allowed");
        }
        if (spec.limitScope() == null) {
            reasons.add("occurrenceLimit has no scope");
        }
        if (spec.biomeCheck() == null) {
            reasons.add("biomeCheck has no value");
        }
        if (spec.maxGroundVariation() < 0) {
            reasons.add("maxGroundVariation " + spec.maxGroundVariation() + " is negative; 0 or more is allowed");
        }
        if (spec.foundationDepth() < 0) {
            reasons.add("foundationDepth " + spec.foundationDepth() + " is negative; 0 or more is allowed");
        }
        if (spec.rotations().isEmpty()) {
            reasons.add("rotations names no turn, so the structure could never stand; name one or more, or leave it out");
        }
        if (spec.placementMode() == null) {
            reasons.add("placement mode is missing");
        } else if (spec.placementMode() == StructureTypeSpec.PlacementMode.UNDERGROUND) {
            if (spec.randomRooms() != null && spec.undergroundMinY() == 0 && spec.undergroundMaxY() == 0) {
                reasons.add("randomRooms needs \"underground\" too, the lowest and the highest y of the rooms, such as 10 to 50");
            } else if (spec.undergroundMinY() < LOWEST_UNDERGROUND_Y) {
                reasons.add("underground range y " + spec.undergroundMinY() + " to " + spec.undergroundMaxY() + " starts below y " + LOWEST_UNDERGROUND_Y);
            } else if (spec.undergroundMinY() > spec.undergroundMaxY()) {
                reasons.add("underground range y " + spec.undergroundMinY() + " to " + spec.undergroundMaxY() + EMPTY);
            }
            if (spec.undergroundShell() < 0) {
                reasons.add("undergroundShell " + spec.undergroundShell() + " is negative; 0 or more is allowed");
            }
            if (spec.undergroundCover() < 0) {
                reasons.add("undergroundCover " + spec.undergroundCover() + " is negative; 0 or more is allowed");
            }
            checkWaySettings(spec, reasons);
        } else if (spec.placementMode() == StructureTypeSpec.PlacementMode.SURFACE || spec.placementMode() == StructureTypeSpec.PlacementMode.CAVE_FLOOR) {
            String range = floorRange(spec);
            if (range != null) {
                reasons.add(range);
            }
        } else if (spec.placementMode() == StructureTypeSpec.PlacementMode.SKY) {
            String range = skyRange(spec);
            if (range != null) {
                reasons.add(range);
            }
            if (spec.skyFreeDistance() < 1) {
                reasons.add("skyFreeDistance " + spec.skyFreeDistance() + " is less than 1");
            }
        } else if (spec.placementMode() == StructureTypeSpec.PlacementMode.CEILING) {
            String range = ceilingRange(spec);
            if (range != null) {
                reasons.add(range);
            }
            if (spec.ceilingFreeDistance() < 1) {
                reasons.add("ceilingFreeDistance " + spec.ceilingFreeDistance() + " is less than 1");
            }
        } else if (spec.placementMode() == StructureTypeSpec.PlacementMode.SHIP || spec.placementMode() == StructureTypeSpec.PlacementMode.COAST) {
            if (spec.minWaterDepth() < 1) {
                reasons.add(shallow(spec));
            }
        } else if (spec.placementMode() == StructureTypeSpec.PlacementMode.ISLAND) {
            if (spec.minWaterDepth() < 1) {
                reasons.add(shallow(spec));
            } else if (spec.minWaterDepth() > spec.maxWaterDepth()) {
                reasons.add("waterDepth " + spec.minWaterDepth() + " to " + spec.maxWaterDepth() + EMPTY);
            }
            if (spec.islandFill() == null) {
                reasons.add("islandFill has no block");
            } else if (!fullBlock(spec.islandFill())) {
                reasons.add("islandFill " + spec.islandFill() + " is not a full solid block without saved data");
            }
        }
        for (Map.Entry<String, ?> handler : spec.markerHandlers().entrySet()) {
            if (handler.getValue() == null) {
                reasons.add("marker " + handler.getKey() + " has no handler");
            }
        }
    }

    private static final int MOST_UNKNOWN_NAMES = 20;

    /** The lines about names that nothing has: all of them, or the first and one that says there are more. */
    static List<String> firstNames(ResourceLocation id, List<String> lines) {
        if (lines.size() <= MOST_UNKNOWN_NAMES) {
            return lines;
        }
        List<String> first = new ArrayList<>(lines.subList(0, MOST_UNKNOWN_NAMES));
        first.add("Structure type " + id + " names " + (lines.size() - MOST_UNKNOWN_NAMES) + " more that have no effect.");
        return first;
    }

    private static void warnUnknownNames(ResourceLocation id, StructureTypeSpec spec, DefinitionEnvironment env, Report report) {
        List<String> unknown = new ArrayList<>();
        Set<ResourceLocation> biomes = new LinkedHashSet<>(spec.allowedBiomes());
        biomes.addAll(spec.deniedBiomes());
        for (ResourceLocation biome : biomes) {
            if (!env.biomeExists(biome)) {
                unknown.add("Structure type " + id + " names biome " + biome + ", which is not registered; the name has no effect.");
            }
        }
        Set<String> typeNames = new LinkedHashSet<>(spec.allowedBiomeTypes());
        typeNames.addAll(spec.deniedBiomeTypes());
        for (String name : typeNames) {
            if (!env.biomeTypeExists(name)) {
                unknown.add("Structure type " + id + " names biome type " + name + ", which does not exist; the name has no effect.");
            }
        }
        firstNames(id, unknown).forEach(report::warn);
    }

    /**
     * A placement's structure space, terrain-change space and entrance protection must fit inside
     * {@value StructureType#MAX_SIZE} by {@value StructureType#MAX_SIZE} columns. Template air
     * outside them is never written, so it does not count. A quarter turn only swaps width and
     * length, so one check covers every rotation.
     */
    private static void checkSize(String name, Template template, List<String> reasons) {
        Box extent = template.extent();
        if (extent.sizeX() > StructureType.MAX_SIZE || extent.sizeZ() > StructureType.MAX_SIZE) {
            reasons.add(name + " occupies, changes or protects " + extent.sizeX() + " by " + extent.sizeZ()
                    + " columns; the limit is " + StructureType.MAX_SIZE + " by " + StructureType.MAX_SIZE + " in every rotation");
        }
    }

    /**
     * An underground template must fit its type's range at some height: its whole height from the
     * range's lowest y up to its highest y, and the cover above it inside the world. A range that
     * is empty or starts too low is refused by the spec check, so it is not checked again here.
     */
    private static void checkUnderground(String name, StructureTypeSpec spec, Template template, List<String> reasons) {
        if (spec.placementMode() != StructureTypeSpec.PlacementMode.UNDERGROUND || spec.undergroundShell() < 0 || spec.undergroundCover() < 0
                || spec.undergroundMinY() < LOWEST_UNDERGROUND_Y || spec.undergroundMinY() > spec.undergroundMaxY()) {
            return;
        }
        int highestBase = spec.undergroundMaxY() - template.sizeY() + 1;
        if (spec.undergroundMinY() > highestBase) {
            reasons.add(name + " is " + template.sizeY() + " blocks high and does not fit underground range y "
                    + spec.undergroundMinY() + " to " + spec.undergroundMaxY());
        } else if (spec.undergroundMaxY() + spec.undergroundCover() > HIGHEST_Y) {
            reasons.add("underground range y " + spec.undergroundMinY() + " to " + spec.undergroundMaxY() + " with a cover of "
                    + spec.undergroundCover() + " reaches above the world's top, y " + HIGHEST_Y);
        }
    }

    /**
     * A sky template must stay at or below the highest block of the world at the lowest height of
     * its type's range. A range that is empty or outside the world is refused by the spec check,
     * so it is not checked again here.
     */
    private static void checkSky(String name, StructureTypeSpec spec, Template template, List<String> reasons) {
        if (spec.placementMode() == StructureTypeSpec.PlacementMode.SKY && skyRange(spec) == null
                && spec.skyMinY() + template.sizeY() - 1 > HIGHEST_Y) {
            reasons.add(name + " is " + template.sizeY() + " blocks high and at the lowest height of sky range y " + spec.skyMinY() + " to "
                    + spec.skyMaxY() + " reaches above the world's top, y " + HIGHEST_Y);
        }
    }

    private static void checkWaySettings(StructureTypeSpec spec, List<String> reasons) {
        if (!asksForWay(spec)) {
            return;
        }
        if (!soundLength(spec.longestCavePath())) {
            reasons.add("cavePath " + spec.longestCavePath() + " is outside " + SHORTEST_WAY + " to " + LONGEST_WAY);
        }
        if (!soundLength(spec.longestSurfacePath())) {
            reasons.add("surfacePath " + spec.longestSurfacePath() + " is outside " + SHORTEST_WAY + " to " + LONGEST_WAY);
        }
        if (spec.wayWidth() < 1 || spec.wayWidth() > WIDEST_WAY || spec.wayHeight() < LOWEST_WAY || spec.wayHeight() > HIGHEST_WAY) {
            reasons.add("waySize " + spec.wayWidth() + " wide and " + spec.wayHeight() + " high is outside 1 to " + WIDEST_WAY + " wide and "
                    + LOWEST_WAY + " to " + HIGHEST_WAY + " high");
        }
        if (spec.wayLining() != null && !fullBlock(spec.wayLining())) {
            reasons.add("wayLining " + spec.wayLining() + " is not a full solid block without saved data");
        } else if (spec.wayLining() != null && spec.wayLining().getBlock() instanceof BlockFalling) {
            reasons.add("wayLining " + spec.wayLining() + " falls down, so it cannot be a roof");
        }
    }

    private static boolean asksForWay(StructureTypeSpec spec) {
        return spec.longestCavePath() != 0 || spec.longestSurfacePath() != 0;
    }

    /** Whether the longest way of a kind is in its range, or 0 for a kind that is not allowed. */
    private static boolean soundLength(int longest) {
        return longest == 0 || longest >= SHORTEST_WAY && longest <= LONGEST_WAY;
    }

    /** The template's own water or lava beside the door would run into the way. */
    private static void checkDry(String name, StructureTypeSpec spec, Template template, Door door, Box whole, List<String> reasons) {
        Box step = door.lane(whole, Math.max(1, spec.wayWidth()), 1);
        // A way that cannot lie in the middle of its door lies one block further on in some turns; asked for every type, also one that is never turned.
        boolean alongX = door.side(whole) % 2 == 1;
        int further = Math.floorMod((alongX ? door.cells().sizeZ() : door.cells().sizeX()) - spec.wayWidth(), 2);
        Box beside = Box.between(step.minX() - 1, step.minY() - 1, step.minZ() - 1, step.maxX() + 1 + (alongX ? 0 : further), step.minY() + spec.wayHeight() + 1,
                step.maxZ() + 1 + (alongX ? further : 0));
        for (TemplateBlock b : template.blocks()) {
            if (b.state().getMaterial().isLiquid() && beside.contains(b.x(), b.y(), b.z())) {
                reasons.add(name + " has water or lava at " + b.x() + " " + b.y() + " " + b.z() + ", beside its door " + door.name() + " for a way in");
                return;
            }
        }
    }

    /**
     * A type that asks for a way in needs a door for it in each template, and the template with the
     * longest way outside any one such door must keep the size limit, since one door gets a way. Settings out of their range are
     * refused by the spec check, so they are not checked again here.
     */
    private static void checkWays(String name, StructureTypeSpec spec, Template template, List<String> reasons) {
        if (spec.placementMode() != StructureTypeSpec.PlacementMode.UNDERGROUND || !asksForWay(spec)
                || !soundLength(spec.longestCavePath()) || !soundLength(spec.longestSurfacePath())) {
            return;
        }
        Box whole = Box.ofSize(0, 0, 0, template.sizeX(), template.sizeY(), template.sizeZ());
        int longest = Math.max(spec.longestCavePath(), spec.longestSurfacePath());
        Box largest = template.extent();
        boolean any = false;
        for (Door door : template.declarations().doors()) {
            if (door.kind().equals(Door.WAY_IN)) {
                any = true;
                checkDry(name, spec, template, door, whole, reasons);
                Box all = template.extent().union(door.lane(whole, Math.max(1, spec.wayWidth()), longest));
                largest = Math.max(all.sizeX(), all.sizeZ()) > Math.max(largest.sizeX(), largest.sizeZ()) ? all : largest;
            }
        }
        if (!any) {
            reasons.add(name + " has no door of kind " + Door.WAY_IN + ", so no way can lead in");
        } else if (largest.sizeX() > StructureType.MAX_SIZE || largest.sizeZ() > StructureType.MAX_SIZE) {
            reasons.add(name + " with a way in of " + longest + " blocks outside its door takes " + largest.sizeX() + " by " + largest.sizeZ()
                    + " columns; the limit is " + StructureType.MAX_SIZE + " by " + StructureType.MAX_SIZE);
        }
    }

    /** A type that is turned to the water or out of a mountain needs the side that faces there. */
    private static void checkFront(String name, StructureTypeSpec spec, Template template, List<String> reasons) {
        boolean mountain = spec.placementMode() == StructureTypeSpec.PlacementMode.MOUNTAIN_SIDE;
        if ((mountain || spec.placementMode() == StructureTypeSpec.PlacementMode.COAST) && template.declarations().front() == Declarations.NO_FRONT) {
            reasons.add(name + " has no marked front, so it cannot be turned " + (mountain ? "out of the mountain" : "to the water"));
        }
    }

    /** True for a block that can fill the water under an island or line a tunnel: a full solid cube without data of its own, other than leaves, which decay. */
    @SuppressWarnings("deprecation")
    private static boolean fullBlock(IBlockState block) {
        return block.isFullCube() && block.isOpaqueCube() && block.getMaterial().isSolid() && block.getMaterial() != Material.LEAVES
                && !block.getBlock().hasTileEntity(block);
    }

    /**
     * The layers of an island or a ship up to its ground layer stand in water. An entrance route there would
     * never be free unless the template clears it or puts a block there, so such a template is
     * refused; and a note tells how much of the template's air stays under water.
     */
    private static void checkInWater(ResourceLocation type, String name, StructureTypeSpec spec, Template template, List<String> reasons, Report report) {
        if (spec.placementMode() != StructureTypeSpec.PlacementMode.ISLAND && spec.placementMode() != StructureTypeSpec.PlacementMode.SHIP) {
            return;
        }
        String kind = where(spec.placementMode());
        Declarations d = template.declarations();
        Set<BlockPos> written = new HashSet<>();
        int underWater = 0;
        for (TemplateBlock b : template.blocks()) {
            if (b.y() > d.groundLevel()) {
                continue;
            }
            if (!b.air()) {
                if (!d.access().isEmpty()) {
                    written.add(new BlockPos(b.x(), b.y(), b.z()));
                }
            } else if (!d.clear().contains(b.x(), b.y(), b.z()) && !d.preserve().contains(b.x(), b.y(), b.z())) {
                underWater++;
            }
        }
        for (AccessVolume a : d.access()) {
            Box r = a.route();
            for (BlockPos at : BlockPos.getAllInBox(new BlockPos(r.minX(), r.minY(), r.minZ()), new BlockPos(r.maxX(), Math.min(r.maxY(), d.groundLevel()), r.maxZ()))) {
                if (at.getY() >= r.minY() && at.getY() <= d.groundLevel() && !d.clear().contains(at.getX(), at.getY(), at.getZ()) && !written.contains(at)) {
                    reasons.add(name + " has an entrance route through water at " + at.getX() + "," + at.getY() + "," + at.getZ()
                            + ", at or below its ground layer; " + kind + " needs a clear space there");
                    return;
                }
            }
        }
        if (underWater > 0) {
            report.info("Structure type " + type + ": " + name + " has " + underWater
                    + " air cell(s) at or below its ground layer outside every clear space; on " + kind + " they stay under water.");
        }
    }

    /** What is wrong with the range of heights the floor of a ground or cave floor type may have, or null. */
    @Nullable
    private static String floorRange(StructureTypeSpec spec) {
        boolean cave = spec.placementMode() == StructureTypeSpec.PlacementMode.CAVE_FLOOR;
        int min = cave ? spec.caveFloorMinY() : spec.groundMinY();
        int max = cave ? spec.caveFloorMaxY() : spec.groundMaxY();
        String range = (cave ? "caveFloor" : "groundHeights") + " range y " + min + " to " + max;
        if (min < 0 || max > HIGHEST_Y) {
            return range + " is not inside the world, y 0 to " + HIGHEST_Y;
        }
        return min > max ? range + EMPTY : null;
    }

    /** A cave floor template must fit into the world at some floor height of its type's range. */
    private static void checkCaveFloor(String name, StructureTypeSpec spec, Template template, List<String> reasons) {
        if (spec.placementMode() != StructureTypeSpec.PlacementMode.CAVE_FLOOR || floorRange(spec) != null) {
            return;
        }
        int below = template.declarations().groundLevel();
        int lowest = Math.max(spec.caveFloorMinY(), below + 1);
        if (lowest > spec.caveFloorMaxY() || lowest - below + template.sizeY() - 1 > HIGHEST_Y) {
            reasons.add(name + " is " + template.sizeY() + " blocks high, " + below + " of them below its ground layer, and does not fit caveFloor range y "
                    + spec.caveFloorMinY() + " to " + spec.caveFloorMaxY());
        }
    }

    /** What is wrong with a ceiling type's range of heights, or null. */
    @Nullable
    private static String ceilingRange(StructureTypeSpec spec) {
        String range = "ceiling range y " + spec.ceilingMinY() + " to " + spec.ceilingMaxY();
        if (spec.ceilingMinY() < 0 || spec.ceilingMaxY() >= HIGHEST_Y) {
            return range + " is not inside the world with rock above it, y 0 to " + (HIGHEST_Y - 1);
        }
        return spec.ceilingMinY() > spec.ceilingMaxY() ? range + EMPTY : null;
    }

    /** A ceiling template must fit its type's range at some height, and touch the rock with its highest layer. */
    private static void checkCeiling(String name, StructureTypeSpec spec, Template template, List<String> reasons) {
        if (spec.placementMode() != StructureTypeSpec.PlacementMode.CEILING || ceilingRange(spec) != null) {
            return;
        }
        if (spec.ceilingMinY() + template.sizeY() - 1 > spec.ceilingMaxY()) {
            reasons.add(name + " is " + template.sizeY() + " blocks high and does not fit ceiling range y " + spec.ceilingMinY() + " to " + spec.ceilingMaxY());
        }
        if (template.structureSpace().bounds().maxY() > template.blockBounds().maxY()) {
            reasons.add(name + " has no block in the highest layer of its structure space, so nothing would hold it to the ceiling");
        }
        for (TemplateBlock b : template.highestLayer()) {
            if (!template.structureSpace().contains(b.x(), b.y(), b.z())) {
                reasons.add(name + " has a block at " + b.x() + " " + b.y() + " " + b.z() + " in its highest layer, outside its structure space, so nothing would hold it to the ceiling");
                break;
            }
        }
        VolumeSet clear = template.declarations().clear();
        if (!clear.isEmpty() && clear.bounds().maxY() > template.blockBounds().maxY()) {
            reasons.add(name + " has a clear space above its highest block, which would take away the ceiling it hangs from");
        }
    }

    /** What is wrong with a sky type's range of heights, or null. */
    @Nullable
    private static String skyRange(StructureTypeSpec spec) {
        String range = "sky range y " + spec.skyMinY() + " to " + spec.skyMaxY();
        if (spec.skyMinY() < 0 || spec.skyMaxY() > HIGHEST_Y) {
            return range + " is not inside the world, y 0 to " + HIGHEST_Y;
        }
        return spec.skyMinY() > spec.skyMaxY() ? range + EMPTY : null;
    }

    /** What a type of the mode "is", for a message about it. */
    static String where(StructureTypeSpec.PlacementMode mode) {
        return mode == StructureTypeSpec.PlacementMode.SURFACE ? "on the ground surface"
                : mode == StructureTypeSpec.PlacementMode.UNDERGROUND ? "underground"
                : mode == StructureTypeSpec.PlacementMode.CAVE_FLOOR ? "on a cave floor"
                : mode == StructureTypeSpec.PlacementMode.CEILING ? "under a ceiling"
                : mode == StructureTypeSpec.PlacementMode.SKY ? "in the sky"
                : mode == StructureTypeSpec.PlacementMode.COAST ? "on a coast"
                : mode == StructureTypeSpec.PlacementMode.MOUNTAIN_SIDE ? "in a mountain side"
                : mode == StructureTypeSpec.PlacementMode.BRIDGE ? "a bridge"
                : mode == StructureTypeSpec.PlacementMode.SHIP ? "a ship" : "an island";
    }

    /** Settings of another placement mode have no effect: one WARN names those of the ground surface, and one those of any other mode. */
    private static void warnUnusedSettings(ResourceLocation id, StructureTypeSpec spec, Report report) {
        StructureTypeSpec.PlacementMode mode = spec.placementMode();
        String where = where(mode);
        if (mode != StructureTypeSpec.PlacementMode.UNDERGROUND
                && (spec.undergroundShell() != StructureTypeSpec.DEFAULT_SHELL || spec.undergroundCover() != StructureTypeSpec.DEFAULT_COVER)) {
            report.warn("Structure type " + id + " is " + where + ", so its undergroundShell and undergroundCover have no effect.");
        }
        if (mode != StructureTypeSpec.PlacementMode.UNDERGROUND && asksForWay(spec)) {
            report.warn("Structure type " + id + " is " + where + ", so its cave path and surface path settings have no effect.");
        } else if (!asksForWay(spec) && (spec.wayLining() != null || spec.wayWidth() != StructureTypeSpec.DEFAULT_WAY_SIZE
                || spec.wayHeight() != StructureTypeSpec.DEFAULT_WAY_SIZE)) {
            report.warn("Structure type " + id + " asks for no way in, so its way size and lining settings have no effect.");
        }
        if (mode != StructureTypeSpec.PlacementMode.BRIDGE && spec.longestBridge() != StructureTypeSpec.DEFAULT_BRIDGE_LENGTH) {
            report.warn("Structure type " + id + " is " + where + ", so its bridgeLength has no effect.");
        }
        if (mode != StructureTypeSpec.PlacementMode.SKY && spec.skyFreeDistance() != StructureTypeSpec.DEFAULT_SKY_FREE_DISTANCE) {
            report.warn("Structure type " + id + " is " + where + ", so its skyFreeDistance has no effect.");
        }
        if (mode != StructureTypeSpec.PlacementMode.CEILING && spec.ceilingFreeDistance() != StructureTypeSpec.DEFAULT_CEILING_FREE_DISTANCE) {
            report.warn("Structure type " + id + " is " + where + ", so its ceilingFreeDistance has no effect.");
        }
        if (mode == StructureTypeSpec.PlacementMode.SHIP || mode == StructureTypeSpec.PlacementMode.COAST) {
            if (spec.islandFillSet()) {
                report.warn("Structure type " + id + " is " + where + ", so its island fill setting has no effect.");
            }
        } else if (mode != StructureTypeSpec.PlacementMode.ISLAND && (spec.waterDepthSet() || spec.islandFillSet())) {
            report.warn("Structure type " + id + " is " + where + ", so its water depth and island fill settings have no effect.");
        }
        if (mode == StructureTypeSpec.PlacementMode.SURFACE) {
            if (spec.softSlope() && spec.maxGroundVariationSet() && spec.maxGroundVariation() < 2) {
                report.warn("Structure type " + id + " allows a ground variation of " + spec.maxGroundVariation() + ", so its soft slope has no effect; it needs 2 or more.");
            }
            return;
        }
        if (spec.softSlope()) {
            report.warn("Structure type " + id + " is " + where + ", so its soft slope setting has no effect.");
        }
        List<String> unused = new ArrayList<>();
        if (spec.groundHeightsSet()) {
            unused.add("ground heights");
        }
        boolean standsOnGround = mode == StructureTypeSpec.PlacementMode.CAVE_FLOOR || mode == StructureTypeSpec.PlacementMode.COAST
                || mode == StructureTypeSpec.PlacementMode.BRIDGE;
        if (spec.maxGroundVariationSet() && !standsOnGround && mode != StructureTypeSpec.PlacementMode.CEILING) {
            unused.add("ground variation");
        }
        if (spec.foundationDepthSet() && !standsOnGround && mode != StructureTypeSpec.PlacementMode.MOUNTAIN_SIDE) {
            unused.add("foundation depth");
        }
        if (spec.hillsideExcavation()) {
            unused.add("hillside excavation");
        }
        if (spec.allowWater()) {
            unused.add("water");
        }
        if (!unused.isEmpty()) {
            report.warn("Structure type " + id + " is " + where + ", so its " + String.join(", ", unused) + " setting(s) have no effect.");
        }
    }

    /** A line for each marker of a sound type that no handler, no rule for its loot and no loot change names. */
    private static List<String> idleMarkers(StructureType type, List<LootChange> changes) {
        Set<String> used = new HashSet<>(type.spec().markerHandlers().keySet());
        LootRule loot = LootRule.of(type.loot(), changes.stream().filter(change -> change.type.equals(type.id())).collect(Collectors.toList()));
        if (loot != null) {
            used.addAll(loot.markers());
        }
        if (type.loot() != null) {
            // Also when a loot change for all chests takes its place: the author did nothing wrong.
            used.addAll(type.loot().markers());
        }
        List<String> lines = new ArrayList<>();
        for (String name : declared(type.files())) {
            if (!used.contains(name)) {
                lines.add("Structure type " + type.id() + " has marker " + name + " but no handler for it; the marker does nothing.");
            }
        }
        return lines;
    }

    private static Set<String> declared(List<Template> templates) {
        Set<String> declared = new LinkedHashSet<>();
        for (Template t : templates) {
            for (Marker m : t.declarations().markers()) {
                declared.add(m.name());
            }
        }
        return declared;
    }

    private static void warnMarkerHandlers(ResourceLocation id, StructureTypeSpec spec, List<Template> templates, Report report) {
        Set<String> declared = declared(templates);
        for (String name : spec.markerHandlers().keySet()) {
            if (!declared.contains(name)) {
                report.warn("Structure type " + id + " has a handler for marker " + name + ", which no template declares.");
            }
        }
    }

    private String summary() {
        if (types.isEmpty()) {
            return "No structure types registered.";
        }
        List<String> parts = new ArrayList<>();
        for (StructureType type : types.values()) {
            parts.add(type.id() + " (" + (type.enabled() ? type.contents() : "disabled") + ")");
        }
        return "Structure types: " + String.join(", ", parts);
    }
}
