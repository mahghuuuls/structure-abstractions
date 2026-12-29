package com.mahghuuuls.structureabstractions.definition;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.util.ResourceLocation;

import javax.annotation.Nullable;
import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/** Reads a loot change file and checks it against the type that it names. */
final class LootChangeReader {

    /** The ending of a loot change file. */
    static final String ENDING = ".loot_change.json";

    private static final String TYPE = "type";

    private LootChangeReader() {
    }

    /**
     * @param problems gets what is wrong with the file, each with its place in it
     * @param types    a structure type by its id, or null when there is none
     * @param others   the changes that count already, of the files whose names come first
     * @return the change, or null when there is a problem
     */
    @Nullable
    static LootChange read(PackFiles.Found file, PackTemplates packs, Function<ResourceLocation, StructureType> types, List<LootChange> others, List<String> problems) {
        if (file.id == null) {
            problems.add(file.problem);
            return null;
        }
        try (InputStream in = packs.open(file.id, ENDING)) {
            if (in == null) {
                problems.add("the file cannot be opened");
                return null;
            }
            JsonObject json = StrictJson.read(in, problems);
            if (json == null || !StructureFileReader.knownFormat(json, problems)) {
                return null;
            }
            for (Map.Entry<String, JsonElement> entry : json.entrySet()) {
                String name = entry.getKey();
                if (!name.equals(StructureFileReader.FORMAT_NAME) && !name.equals(TYPE) && !name.equals(StructureFileReader.LOOT_NAME)) {
                    problems.add("there is no setting " + StrictJson.shown(name) + "; a loot change has \"" + StructureFileReader.FORMAT_NAME + "\", \"" + TYPE
                            + "\" and \"" + StructureFileReader.LOOT_NAME + "\"");
                }
            }
            LootRule rule = StructureFileReader.loot(json, problems);
            if (!json.has(StructureFileReader.LOOT_NAME)) {
                problems.add("it needs \"" + StructureFileReader.LOOT_NAME + "\": " + SettingTable.LOOT_FORM);
            }
            ResourceLocation id = type(json.get(TYPE), problems);
            StructureType type = id == null ? null : types.apply(id);
            if (id != null && type == null) {
                problems.add("\"" + TYPE + "\" names " + id + ", but no mod and no structure file has a structure type of this name");
            } else if (type != null && !type.enabled()) {
                problems.add("\"" + TYPE + "\" names " + id + ", which is disabled itself; correct that first");
            }
            if (rule == null || type == null || !type.enabled()) {
                return null;
            }
            problems.addAll(LootChests.problems(rule, type.files()));
            for (LootChange other : others) {
                String same = other.type.equals(id) ? other.rule.sameChests(rule) : null;
                if (same != null) {
                    problems.add("it gives loot to " + same + " of " + id + ", and so does " + other.file + "; of two such files only the one whose name comes first can count, also in a world without its loot table");
                }
            }
            return problems.isEmpty() ? new LootChange(file.name, id, rule) : null;
        } catch (IOException | RuntimeException | LinkageError e) {
            // The blocks of a template can be those of another mod, whose code can fail in unexpected ways.
            problems.add("the file cannot be read: " + e);
            return null;
        }
    }

    @Nullable
    private static ResourceLocation type(@Nullable JsonElement value, List<String> problems) {
        try {
            if (value != null) {
                return SettingTable.named(value);
            }
            problems.add("it needs \"" + TYPE + "\": the id of the structure type whose loot changes, such as \"mypack:crypt\"");
        } catch (SettingTable.WrongValue e) {
            problems.add("\"" + TYPE + "\" must be the id of a structure type, such as \"mypack:crypt\"; " + (e.getMessage() != null ? e.getMessage() : "it is " + StrictJson.shown(value)));
        }
        return null;
    }
}
