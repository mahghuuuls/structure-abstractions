package com.mahghuuuls.structureabstractions.definition;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import com.mahghuuuls.structureabstractions.geometry.Box;
import com.mahghuuuls.structureabstractions.geometry.VolumeSet;

/**
 * Writes {@link Declarations} as a sidecar file as {@link SidecarReader} reads it, in the lowest
 * format that has room for them. Empty declarations are left out, so a fresh sidecar is
 * {@code {"format": 1}}. Reading what this writes gives the same declarations.
 */
final class SidecarWriter {

    private SidecarWriter() {
    }

    static String write(Declarations d) {
        JsonObject json = new JsonObject();
        json.addProperty("format", !d.creatures().isEmpty() ? SidecarReader.FORMAT : d.doors().isEmpty() && d.front() == Declarations.NO_FRONT
                ? SidecarReader.FORMAT_WITHOUT_DOORS : SidecarReader.FORMAT_WITHOUT_CREATURES);
        if (d.groundLevel() != 0) {
            json.addProperty("ground_level", d.groundLevel());
        }
        boxes(json, Declarations.Space.STRUCTURE_SPACE.key(), d.structureSpace());
        if (!d.markers().isEmpty()) {
            JsonArray markers = new JsonArray();
            for (Marker m : d.markers()) {
                JsonObject o = new JsonObject();
                o.addProperty("name", m.name());
                o.add("pos", position(m.x(), m.y(), m.z()));
                o.addProperty("facing", m.facingName());
                markers.add(o);
            }
            json.add("markers", markers);
        }
        if (!d.access().isEmpty()) {
            JsonArray access = new JsonArray();
            for (AccessVolume a : d.access()) {
                JsonObject o = new JsonObject();
                o.add("route", box(a.route()));
                boxes(o, "support", a.support());
                access.add(o);
            }
            json.add("access", access);
        }
        boxes(json, Declarations.Space.CLEAR.key(), d.clear());
        boxes(json, Declarations.Space.PRESERVE.key(), d.preserve());
        boxes(json, Declarations.Space.TERRAIN_CHANGE.key(), d.terrainChange());
        if (!d.doors().isEmpty()) {
            JsonArray doors = new JsonArray();
            for (Door door : d.doors()) {
                JsonObject o = new JsonObject();
                o.addProperty("name", door.name());
                o.add("cells", box(door.cells()));
                if (!door.kind().equals(Door.ROOM)) {
                    o.addProperty("kind", door.kind());
                }
                doors.add(o);
            }
            json.add("doors", doors);
        }
        if (d.front() != Declarations.NO_FRONT) {
            json.addProperty("front", Marker.FACING_NAMES.get(d.front()));
        }
        if (!d.creatures().isEmpty()) {
            json.add(CreatureJson.KEY, CreatureJson.write(d.creatures()));
        }
        return new GsonBuilder().disableHtmlEscaping().setPrettyPrinting().create().toJson(json) + "\n";
    }

    private static void boxes(JsonObject json, String key, VolumeSet set) {
        if (set.isEmpty()) {
            return;
        }
        JsonArray array = new JsonArray();
        for (Box b : set.boxes()) {
            array.add(box(b));
        }
        json.add(key, array);
    }

    private static JsonArray box(Box b) {
        JsonArray a = new JsonArray();
        a.add(position(b.minX(), b.minY(), b.minZ()));
        a.add(position(b.maxX(), b.maxY(), b.maxZ()));
        return a;
    }

    static JsonArray position(int x, int y, int z) {
        JsonArray a = new JsonArray();
        a.add(new JsonPrimitive(x));
        a.add(new JsonPrimitive(y));
        a.add(new JsonPrimitive(z));
        return a;
    }
}
