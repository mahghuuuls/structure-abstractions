package com.mahghuuuls.structureabstractions.definition;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.StringJoiner;
import java.util.regex.Pattern;

import javax.annotation.Nullable;

import net.minecraft.util.ResourceLocation;

/**
 * The templates a pack maker puts in the library's config folder, at {@value #FOLDER}{@code
 * /<namespace>/<path>}. A structure type names its template; {@link PackFiles} searches the folder
 * for the files that name themselves. No file outside it is ever opened.
 */
public final class PackTemplates implements TemplateFiles {

    /** The template folder, relative to the game's config folder. */
    public static final String FOLDER = "structureabstractions/templates";

    /** One part of a name. Dots at the end would be another folder, or another name, to some operating systems. */
    private static final Pattern PART = Pattern.compile("[a-z0-9_.-]*[a-z0-9_-]");

    private final File folder;

    public PackTemplates(File folder) {
        this.folder = folder;
    }

    /** The template folder of a game whose config folder is given. */
    public static PackTemplates inConfigFolder(File configFolder) {
        return new PackTemplates(new File(configFolder, FOLDER));
    }

    /** Why no file can have this name, or null when one can. */
    @Nullable
    static String nameProblem(ResourceLocation template) {
        return allowed(template.getNamespace() + "/" + template.getPath()) ? null : "pack template " + template + " has a name that is not allowed: " + ALLOWED;
    }

    /** What a name may have, for messages. */
    static final String ALLOWED = "use small letters, digits, _ - . and /, with no part that is empty or ends with a dot";

    /** Whether a file of the folder can have this name, given with the folders it lies in and without its ending. */
    static boolean allowed(String name) {
        for (String part : name.split("/", -1)) {
            if (!PART.matcher(part).matches()) {
                return false;
            }
        }
        return true;
    }

    File folder() {
        return folder;
    }

    @Nullable
    @Override
    public InputStream open(ResourceLocation template, String ending) throws IOException {
        String wrong = nameProblem(template);
        if (wrong != null) {
            throw new IOException(wrong);
        }
        File file = file(template, ending);
        if (!file.isFile()) {
            return null;
        }
        // A link inside the folder can still lead out of it.
        if (!file.toPath().toRealPath().startsWith(folder.toPath().toRealPath())) {
            throw new IOException(file.getAbsolutePath() + " leads out of the template folder");
        }
        return new FileInputStream(file);
    }

    @Override
    public String place(ResourceLocation template, String ending) {
        return file(template, ending).getAbsolutePath();
    }

    /** A pack maker needs the path to find the file. */
    @Override
    public String name(ResourceLocation template, String... endings) {
        StringJoiner files = new StringJoiner(" or ", "pack template " + template + " (", ")");
        for (String ending : endings) {
            files.add(place(template, ending));
        }
        return files.toString();
    }

    private File file(ResourceLocation template, String ending) {
        return new File(new File(folder, template.getNamespace()), template.getPath() + ending);
    }
}
