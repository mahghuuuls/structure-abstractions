package com.mahghuuuls.structureabstractions.definition;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import javax.annotation.Nullable;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import com.mahghuuuls.structureabstractions.api.CreatureEntry;
import com.mahghuuuls.structureabstractions.api.CreatureSet;

import net.minecraft.util.ResourceLocation;

/**
 * How creature places stand in a sidecar file. {@code pos} and {@code name} are needed; a place
 * with nothing but its name, position and facing gets its creatures from code.
 * <pre>
 * "creatures": [{
 *   "name": "guard", "pos": [x, y, z], "facing": "north",
 *   "returns": {"total": 20, "most_alive": 4, "wait": [10, 40]},
 *   "distance": 32, "spread": 2,
 *   "groups": [{"weight": 3, "creatures": [
 *     {"id": "minecraft:skeleton", "count": [2, 4], "data": "{CustomName:\"Guard\"}", "optional": false, "extras": true}
 *   ]}]
 * }]
 * </pre>
 * Without {@code returns} the creatures come once; {@code "total": "no_end"} is for creatures that
 * never stop coming. Only the form is checked here; {@link CreatureContents} checks the values.
 */
final class CreatureJson {

    static final String KEY = "creatures";
    private static final String NO_END = "no_end";
    private static final Set<String> CONTENT_KEYS = new HashSet<>(Arrays.asList("returns", "distance", "spread", "groups"));

    private CreatureJson() {
    }

    static List<CreaturePlace> read(JsonObject json, List<String> problems) {
        List<CreaturePlace> places = new ArrayList<>();
        for (JsonObject o : objects(json, KEY, "each creature place", problems)) {
            CreaturePlace place = place(o, problems);
            if (place != null) {
                places.add(place);
            }
        }
        return places;
    }

    @Nullable
    private static CreaturePlace place(JsonObject o, List<String> problems) {
        String name = SidecarReader.word(o.get("name"));
        if (name == null) {
            problems.add("creature place needs a \"name\" of lower-case letters, digits, _ . and -");
            return null;
        }
        String what = "creature place " + name;
        int before = problems.size();
        onlyKeys(o, what, problems, "name", "pos", "facing", "returns", "distance", "spread", "groups");
        int[] pos = SidecarReader.position(o.get("pos"), what + " pos", problems);
        int facing = SidecarReader.facing(o, what, problems);
        CreatureSet set = o.entrySet().stream().anyMatch(e -> CONTENT_KEYS.contains(e.getKey())) ? set(o, what, problems) : null;
        return problems.size() > before ? null : new CreaturePlace(name, pos[0], pos[1], pos[2], facing, set);
    }

    private static CreatureSet set(JsonObject o, String what, List<String> problems) {
        CreatureSet.Builder set = CreatureSet.once();
        if (o.has("returns")) {
            if (o.get("returns").isJsonObject()) {
                set = returning(o.getAsJsonObject("returns"), what, problems);
            } else {
                problems.add(what + " \"returns\" must be an object with a \"total\"");
            }
        }
        set.distance(number(o, "distance", CreatureSet.DEFAULT_DISTANCE, what, problems));
        set.spread(number(o, "spread", CreatureSet.DEFAULT_SPREAD, what, problems));
        if (!o.has("groups")) {
            problems.add(what + " needs \"groups\", a list of groups of creatures");
        }
        for (JsonObject g : objects(o, "groups", what + ": each group", problems)) {
            onlyKeys(g, what + " group", problems, "weight", "creatures");
            List<CreatureEntry> creatures = new ArrayList<>();
            for (JsonObject c : objects(g, "creatures", what + ": each creature", problems)) {
                CreatureEntry entry = creature(c, what, problems);
                if (entry != null) {
                    creatures.add(entry);
                }
            }
            set.group(number(g, "weight", 1, what + " group", problems), creatures.toArray(new CreatureEntry[0]));
        }
        return set.build();
    }

    private static CreatureSet.Builder returning(JsonObject o, String what, List<String> problems) {
        onlyKeys(o, what + " \"returns\"", problems, "total", "most_alive", "wait");
        CreatureSet.Builder set;
        JsonElement total = o.get("total");
        if (total != null && total.isJsonPrimitive() && total.getAsJsonPrimitive().isString() && total.getAsString().equals(NO_END)) {
            set = CreatureSet.withoutEnd();
        } else {
            Integer number = SidecarReader.integerOrNull(total);
            if (number == null) {
                problems.add(what + " needs a \"total\" in \"returns\": how many creatures it makes in all, or \"" + NO_END + "\"");
            }
            set = CreatureSet.returning(number == null ? 1 : number);
        }
        int[] wait = range(o, "wait", CreatureSet.DEFAULT_LEAST_WAIT, CreatureSet.DEFAULT_MOST_WAIT, what, problems);
        return set.mostAlive(number(o, "most_alive", CreatureSet.DEFAULT_MOST_ALIVE, what, problems)).wait(wait[0], wait[1]);
    }

    @Nullable
    private static CreatureEntry creature(JsonObject c, String what, List<String> problems) {
        JsonElement id = c.get("id");
        if (id == null || !id.isJsonPrimitive() || !id.getAsJsonPrimitive().isString() || id.getAsString().isEmpty()) {
            problems.add(what + ": a creature needs an \"id\", such as \"minecraft:zombie\"");
            return null;
        }
        String which = what + " " + id.getAsString();
        onlyKeys(c, which, problems, "id", "count", "data", "optional", "extras");
        int[] count = range(c, "count", 1, 1, which, problems);
        CreatureEntry entry = CreatureEntry.of(new ResourceLocation(id.getAsString())).count(count[0], count[1]);
        if (c.has("data")) {
            JsonElement data = c.get("data");
            if (data.isJsonPrimitive() && data.getAsJsonPrimitive().isString()) {
                entry = entry.data(data.getAsString());
            } else {
                problems.add(which + " \"data\" must be one text in quotes, in the form that /summon takes");
            }
        }
        entry = yes(c, "optional", false, which, problems) ? entry.optional() : entry;
        return yes(c, "extras", true, which, problems) ? entry : entry.withoutExtras();
    }

    private static boolean yes(JsonObject o, String key, boolean otherwise, String what, List<String> problems) {
        if (!o.has(key)) {
            return otherwise;
        }
        JsonElement e = o.get(key);
        if (!e.isJsonPrimitive() || !e.getAsJsonPrimitive().isBoolean()) {
            problems.add(what + " \"" + key + "\" must be true or false");
            return otherwise;
        }
        return e.getAsBoolean();
    }

    private static int number(JsonObject o, String key, int otherwise, String what, List<String> problems) {
        if (!o.has(key)) {
            return otherwise;
        }
        Integer value = SidecarReader.integerOrNull(o.get(key));
        if (value == null) {
            problems.add(what + " \"" + key + "\" must be a whole number");
            return otherwise;
        }
        return value;
    }

    /** One number, or the least and the most as a list of two. */
    private static int[] range(JsonObject o, String key, int least, int most, String what, List<String> problems) {
        if (!o.has(key)) {
            return new int[] {least, most};
        }
        JsonElement e = o.get(key);
        boolean two = e.isJsonArray() && e.getAsJsonArray().size() == 2;
        Integer from = SidecarReader.integerOrNull(two ? e.getAsJsonArray().get(0) : e);
        Integer to = SidecarReader.integerOrNull(two ? e.getAsJsonArray().get(1) : e);
        if (from == null || to == null) {
            problems.add(what + " \"" + key + "\" must be a whole number, or a list of two: the least and the most");
            return new int[] {least, most};
        }
        return new int[] {from, to};
    }

    private static List<JsonObject> objects(JsonObject o, String key, String each, List<String> problems) {
        List<JsonObject> all = new ArrayList<>();
        JsonArray array = o.has(key) ? SidecarReader.array(o.get(key), key, problems) : null;
        if (array != null) {
            for (JsonElement e : array) {
                if (e.isJsonObject()) {
                    all.add(e.getAsJsonObject());
                } else {
                    problems.add(each + " must be an object");
                }
            }
        }
        return all;
    }

    private static void onlyKeys(JsonObject o, String what, List<String> problems, String... keys) {
        for (Map.Entry<String, JsonElement> entry : o.entrySet()) {
            if (!Arrays.asList(keys).contains(entry.getKey())) {
                problems.add(what + " has unknown key \"" + entry.getKey() + "\"");
            }
        }
    }

    /** The places as {@link #read} reads them; what is as usual is left out. */
    static JsonArray write(List<CreaturePlace> places) {
        JsonArray all = new JsonArray();
        for (CreaturePlace p : places) {
            JsonObject o = new JsonObject();
            o.addProperty("name", p.name());
            o.add("pos", SidecarWriter.position(p.x(), p.y(), p.z()));
            o.addProperty("facing", Marker.FACING_NAMES.get(p.facingIndex()));
            if (p.declared() != null) {
                write(o, p.declared());
            }
            all.add(o);
        }
        return all;
    }

    private static void write(JsonObject o, CreatureSet set) {
        if (set.returns()) {
            JsonObject returns = new JsonObject();
            returns.add("total", set.total() == CreatureSet.NO_END ? new JsonPrimitive(NO_END) : new JsonPrimitive(set.total()));
            unless(returns, "most_alive", set.mostAlive(), CreatureSet.DEFAULT_MOST_ALIVE);
            if (set.leastWait() != CreatureSet.DEFAULT_LEAST_WAIT || set.mostWait() != CreatureSet.DEFAULT_MOST_WAIT) {
                returns.add("wait", range(set.leastWait(), set.mostWait()));
            }
            o.add("returns", returns);
        }
        unless(o, "distance", set.distance(), CreatureSet.DEFAULT_DISTANCE);
        unless(o, "spread", set.spread(), CreatureSet.DEFAULT_SPREAD);
        JsonArray groups = new JsonArray();
        for (CreatureSet.Group g : set.groups()) {
            JsonObject group = new JsonObject();
            unless(group, "weight", g.weight(), 1);
            JsonArray creatures = new JsonArray();
            for (CreatureEntry c : g.creatures()) {
                JsonObject creature = new JsonObject();
                creature.addProperty("id", c.id().toString());
                if (c.least() != 1 || c.most() != 1) {
                    creature.add("count", range(c.least(), c.most()));
                }
                if (c.dataText() != null) {
                    creature.addProperty("data", c.dataText());
                }
                if (c.isOptional()) {
                    creature.addProperty("optional", true);
                }
                if (!c.hasExtras()) {
                    creature.addProperty("extras", false);
                }
                creatures.add(creature);
            }
            group.add("creatures", creatures);
            groups.add(group);
        }
        o.add("groups", groups);
    }

    private static void unless(JsonObject o, String key, int value, int usual) {
        if (value != usual) {
            o.addProperty(key, value);
        }
    }

    private static JsonElement range(int least, int most) {
        if (least == most) {
            return new JsonPrimitive(least);
        }
        JsonArray both = new JsonArray();
        both.add(new JsonPrimitive(least));
        both.add(new JsonPrimitive(most));
        return both;
    }
}
