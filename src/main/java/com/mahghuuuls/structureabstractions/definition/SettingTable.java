package com.mahghuuuls.structureabstractions.definition;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.regex.Pattern;

import javax.annotation.Nullable;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mahghuuuls.structureabstractions.api.PieceFile;
import com.mahghuuuls.structureabstractions.api.RoomSet;
import com.mahghuuuls.structureabstractions.api.StructureTypeSpec;
import com.mahghuuuls.structureabstractions.api.StructureTypeSpec.BiomeCheck;
import com.mahghuuuls.structureabstractions.api.StructureTypeSpec.Builder;
import com.mahghuuuls.structureabstractions.api.StructureTypeSpec.LimitScope;

import net.minecraft.block.state.IBlockState;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.Rotation;

/**
 * Every setting that a structure file can have: its name, which is the name of the builder method,
 * how its value is written, and the call on the builder. A setting that the builder gets needs one
 * row here; a test names a method without one.
 *
 * <p>Only the form of a value is known here. Whether the value makes sense is checked where that is
 * checked for the types of mods, in {@link DefinitionRegistry}.
 */
final class SettingTable {

    /** One setting. */
    static final class Row {
        final String name;
        /** How the value is written, to follow "must be". */
        final String form;
        /** Whether it says where a structure stands; a type has one such setting at most. */
        final boolean place;
        private final Setter setter;

        private Row(String name, String form, boolean place, Setter setter) {
            this.name = name;
            this.form = form;
            this.place = place;
            this.setter = setter;
        }

        /**
         * Gives the value to the builder.
         *
         * @return false when the value says the same as leaving the setting out
         * @throws WrongValue when the value is written in another form
         */
        boolean set(Builder builder, JsonElement value, DefinitionEnvironment env) throws WrongValue {
            return setter.set(builder, value, env);
        }
    }

    /** A value of another form than the setting has. The message says what is wrong, when more is known than that. */
    static final class WrongValue extends Exception {
        private static final long serialVersionUID = 1L;

        /** What else is wrong in the same value. */
        private final ArrayList<String> others = new ArrayList<>();

        private WrongValue(@Nullable String message) {
            super(message);
        }

        /** For a value with several wrong parts, at least one. */
        private static WrongValue of(List<String> all) {
            WrongValue first = new WrongValue(all.get(0));
            first.others.addAll(all.subList(1, all.size()));
            return first;
        }

        List<String> others() {
            return Collections.unmodifiableList(others);
        }
    }

    private interface Setter {
        boolean set(Builder builder, JsonElement value, DefinitionEnvironment env) throws WrongValue;
    }

    private interface Reading<T> {
        /** Null for a value that says the same as leaving the setting out. */
        @Nullable
        T read(JsonElement value, DefinitionEnvironment env) throws WrongValue;
    }

    /** One way to write a value. */
    private static final class Form<T> {
        private final String words;
        private final Reading<T> reading;

        private Form(String words, Reading<T> reading) {
            this.words = words;
            this.reading = reading;
        }
    }

    private static final Pattern NAMED = Pattern.compile("[a-z0-9_.-]+:[a-z0-9_./-]+");

    private static final Form<Integer> WHOLE = new Form<>("a whole number", (v, env) -> whole(v));
    private static final Form<Double> NUMBER = new Form<>("a number", (v, env) -> {
        check(v.isJsonPrimitive() && v.getAsJsonPrimitive().isNumber());
        return v.getAsDouble();
    });
    private static final Form<Boolean> YES_NO = new Form<>("true or false", (v, env) -> yes(v));
    private static final Form<Boolean> YES = new Form<>("true, or left out", (v, env) -> yes(v) ? true : null);
    private static final Form<String> TEXT = new Form<>("a text in quotation marks", (v, env) -> text(v));
    private static final Form<ResourceLocation> NAME = new Form<>("a name such as \"minecraft:plains\", in small letters", (v, env) -> named(v));
    private static final Form<int[]> LOWEST_HIGHEST = pair("a list of two whole numbers, the lowest and the highest y, such as [20, 60]");
    private static final Form<IBlockState> BLOCK = new Form<>("a block such as {\"name\": \"minecraft:stone\", \"properties\": {\"variant\": \"granite\"}}",
            SettingTable::block);
    private static final Form<Rotation> TURN = new Form<>("0, 90, 180 or 270", (v, env) -> {
        int turn = whole(v);
        check(turn >= 0 && turn < 360 && turn % 90 == 0);
        return Rotation.values()[turn / 90];
    });
    private static final Form<Limit> LIMIT = new Form<>("an object such as {\"limit\": 1, \"scope\": \"save\"}, with the scope \"save\" or \"dimension\"", (v, env) -> {
        JsonObject o = object(v, "limit", "scope");
        check(o.has("limit") && o.has("scope"));
        return new Limit(whole(o.get("limit")), word(LimitScope.class, o.get("scope")));
    });

    private static final class Limit {
        private final int most;
        private final LimitScope scope;

        private Limit(int most, LimitScope scope) {
            this.most = most;
            this.scope = scope;
        }
    }

    private static final class Bridge {
        private final PieceFile first;
        private final PieceFile middle;
        private final PieceFile second;
        private final int most;

        private Bridge(PieceFile first, PieceFile middle, PieceFile second, int most) {
            this.first = first;
            this.middle = middle;
            this.second = second;
            this.most = most;
        }
    }

    /** The place that goes together with another one: random rooms stand underground. */
    static final String RANDOM_ROOMS = "randomRooms";
    static final String UNDERGROUND = "underground";

    private static final Map<String, Row> ROWS = new LinkedHashMap<>();

    static {
        row("template", oneOrMore("the name of a template in a mod, such as \"mymod:tower\", or a list of them", NAME), each(Builder::template));
        row("packTemplate", oneOrMore("the name of a template in this folder, such as \"mypack:tower\", or a list of them", NAME), each(Builder::packTemplate));
        row("allowDimensions", list("whole numbers, such as [0, -1]", WHOLE), each(Builder::allowDimensions));
        row("denyDimensions", list("whole numbers, such as [0, -1]", WHOLE), each(Builder::denyDimensions));
        row("allowDimensionTypes", list("names of dimension types, such as [\"overworld\"]", TEXT), each(Builder::allowDimensionTypes));
        row("denyDimensionTypes", list("names of dimension types, such as [\"overworld\"]", TEXT), each(Builder::denyDimensionTypes));
        row("allowBiomes", list("biome names, such as [\"minecraft:plains\"], in small letters", NAME), each(Builder::allowBiomes));
        row("denyBiomes", list("biome names, such as [\"minecraft:plains\"], in small letters", NAME), each(Builder::denyBiomes));
        row("allowBiomeTypes", list("names of biome types, such as [\"FOREST\"]", TEXT), each(Builder::allowBiomeTypes));
        row("denyBiomeTypes", list("names of biome types, such as [\"FOREST\"]", TEXT), each(Builder::denyBiomeTypes));
        row("biomeCheck", word(BiomeCheck.class), Builder::biomeCheck);
        row("chance", NUMBER, Builder::chance);
        row("onlyOnRequest", YES, (b, yes) -> b.onlyOnRequest());
        row("spacing", WHOLE, Builder::spacing);
        row("spacingGroup", TEXT, Builder::spacingGroup);
        row("shareColumnsWith", list("names of spacing groups, such as [\"mymod:castles\"]", TEXT), each(Builder::shareColumnsWith));
        row("rotations", list("turns in degrees, from [0, 90, 180, 270]", TURN), (b, turns) -> b.rotations(turns.toArray(new Rotation[0])));
        row("occurrenceLimit", LIMIT, (b, limit) -> b.occurrenceLimit(limit.most, limit.scope));
        row("maxGroundVariation", WHOLE, Builder::maxGroundVariation);
        row("foundationDepth", WHOLE, Builder::foundationDepth);
        row("groundHeights", LOWEST_HIGHEST, (b, y) -> b.groundHeights(y[0], y[1]));
        row("softSlope", YES, (b, yes) -> b.softSlope());
        row("hillsideExcavation", YES_NO, Builder::hillsideExcavation);
        row("allowWater", YES_NO, Builder::allowWater);
        place(UNDERGROUND, LOWEST_HIGHEST, (b, y) -> b.underground(y[0], y[1]));
        row("undergroundShell", WHOLE, Builder::undergroundShell);
        row("undergroundCover", WHOLE, Builder::undergroundCover);
        row("cavePath", yesOr(StructureTypeSpec.DEFAULT_CAVE_PATH, "the longest way in blocks"), Builder::cavePath);
        row("surfacePath", yesOr(StructureTypeSpec.DEFAULT_SURFACE_PATH, "the longest way in blocks"), Builder::surfacePath);
        row("waySize", pair("a list of two whole numbers, the width and the height, such as [3, 3]"), (b, size) -> b.waySize(size[0], size[1]));
        row("wayLining", BLOCK, Builder::wayLining);
        place("caveFloor", LOWEST_HIGHEST, (b, y) -> b.caveFloor(y[0], y[1]));
        place("ceiling", LOWEST_HIGHEST, (b, y) -> b.ceiling(y[0], y[1]));
        row("ceilingFreeDistance", WHOLE, Builder::ceilingFreeDistance);
        place("sky", LOWEST_HIGHEST, (b, y) -> b.sky(y[0], y[1]));
        row("skyFreeDistance", WHOLE, Builder::skyFreeDistance);
        place("island", YES, (b, yes) -> b.island());
        row("islandFill", BLOCK, Builder::islandFill);
        place("ship", YES, (b, yes) -> b.ship());
        place("coast", YES, (b, yes) -> b.coast());
        row("waterDepth", pair("a list of two whole numbers, the least and the most blocks of water, such as [3, 40]"), (b, depth) -> b.waterDepth(depth[0], depth[1]));
        place("mountainSide", YES, (b, yes) -> b.mountainSide());
        place("bridge", new Form<>("an object such as {\"first\": {\"packTemplate\": \"mypack:start\"}, \"middle\": {\"packTemplate\": \"mypack:middle\"},"
                + " \"second\": {\"packTemplate\": \"mypack:end\"}, \"most\": 6}", SettingTable::bridge),
                (b, bridge) -> b.bridge(bridge.first, bridge.middle, bridge.second, bridge.most));
        row("bridgeLength", WHOLE, Builder::bridgeLength);
        place(RANDOM_ROOMS, new Form<>("an object such as {\"start\": {\"packTemplate\": \"mypack:start\"}, \"room\": [{\"packTemplate\": \"mypack:hall\","
                + " \"weight\": 1, \"least\": 0, \"most\": 4}], \"rooms\": [5, 12], \"size\": [64, 24]}", SettingTable::rooms), Builder::randomRooms);
    }

    private SettingTable() {
    }

    static Collection<Row> rows() {
        return Collections.unmodifiableCollection(ROWS.values());
    }

    @Nullable
    static Row row(String name) {
        return ROWS.get(name);
    }

    private static <T> void row(String name, Form<T> form, BiConsumer<Builder, T> call) {
        add(name, form, false, call);
    }

    private static <T> void place(String name, Form<T> form, BiConsumer<Builder, T> call) {
        add(name, form, true, call);
    }

    private static <T> void add(String name, Form<T> form, boolean place, BiConsumer<Builder, T> call) {
        ROWS.put(name, new Row(name, form.words, place, (builder, value, env) -> {
            T read = form.reading.read(value, env);
            if (read != null) {
                call.accept(builder, read);
            }
            return read != null;
        }));
    }

    /** For a method that takes one value, or any number of them. */
    private static <T> BiConsumer<Builder, List<T>> each(BiConsumer<Builder, T> call) {
        return (builder, values) -> values.forEach(v -> call.accept(builder, v));
    }

    private static <T> Form<List<T>> list(String of, Form<T> each) {
        return new Form<>("a list of " + of, (v, env) -> {
            check(v.isJsonArray());
            return all(v.getAsJsonArray(), each, env);
        });
    }

    private static <T> Form<List<T>> oneOrMore(String words, Form<T> each) {
        return new Form<>(words, (v, env) -> v.isJsonArray() ? all(v.getAsJsonArray(), each, env) : Collections.singletonList(each.reading.read(v, env)));
    }

    private static <T> List<T> all(JsonArray values, Form<T> each, DefinitionEnvironment env) throws WrongValue {
        List<T> all = new ArrayList<>();
        for (JsonElement value : values) {
            try {
                all.add(each.reading.read(value, env));
            } catch (WrongValue e) {
                throw e.getMessage() != null ? e : new WrongValue(StrictJson.shown(value) + " is not " + each.words);
            }
        }
        return all;
    }

    private static Form<int[]> pair(String words) {
        return new Form<>(words, (v, env) -> {
            check(v.isJsonArray() && v.getAsJsonArray().size() == 2);
            return new int[] {whole(v.getAsJsonArray().get(0)), whole(v.getAsJsonArray().get(1))};
        });
    }

    private static Form<Integer> yesOr(int usual, String number) {
        return new Form<>("true, or " + number + " as a whole number; true is " + usual, (v, env) ->
                SidecarReader.integerOrNull(v) != null ? SidecarReader.integerOrNull(v) : yes(v) ? (Integer) usual : null);
    }

    private static <E extends Enum<E>> Form<E> word(Class<E> of) {
        StringBuilder words = new StringBuilder();
        for (E e : of.getEnumConstants()) {
            words.append(words.length() == 0 ? "" : " or ").append('"').append(e.name().toLowerCase(Locale.ROOT)).append('"');
        }
        return new Form<>(words.toString(), (v, env) -> word(of, v));
    }

    private static <E extends Enum<E>> E word(Class<E> of, JsonElement value) throws WrongValue {
        String text = text(value);
        for (E e : of.getEnumConstants()) {
            if (e.name().toLowerCase(Locale.ROOT).equals(text)) {
                return e;
            }
        }
        throw new WrongValue(null);
    }

    private static IBlockState block(JsonElement value, DefinitionEnvironment env) throws WrongValue {
        JsonObject block = object(value, "name", "properties");
        check(block.has("name"));
        String name = named(block.get("name")).toString();
        Map<String, String> properties = new HashMap<>();
        if (block.has("properties")) {
            check(block.get("properties").isJsonObject());
            for (Map.Entry<String, JsonElement> property : block.getAsJsonObject("properties").entrySet()) {
                // A number or true is as clear as the same in quotation marks.
                check(property.getValue().isJsonPrimitive());
                properties.put(property.getKey(), property.getValue().getAsString());
            }
        }
        IBlockState state;
        try {
            state = env.resolveBlock(name, properties);
        } catch (IllegalArgumentException e) {
            throw new WrongValue("block " + name + ": " + e.getMessage());
        }
        if (state == null) {
            throw new WrongValue("no block has the name " + StrictJson.shown(name));
        }
        return state;
    }

    /** The parts of a value that is an object. A wrong part does not end the reading, so that every wrong one is named. */
    private static final class Parts {
        private final JsonObject object;
        private final String where;
        private final List<String> wrong;

        /**
         * @param where what each problem begins with, to say which object it is about
         * @param wrong takes the problems
         * @param names the parts that there are
         */
        private Parts(JsonObject object, String where, List<String> wrong, String... names) {
            this.object = object;
            this.where = where;
            this.wrong = wrong;
            for (Map.Entry<String, JsonElement> entry : object.entrySet()) {
                if (!Arrays.asList(names).contains(entry.getKey())) {
                    wrong.add(where + "it has no part " + StrictJson.shown(entry.getKey()));
                }
            }
        }

        /** Null when the part is wrong. */
        @Nullable
        private <T> T read(Part<T> part) {
            try {
                return part.read(object);
            } catch (WrongValue e) {
                wrong.add(where + e.getMessage());
                return null;
            }
        }
    }

    private interface Part<T> {
        T read(JsonObject of) throws WrongValue;
    }

    private static Bridge bridge(JsonElement value, DefinitionEnvironment env) throws WrongValue {
        check(value.isJsonObject());
        List<String> wrong = new ArrayList<>();
        Parts bridge = new Parts(value.getAsJsonObject(), "", wrong, "first", "middle", "second", "most");
        PieceFile first = bridge.read(o -> piece(o, "first"));
        PieceFile middle = bridge.read(o -> piece(o, "middle"));
        PieceFile second = bridge.read(o -> piece(o, "second"));
        Integer most = bridge.read(o -> whole(o, "most", null));
        if (!wrong.isEmpty()) {
            throw WrongValue.of(wrong);
        }
        return new Bridge(first, middle, second, most);
    }

    /** The parts are the methods of the builder of a room set, and the start room it begins with. */
    private static RoomSet rooms(JsonElement value, DefinitionEnvironment env) throws WrongValue {
        check(value.isJsonObject());
        List<String> wrong = new ArrayList<>();
        List<Consumer<RoomSet.Builder>> calls = new ArrayList<>();
        Parts set = new Parts(value.getAsJsonObject(), "", wrong, "start", "room", "rooms", "size");
        PieceFile start = set.read(o -> piece(o, "start"));
        JsonArray list = set.read(o -> {
            if (!o.has("room") || !o.get("room").isJsonArray()) {
                throw new WrongValue("its part \"room\" must be a list of rooms");
            }
            return o.getAsJsonArray("room");
        });
        for (int i = 0; list != null && i < list.size(); i++) {
            String where = "room " + (i + 1) + ": ";
            if (!list.get(i).isJsonObject()) {
                wrong.add(where + "it must be " + A_PIECE + ", it is " + StrictJson.shown(list.get(i)));
                continue;
            }
            Parts room = new Parts(list.get(i).getAsJsonObject(), where, wrong, "template", "packTemplate", "weight", "least", "most");
            PieceFile file = room.read(o -> file(o, "it"));
            Integer weight = room.read(o -> whole(o, "weight", 1));
            Integer least = room.read(o -> whole(o, "least", 0));
            Integer most = room.read(o -> whole(o, "most", RoomSet.NO_LIMIT));
            calls.add(builder -> builder.room(file, weight, least, most));
        }
        if (value.getAsJsonObject().has("rooms")) {
            int[] rooms = set.read(o -> two(o, "rooms", "the fewest and the most rooms"));
            calls.add(builder -> builder.rooms(rooms[0], rooms[1]));
        }
        if (value.getAsJsonObject().has("size")) {
            int[] size = set.read(o -> two(o, "size", "the largest width and height"));
            calls.add(builder -> builder.size(size[0], size[1]));
        }
        if (!wrong.isEmpty()) {
            throw WrongValue.of(wrong);
        }
        RoomSet.Builder builder = RoomSet.builder(start);
        calls.forEach(call -> call.accept(builder));
        return builder.build();
    }

    static final String LOOT_FORM = "an object such as {\"all\": \"minecraft:chests/simple_dungeon\", \"markers\": {\"boss\": \"mypack:boss\"}}, with one of the two or both";

    /** Which loot the chests get. Not a setting of the builder, because a mod fills its chests in code. */
    static LootRule loot(JsonElement value) throws WrongValue {
        check(value.isJsonObject());
        List<String> wrong = new ArrayList<>();
        Parts loot = new Parts(value.getAsJsonObject(), "", wrong, "all", "markers");
        ResourceLocation all = loot.read(o -> o.has("all") ? table(o.get("all"), "\"all\"") : null);
        JsonObject named = loot.read(o -> {
            if (o.has("markers") && !o.get("markers").isJsonObject()) {
                throw new WrongValue("its part \"markers\" must be an object with a loot table for each marker name");
            }
            return o.getAsJsonObject("markers");
        });
        Map<String, ResourceLocation> markers = new LinkedHashMap<>();
        if (named != null) {
            for (Map.Entry<String, JsonElement> entry : named.entrySet()) {
                loot.read(o -> markers.put(entry.getKey(), table(entry.getValue(), "marker " + StrictJson.shown(entry.getKey()))));
            }
        }
        if (!wrong.isEmpty()) {
            throw WrongValue.of(wrong);
        }
        check(all != null || !markers.isEmpty());
        return new LootRule(all, markers);
    }

    private static ResourceLocation table(JsonElement value, String whose) throws WrongValue {
        try {
            return named(value);
        } catch (WrongValue e) {
            throw new WrongValue("the loot table of " + whose + " is " + StrictJson.shown(value) + ", but a loot table has " + NAME.words);
        }
    }

    private static final String A_PIECE = "an object such as {\"packTemplate\": \"mypack:hall\"}";

    private static PieceFile piece(JsonObject of, String part) throws WrongValue {
        JsonElement value = of.get(part);
        if (value == null) {
            throw new WrongValue("its part \"" + part + "\" is missing");
        }
        String what = "its part \"" + part + "\"";
        if (!value.isJsonObject()) {
            throw new WrongValue(what + " must be " + A_PIECE + ", it is " + StrictJson.shown(value));
        }
        for (Map.Entry<String, JsonElement> entry : value.getAsJsonObject().entrySet()) {
            if (!entry.getKey().equals("template") && !entry.getKey().equals("packTemplate")) {
                throw new WrongValue(what + " has no part " + StrictJson.shown(entry.getKey()));
            }
        }
        return file(value.getAsJsonObject(), what);
    }

    /** The one template that an object names. */
    private static PieceFile file(JsonObject of, String what) throws WrongValue {
        JsonElement jar = of.get("template");
        JsonElement pack = of.get("packTemplate");
        if ((jar == null) == (pack == null)) {
            throw new WrongValue(what + " needs either \"template\", from a mod, or \"packTemplate\", from this folder");
        }
        try {
            return jar != null ? PieceFile.jar(named(jar)) : PieceFile.pack(named(pack));
        } catch (WrongValue e) {
            throw new WrongValue(what + " names " + StrictJson.shown(jar != null ? jar : pack) + ", but " + (e.getMessage() != null ? e.getMessage() : "a template has " + NAME.words));
        }
    }

    /** @param usual the number when the part is left out, or null for a part that is needed */
    private static int whole(JsonObject of, String part, @Nullable Integer usual) throws WrongValue {
        JsonElement value = of.get(part);
        if (value == null && usual != null) {
            return usual;
        }
        Integer number = SidecarReader.integerOrNull(value);
        if (number == null) {
            throw new WrongValue("its part \"" + part + "\" must be a whole number" + (value == null ? "" : ", it is " + StrictJson.shown(value)));
        }
        return number;
    }

    private static int[] two(JsonObject of, String part, String what) throws WrongValue {
        try {
            return pair("").reading.read(of.get(part), null);
        } catch (WrongValue e) {
            throw new WrongValue("its part \"" + part + "\" must be a list of two whole numbers, " + what);
        }
    }

    private static JsonObject object(JsonElement value, String... names) throws WrongValue {
        check(value.isJsonObject());
        for (Map.Entry<String, JsonElement> entry : value.getAsJsonObject().entrySet()) {
            if (!Arrays.asList(names).contains(entry.getKey())) {
                throw new WrongValue("it has no part " + StrictJson.shown(entry.getKey()));
            }
        }
        return value.getAsJsonObject();
    }

    private static ResourceLocation named(JsonElement value) throws WrongValue {
        String text = text(value);
        check(NAMED.matcher(text).matches());
        if (text.indexOf(':') == 1) {
            // The game reads such a name as one of its own.
            throw new WrongValue(StrictJson.shown(text) + " has one letter before the colon; the game cannot read such a name, it needs 2 or more");
        }
        return new ResourceLocation(text);
    }

    private static String text(JsonElement value) throws WrongValue {
        check(value.isJsonPrimitive() && value.getAsJsonPrimitive().isString());
        if (value.getAsString().isEmpty()) {
            throw new WrongValue("a text in quotation marks is empty");
        }
        // A line break would begin a new line in the log.
        if (!value.getAsString().chars().noneMatch(Character::isISOControl)) {
            throw new WrongValue(StrictJson.shown(value) + " has a line break, a tab or another control character in it; write \\\\ for a single \\");
        }
        return value.getAsString();
    }

    private static boolean yes(JsonElement value) throws WrongValue {
        check(value.isJsonPrimitive() && value.getAsJsonPrimitive().isBoolean());
        return value.getAsBoolean();
    }

    private static int whole(JsonElement value) throws WrongValue {
        Integer number = SidecarReader.integerOrNull(value);
        check(number != null);
        return number;
    }

    private static void check(boolean right) throws WrongValue {
        if (!right) {
            throw new WrongValue(null);
        }
    }
}
