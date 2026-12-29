package com.mahghuuuls.structureabstractions.definition;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

import javax.annotation.Nullable;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mahghuuuls.structureabstractions.api.StructureTypeSpec;

import net.minecraft.util.ResourceLocation;

/**
 * Reads a structure file, which registers a structure type without a mod:
 * <pre>
 * {
 *   "format": 1,
 *   "packTemplate": "mypack:tower",
 *   "allowBiomes": ["minecraft:plains"],
 *   "chance": 0.02
 * }
 * </pre>
 * {@link SettingTable} knows the settings. {@code format} is needed. {@code kind} may stand
 * beside it and can only be {@code "structure"}; it leaves room for files that describe something else.
 */
final class StructureFileReader {

    /** The ending of a structure file. */
    static final String ENDING = ".structure.json";
    /** The format this library reads. A higher number was written for a newer library. */
    static final int FORMAT = 1;

    /** The most problems that are named for one file. */
    private static final int MOST_PROBLEMS = 20;

    static final String FORMAT_NAME = "format";
    private static final String KIND_NAME = "kind";
    static final String LOOT_NAME = "loot";
    private static final String STRUCTURE = "structure";
    /** The settings that name what is built. A type needs one of them. */
    private static final List<String> BUILDINGS = Arrays.asList("template", "packTemplate", "bridge", SettingTable.RANDOM_ROOMS);

    /** What a file says, or the settings that a mod gave. */
    static final class Result {
        /** The settings that could be read. With problems, only good for finding more of them. */
        final StructureTypeSpec spec;
        final List<String> problems;
        /** Whether the settings may be judged; false when nothing of the file could be read. */
        final boolean known;
        /** Whether a problem is already about what is built, so that a missing building is no other one. */
        final boolean wrongBuilding;
        /** Which loot its chests get, or null when nothing says so. */
        @Nullable
        final LootRule loot;

        private Result(StructureTypeSpec spec, List<String> problems, boolean known, boolean wrongBuilding, @Nullable LootRule loot) {
            this.spec = spec;
            this.problems = problems;
            this.known = known;
            this.wrongBuilding = wrongBuilding;
            this.loot = loot;
        }

        private static Result unknown(List<String> problems) {
            return new Result(StructureTypeSpec.builder().build(), problems, false, false, null);
        }

        /** The settings of a mod, which are not read from a file. */
        static Result ofCode(StructureTypeSpec spec) {
            return new Result(spec, new ArrayList<>(), true, false, null);
        }
    }

    private StructureFileReader() {
    }

    /** Whether a file has more problems than are named, so that looking for others is of no use. */
    static boolean enough(List<String> problems) {
        return problems.size() > MOST_PROBLEMS;
    }

    /** The problems of a file as they are named: all of them, or the first and a line that says there are more. */
    static List<String> named(List<String> problems) {
        if (!enough(problems)) {
            return problems;
        }
        List<String> first = new ArrayList<>(problems.subList(0, MOST_PROBLEMS));
        first.add("there are more problems; correct these first");
        return first;
    }

    /** Reads the file of a type in the pack template folder. */
    static Result read(ResourceLocation id, PackTemplates packs, DefinitionEnvironment env) {
        List<String> problems = new ArrayList<>();
        try (InputStream file = packs.open(id, ENDING)) {
            if (file == null) {
                problems.add("the file cannot be opened");
                return Result.unknown(problems);
            }
            JsonObject json = StrictJson.read(file, problems);
            return json == null || !known(json, problems) ? Result.unknown(problems) : settings(json, env, problems);
        } catch (IOException | RuntimeException | LinkageError e) {
            // Another mod's block code can fail in unexpected ways.
            problems.add("the file cannot be read: " + e);
            return Result.unknown(problems);
        }
    }

    /** Whether this library knows what the file is; else nothing in it may be judged. */
    private static boolean known(JsonObject json, List<String> problems) {
        return knownFormat(json, problems) && knownKind(json, problems);
    }

    /** Whether this library reads the format that a file states; a problem when it does not, or when none is stated. */
    static boolean knownFormat(JsonObject json, List<String> problems) {
        Integer format = SidecarReader.integerOrNull(json.get(FORMAT_NAME));
        if (format == null || format < 1) {
            problems.add("it needs \"" + FORMAT_NAME + "\": " + FORMAT);
            return false;
        }
        if (format > FORMAT) {
            problems.add("format " + format + " was written for a newer version of the library; this version reads formats up to " + FORMAT
                    + ", so use a newer version of the library");
            return false;
        }
        return true;
    }

    private static boolean knownKind(JsonObject json, List<String> problems) {
        JsonElement kind = json.get(KIND_NAME);
        if (kind != null && !(kind.isJsonPrimitive() && kind.getAsJsonPrimitive().isString() && kind.getAsString().equals(STRUCTURE))) {
            problems.add("\"" + KIND_NAME + "\" is " + StrictJson.shown(kind) + "; this version of the library only knows \"" + STRUCTURE
                    + "\", another kind can need a newer version of the library");
            return false;
        }
        return true;
    }

    private static Result settings(JsonObject json, DefinitionEnvironment env, List<String> problems) {
        StructureTypeSpec.Builder builder = StructureTypeSpec.builder();
        List<String> places = new ArrayList<>();
        boolean wrongBuilding = false;
        boolean wrongHeights = false;
        for (Map.Entry<String, JsonElement> entry : json.entrySet()) {
            if (enough(problems)) {
                break;
            }
            String name = entry.getKey();
            SettingTable.Row row = SettingTable.row(name);
            if (row == null) {
                if (!name.equals(FORMAT_NAME) && !name.equals(KIND_NAME) && !name.equals(LOOT_NAME)) {
                    String meant = nearest(name);
                    problems.add("there is no setting " + StrictJson.shown(name) + "; " + (meant != null ? "did you mean \"" + meant + "\"?" : "the settings are "
                            + String.join(", ", names())));
                    wrongBuilding |= BUILDINGS.contains(meant);
                }
                continue;
            }
            try {
                if (row.set(builder, entry.getValue(), env) && row.place) {
                    places.add("\"" + name + "\"");
                }
            } catch (SettingTable.WrongValue e) {
                wrongBuilding |= BUILDINGS.contains(name);
                problems.add("\"" + name + "\" must be " + row.form + "; " + (e.getMessage() != null ? e.getMessage() : "it is " + StrictJson.shown(entry.getValue())));
                e.others().forEach(other -> problems.add("\"" + name + "\": " + other));
                wrongHeights |= name.equals(SettingTable.UNDERGROUND);
            }
        }
        if (places.contains("\"" + SettingTable.RANDOM_ROOMS + "\"")) {
            if (wrongHeights) {
                // They are named already; with heights that are right nothing else is said about them.
                builder.underground(DefinitionRegistry.LOWEST_UNDERGROUND_Y, DefinitionRegistry.HIGHEST_Y);
            }
            // Rooms need the heights that this says.
            places.remove("\"" + SettingTable.UNDERGROUND + "\"");
        }
        if (places.size() > 1) {
            problems.add("it says in " + places.size() + " ways where the structure stands, with " + String.join(" and ", places) + "; only one of them is possible");
        }
        return new Result(builder.build(), problems, true, wrongBuilding, loot(json, problems));
    }

    @Nullable
    static LootRule loot(JsonObject json, List<String> problems) {
        JsonElement value = json.get(LOOT_NAME);
        try {
            return value == null ? null : SettingTable.loot(value);
        } catch (SettingTable.WrongValue e) {
            problems.add("\"" + LOOT_NAME + "\" must be " + SettingTable.LOOT_FORM + "; " + (e.getMessage() != null ? e.getMessage() : "it is " + StrictJson.shown(value)));
            e.others().forEach(other -> problems.add("\"" + LOOT_NAME + "\": " + other));
            return null;
        }
    }

    private static List<String> names() {
        List<String> all = SettingTable.rows().stream().map(row -> row.name).collect(Collectors.toList());
        all.add(LOOT_NAME);
        return all;
    }

    /** The setting that a person meant with a name that no setting has, or null when none is near. */
    @Nullable
    private static String nearest(String name) {
        String nearest = null;
        // A slip or two; more than a third of the letters is another word.
        int least = Math.min(3, name.length() / 3) + 1;
        for (String one : names()) {
            int slips = Math.abs(one.length() - name.length()) < least ? slips(one.toLowerCase(Locale.ROOT), name.toLowerCase(Locale.ROOT)) : least;
            if (slips < least) {
                least = slips;
                nearest = one;
            }
        }
        return nearest;
    }

    /** How many letters must be added, left out or changed to make one word the other. */
    private static int slips(String a, String b) {
        int[] row = new int[b.length() + 1];
        for (int j = 0; j <= b.length(); j++) {
            row[j] = j;
        }
        for (int i = 1; i <= a.length(); i++) {
            int corner = row[0];
            row[0] = i;
            for (int j = 1; j <= b.length(); j++) {
                int changed = corner + (a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1);
                corner = row[j];
                row[j] = Math.min(changed, Math.min(row[j], row[j - 1]) + 1);
            }
        }
        return row[b.length()];
    }
}
