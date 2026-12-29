package com.mahghuuuls.structureabstractions.definition;

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

import javax.annotation.Nullable;

import net.minecraft.util.ResourceLocation;

/**
 * Finds the files in the pack template folder that the library reads by itself, beside the
 * templates that others name: {@code <folder>/<name>.structure.json} has the id {@code
 * <folder>:<name>}. Folders inside a folder belong to the name.
 */
final class PackFiles {

    /** One file that was found, or a place where one could not be looked for. */
    static final class Found {
        /** The id that the place of the file gives it; null when there is a problem. */
        @Nullable
        final ResourceLocation id;
        /** The file as messages name it. */
        final String place;
        @Nullable
        final String problem;

        /** The place inside the folder, the same on every system. */
        private final String name;

        private Found(@Nullable ResourceLocation id, String name, Path place, @Nullable String problem) {
            this.id = id;
            this.name = name;
            this.place = place.toAbsolutePath().toString();
            this.problem = problem;
        }
    }

    private final String ending;
    private final List<Found> found = new ArrayList<>();

    private PackFiles(String ending) {
        this.ending = ending;
    }

    /** Every file with that ending, always in the same order, whatever order the disk gives. */
    static List<Found> all(PackTemplates packs, String ending) {
        PackFiles files = new PackFiles(ending);
        Path root = packs.folder().toPath();
        if (Files.isDirectory(root)) {
            files.look(root, "");
        }
        files.found.sort(Comparator.comparing(f -> f.name));
        return Collections.unmodifiableList(files.found);
    }

    /** @param name the names of the folders down to this one, each with a slash after it */
    private void look(Path folder, String name) {
        try (DirectoryStream<Path> inside = Files.newDirectoryStream(folder)) {
            Path real = folder.toRealPath();
            for (Path path : inside) {
                String own = path.getFileName().toString();
                if (!Files.isDirectory(path)) {
                    file(path, name + own);
                } else if (path.toRealPath().equals(real.resolve(own))) {
                    look(path, name + own + "/");
                } else {
                    // It could lead out of the folder, or back to a folder above it.
                    found.add(new Found(null, name + own, path, "is a link to another folder; the library does not look for its files there"));
                }
            }
        } catch (IOException | RuntimeException e) {
            found.add(new Found(null, name, folder, "cannot be searched: " + e));
        }
    }

    private void file(Path path, String name) {
        String small = name.toLowerCase(Locale.ROOT);
        if (small.endsWith(ending + ".txt")) {
            found.add(new Found(null, name, path, "is not read, because its name must end with " + ending + ", without .txt"));
        }
        if (!small.endsWith(ending)) {
            return;
        }
        String id = name.substring(0, name.length() - ending.length());
        int slash = id.indexOf('/');
        if (slash < 0) {
            found.add(new Found(null, name, path, "must lie in a folder of its own inside " + PackTemplates.FOLDER + "; the name of that folder is the first part of the id"));
        } else if (slash == 1) {
            found.add(new Found(null, name, path, "lies in a folder with a name of one letter; the game cannot read such a name, so give the folder a name of 2 letters or more"));
        } else if (!name.endsWith(ending) || !PackTemplates.allowed(id)) {
            found.add(new Found(null, name, path, "has a name that is not allowed: " + PackTemplates.ALLOWED));
        } else {
            found.add(new Found(new ResourceLocation(id.substring(0, slash), id.substring(slash + 1)), name, path, null));
        }
    }
}
