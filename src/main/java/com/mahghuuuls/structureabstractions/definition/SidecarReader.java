package com.mahghuuuls.structureabstractions.definition;

import java.io.Reader;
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
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import com.mahghuuuls.structureabstractions.geometry.Box;
import com.mahghuuuls.structureabstractions.geometry.VolumeSet;

/**
 * Reads a template's sidecar file ({@code <template>.sa.json}) into {@link Declarations}.
 *
 * <p>Format, all keys optional, positions in template coordinates, a box written as two corner
 * positions {@code [[x1, y1, z1], [x2, y2, z2]]}:
 * <pre>
 * {
 *   "format": 1,
 *   "ground_level": 4,
 *   "structure_space": [box, ...],
 *   "markers": [{"name": "loot", "pos": [x, y, z], "facing": "north"}],
 *   "access": [{"route": box, "support": [box, ...]}],
 *   "clear": [box, ...],
 *   "preserve": [box, ...],
 *   "terrain_change": [box, ...],
 *   "doors": [{"name": "gate", "cells": box, "kind": "way_in"}],
 *   "front": "north",
 *   "creatures": [place, ...]
 * }
 * </pre>
 * {@link CreatureJson} knows the form of a creature place.
 * Unknown keys and malformed values are reported, so a typing mistake cannot pass silently. When
 * a key appears twice in one object, the last one counts, as the JSON reader does.
 * {@code format} defaults to 1, which has no doors and no front, 2 has no creatures; a value above {@value #FORMAT} is reported as
 * written for a newer library.
 */
final class SidecarReader {

    private static final Set<String> KEYS = new HashSet<>(Arrays.asList(
            "format", "ground_level", Declarations.Space.STRUCTURE_SPACE.key(), "markers", "access", Declarations.Space.CLEAR.key(),
            Declarations.Space.PRESERVE.key(), Declarations.Space.TERRAIN_CHANGE.key(), "doors", "front", CreatureJson.KEY));

    /** The sidecar format this library reads. A higher number was written for a newer library. */
    static final int FORMAT = 3;
    /** The format of a sidecar without doors and a front, which every version of the library reads. */
    static final int FORMAT_WITHOUT_DOORS = 1;
    /** The format of a sidecar without creature places. */
    static final int FORMAT_WITHOUT_CREATURES = 2;

    private SidecarReader() {
    }

    /** Reads declarations; problems are added to the list and make the result unusable. */
    static Declarations read(Reader in, List<String> problems) {
        JsonElement root;
        try {
            root = new JsonParser().parse(in);
        } catch (JsonParseException e) {
            problems.add("sidecar is not valid JSON: " + e.getMessage());
            return Declarations.none();
        }
        if (!root.isJsonObject()) {
            problems.add("sidecar must be a JSON object");
            return Declarations.none();
        }
        JsonObject json = root.getAsJsonObject();
        for (Map.Entry<String, JsonElement> entry : json.entrySet()) {
            if (!KEYS.contains(entry.getKey())) {
                problems.add("sidecar has unknown key \"" + entry.getKey() + "\"");
            }
        }
        Integer format = FORMAT_WITHOUT_DOORS;
        if (json.has("format")) {
            format = integerOrNull(json.get("format"));
            if (format == null) {
                problems.add("\"format\" must be a whole number");
            } else if (format > FORMAT) {
                problems.add("sidecar format " + format + " was written for a newer version of the library; this version reads formats up to " + FORMAT);
            } else if (format < 1) {
                problems.add("sidecar format must be 1 or higher");
            }
        }
        int groundLevel = json.has("ground_level") ? integer(json.get("ground_level"), "ground_level", problems) : 0;
        VolumeSet structureSpace = boxes(json, "structure_space", problems);
        List<Marker> markers = markers(json, problems);
        List<AccessVolume> access = access(json, problems);
        VolumeSet clear = boxes(json, "clear", problems);
        VolumeSet preserve = boxes(json, "preserve", problems);
        VolumeSet terrainChange = boxes(json, "terrain_change", problems);
        for (String key : new String[] {"doors", "front"}) {
            if (json.has(key) && format != null && format == FORMAT_WITHOUT_DOORS) {
                problems.add("\"" + key + "\" needs \"format\": " + FORMAT_WITHOUT_CREATURES);
            }
        }
        if (json.has(CreatureJson.KEY) && format != null && format < FORMAT) {
            problems.add("\"" + CreatureJson.KEY + "\" needs \"format\": " + FORMAT);
        }
        return new Declarations(groundLevel, structureSpace, markers, access, clear, preserve, terrainChange).withDoors(doors(json, problems))
                .withFront(front(json, problems)).withCreatures(CreatureJson.read(json, problems));
    }

    private static int front(JsonObject json, List<String> problems) {
        if (!json.has("front")) {
            return Declarations.NO_FRONT;
        }
        JsonElement front = json.get("front");
        int side = front.isJsonPrimitive() ? Marker.facingIndexOf(front.getAsString()) : -1;
        if (side < 0) {
            problems.add("\"front\" must be north, south, east or west");
            return Declarations.NO_FRONT;
        }
        return side;
    }

    private static List<Door> doors(JsonObject json, List<String> problems) {
        List<Door> result = new ArrayList<>();
        JsonArray array = json.has("doors") ? array(json.get("doors"), "doors", problems) : null;
        if (array == null) {
            return result;
        }
        for (JsonElement element : array) {
            if (!element.isJsonObject()) {
                problems.add("each door must be an object");
                continue;
            }
            JsonObject d = element.getAsJsonObject();
            for (Map.Entry<String, JsonElement> entry : d.entrySet()) {
                if (!Arrays.asList("name", "cells", "kind").contains(entry.getKey())) {
                    problems.add("door has unknown key \"" + entry.getKey() + "\"");
                }
            }
            String name = word(d.get("name"));
            if (name == null) {
                problems.add("door needs a \"name\" of lower-case letters, digits, _ . and -");
                continue;
            }
            String kind = d.has("kind") ? word(d.get("kind")) : Door.ROOM;
            if (kind == null) {
                problems.add("door " + name + " has a \"kind\" that is not of lower-case letters, digits, _ . and -");
                continue;
            }
            Box cells = box(d.get("cells"), "door " + name + " cells", problems);
            if (cells != null) {
                result.add(new Door(name, cells, kind));
            }
        }
        return result;
    }

    /** The text of an element that can name a door, a kind or a creature place, or null. */
    @Nullable
    static String word(JsonElement element) {
        return element != null && element.isJsonPrimitive() && element.getAsJsonPrimitive().isString() && Door.validWord(element.getAsString())
                ? element.getAsString() : null;
    }

    private static List<Marker> markers(JsonObject json, List<String> problems) {
        List<Marker> result = new ArrayList<>();
        if (!json.has("markers")) {
            return result;
        }
        JsonArray array = array(json.get("markers"), "markers", problems);
        if (array == null) {
            return result;
        }
        for (JsonElement element : array) {
            if (!element.isJsonObject()) {
                problems.add("each marker must be an object");
                continue;
            }
            JsonObject m = element.getAsJsonObject();
            for (Map.Entry<String, JsonElement> entry : m.entrySet()) {
                if (!Arrays.asList("name", "pos", "facing").contains(entry.getKey())) {
                    problems.add("marker has unknown key \"" + entry.getKey() + "\"");
                }
            }
            if (!m.has("name") || !m.get("name").isJsonPrimitive() || !m.get("name").getAsJsonPrimitive().isString()
                    || m.get("name").getAsString().isEmpty()) {
                problems.add("marker needs a non-empty \"name\"");
                continue;
            }
            String name = m.get("name").getAsString();
            if (name.startsWith(LootChests.RESERVED)) {
                problems.add("marker " + name + " has a name that is kept for the library; names must not begin with \"" + LootChests.RESERVED + "\"");
                continue;
            }
            int[] pos = position(m.get("pos"), "marker " + name + " pos", problems);
            int facing = facing(m, "marker " + name, problems);
            if (pos != null && facing >= 0) {
                result.add(new Marker(name, pos[0], pos[1], pos[2], facing));
            }
        }
        return result;
    }

    /** The facing index of an object's {@code facing}, north when it has none, or -1 when a problem was added. */
    static int facing(JsonObject o, String what, List<String> problems) {
        JsonElement f = o.has("facing") ? o.get("facing") : new JsonPrimitive("north");
        if (!f.isJsonPrimitive() || !f.getAsJsonPrimitive().isString()) {
            problems.add(what + " facing must be north, south, east or west");
            return -1;
        }
        int facing = Marker.facingIndexOf(f.getAsString());
        if (facing < 0) {
            problems.add(what + " has facing \"" + f.getAsString() + "\"; use north, south, east or west");
        }
        return facing;
    }

    private static List<AccessVolume> access(JsonObject json, List<String> problems) {
        List<AccessVolume> result = new ArrayList<>();
        if (!json.has("access")) {
            return result;
        }
        JsonArray array = array(json.get("access"), "access", problems);
        if (array == null) {
            return result;
        }
        for (JsonElement element : array) {
            if (!element.isJsonObject() || !element.getAsJsonObject().has("route")) {
                problems.add("each access entry must be an object with a \"route\" box");
                continue;
            }
            JsonObject a = element.getAsJsonObject();
            for (Map.Entry<String, JsonElement> entry : a.entrySet()) {
                if (!Arrays.asList("route", "support").contains(entry.getKey())) {
                    problems.add("access entry has unknown key \"" + entry.getKey() + "\"");
                }
            }
            Box route = box(a.get("route"), "access route", problems);
            VolumeSet support = boxes(a, "support", problems);
            if (route != null) {
                result.add(new AccessVolume(route, support));
            }
        }
        return result;
    }

    private static VolumeSet boxes(JsonObject json, String key, List<String> problems) {
        if (!json.has(key)) {
            return VolumeSet.empty();
        }
        JsonArray array = array(json.get(key), key, problems);
        if (array == null) {
            return VolumeSet.empty();
        }
        List<Box> result = new ArrayList<>();
        for (JsonElement element : array) {
            Box b = box(element, key, problems);
            if (b != null) {
                result.add(b);
            }
        }
        return VolumeSet.of(result);
    }

    private static Box box(JsonElement element, String what, List<String> problems) {
        JsonArray array = element != null && element.isJsonArray() ? element.getAsJsonArray() : null;
        if (array == null || array.size() != 2) {
            problems.add(what + ": a box must be two corner positions [[x, y, z], [x, y, z]]");
            return null;
        }
        int[] a = position(array.get(0), what, problems);
        int[] b = position(array.get(1), what, problems);
        if (a == null || b == null) {
            return null;
        }
        return Box.between(a[0], a[1], a[2], b[0], b[1], b[2]);
    }

    @Nullable
    static int[] position(JsonElement element, String what, List<String> problems) {
        if (element == null || !element.isJsonArray() || element.getAsJsonArray().size() != 3) {
            problems.add(what + ": a position must be [x, y, z]");
            return null;
        }
        int[] result = new int[3];
        for (int i = 0; i < 3; i++) {
            Integer value = integerOrNull(element.getAsJsonArray().get(i));
            if (value == null) {
                problems.add(what + ": position values must be whole numbers");
                return null;
            }
            result[i] = value;
        }
        return result;
    }

    @Nullable
    static JsonArray array(JsonElement element, String key, List<String> problems) {
        if (!element.isJsonArray()) {
            problems.add("\"" + key + "\" must be a list");
            return null;
        }
        return element.getAsJsonArray();
    }

    private static int integer(JsonElement element, String key, List<String> problems) {
        Integer value = integerOrNull(element);
        if (value == null) {
            problems.add("\"" + key + "\" must be a whole number");
            return 0;
        }
        return value;
    }

    @Nullable
    static Integer integerOrNull(JsonElement element) {
        if (element == null || !element.isJsonPrimitive() || !element.getAsJsonPrimitive().isNumber()) {
            return null;
        }
        double d = element.getAsDouble();
        if (d != Math.rint(d) || d > Integer.MAX_VALUE || d < Integer.MIN_VALUE) {
            return null;
        }
        return (int) d;
    }
}
