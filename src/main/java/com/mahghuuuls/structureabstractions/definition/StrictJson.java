package com.mahghuuuls.structureabstractions.definition;

import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.StringReader;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.annotation.Nullable;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import com.google.gson.internal.LazilyParsedNumber;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import com.google.gson.stream.MalformedJsonException;

/**
 * Reads a file that a person wrote by hand. It is stricter than the usual reader: a name that
 * stands twice, text after the end, a file that is too large or nested too deeply and an empty
 * file are problems, each with its place in the file. A few things that JSON does not allow and
 * that have one meaning only are read, such as {@code TRUE}.
 */
final class StrictJson {

    /** The largest file that is read, in bytes. */
    static final int MOST_BYTES = 1024 * 1024;
    /** The deepest that objects and lists may stand in each other. */
    static final int MOST_LEVELS = 64;

    private static final Pattern PLACE = Pattern.compile("at line (\\d+) column (\\d+)");

    private final JsonReader in;
    private final List<String> problems;

    private StrictJson(JsonReader in, List<String> problems) {
        this.in = in;
        this.problems = problems;
    }

    /**
     * Reads the one object of a file.
     *
     * @return the object, or null when the text cannot be read; the problems then say why. A name
     *         that stands twice is a problem too, but the rest is read and the first value counts
     */
    @Nullable
    static JsonObject read(InputStream file, List<String> problems) throws IOException {
        String text = text(file, problems);
        if (text == null) {
            return null;
        }
        JsonReader in = new JsonReader(new StringReader(text));
        try {
            JsonElement root = new StrictJson(in, problems).value(1);
            if (!atEnd(in)) {
                problems.add("there is text after the end of the object" + place(in.toString()) + "; nothing may follow its last }");
            } else if (root.isJsonObject()) {
                return root.getAsJsonObject();
            } else {
                problems.add("the file must be one object, in { and }");
            }
        } catch (TooDeep e) {
            problems.add("objects and lists stand in each other more than " + MOST_LEVELS + " levels deep" + place(in.toString()));
        } catch (EOFException e) {
            problems.add("the file ends too early: a closing }, ] or quotation mark is missing" + place(e.getMessage()));
        } catch (NumberFormatException e) {
            problems.add(wrongBackslash(place(in.toString())));
        } catch (MalformedJsonException e) {
            problems.add(isWrongBackslash(e) ? wrongBackslash(place(e.getMessage())) : "this is not JSON" + place(e.getMessage())
                    + ": look for a comma, a colon, a bracket or a quotation mark that is missing or too much there or just before");
        }
        return null;
    }

    /** The game's own version of the JSON reader throws a NumberFormatException for four wrong letters after \\u; a newer one that a loader can bring has a text for it. */
    private static boolean isWrongBackslash(MalformedJsonException e) {
        String message = String.valueOf(e.getMessage());
        return message.startsWith("Invalid escape sequence") || message.startsWith("Malformed Unicode escape");
    }

    private static String wrongBackslash(String place) {
        return "a text has a \\ before a letter that has no meaning there" + place + "; write \\\\ for a single \\";
    }

    private static boolean atEnd(JsonReader in) throws IOException {
        try {
            return in.peek() == JsonToken.END_DOCUMENT;
        } catch (MalformedJsonException e) {
            return false;
        }
    }

    /** The place a message of the JSON reader names, as text to follow another. */
    private static String place(@Nullable String message) {
        Matcher m = PLACE.matcher(String.valueOf(message));
        return m.find() ? ", line " + m.group(1) + ", column " + m.group(2) : "";
    }

    @Nullable
    private static String text(InputStream file, List<String> problems) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        byte[] some = new byte[8192];
        for (int n = file.read(some); n >= 0; n = file.read(some)) {
            bytes.write(some, 0, n);
            if (bytes.size() > MOST_BYTES) {
                problems.add("the file is larger than 1 MiB (" + MOST_BYTES + " bytes)");
                return null;
            }
        }
        String text;
        try {
            text = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes.toByteArray())).toString();
        } catch (CharacterCodingException e) {
            problems.add("the file is not saved as UTF-8; choose UTF-8 as the encoding when you save it");
            return null;
        }
        if (text.replace("\ufeff", "").trim().isEmpty()) {
            problems.add("the file is empty");
            return null;
        }
        return text;
    }

    private JsonElement value(int level) throws IOException {
        JsonToken next = in.peek();
        if ((next == JsonToken.BEGIN_OBJECT || next == JsonToken.BEGIN_ARRAY) && level > MOST_LEVELS) {
            throw new TooDeep();
        }
        switch (next) {
            case BEGIN_OBJECT:
                return object(level);
            case BEGIN_ARRAY:
                JsonArray list = new JsonArray();
                in.beginArray();
                while (in.hasNext()) {
                    list.add(value(level + 1));
                }
                in.endArray();
                return list;
            case STRING:
                return new JsonPrimitive(in.nextString());
            case NUMBER:
                return new JsonPrimitive(new LazilyParsedNumber(in.nextString()));
            case BOOLEAN:
                return new JsonPrimitive(in.nextBoolean());
            default:
                in.nextNull();
                return JsonNull.INSTANCE;
        }
    }

    private JsonObject object(int level) throws IOException {
        JsonObject object = new JsonObject();
        in.beginObject();
        while (in.hasNext()) {
            String name = in.nextName();
            String place = place(in.toString());
            JsonElement value = value(level + 1);
            if (object.has(name) && StructureFileReader.enough(problems)) {
                continue;
            }
            if (object.has(name)) {
                problems.add(shown(name) + " stands twice" + place + "; it may stand once");
            } else {
                object.add(name, value);
            }
        }
        in.endObject();
        return object;
    }

    private static final int MOST_SHOWN = 60;

    /** A text from a file as a message shows it: in quotation marks, on one line and not too long. */
    static String shown(String text) {
        return new JsonPrimitive(text.length() <= MOST_SHOWN ? text : text.substring(0, MOST_SHOWN) + "...").toString();
    }

    /** A value from a file as a message shows it: on one line and not too long. */
    static String shown(JsonElement value) {
        String text = value.toString();
        return text.length() <= MOST_SHOWN ? text : text.substring(0, MOST_SHOWN) + "...";
    }

    private static final class TooDeep extends IOException {
        private static final long serialVersionUID = 1L;
    }
}
