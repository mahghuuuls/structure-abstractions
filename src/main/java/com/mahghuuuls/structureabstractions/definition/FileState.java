package com.mahghuuuls.structureabstractions.definition;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.util.ResourceLocation;

/** What the library found in one file of the pack template folder, at the start of the game or when it was asked to check. Immutable. */
public final class FileState {

    /** The file with the folders it lies in, seen from the pack template folder. */
    public final String name;
    /** What the file is for, such as the type it registers; null when its place gives it no id. */
    @Nullable
    public final ResourceLocation id;
    /** What is wrong with it; a file with any problem is not used. */
    public final List<String> problems;
    /** What does not stop it, but should be known. */
    public final List<String> notes;

    FileState(String name, @Nullable ResourceLocation id, List<String> problems, List<String> notes) {
        this.name = name;
        this.id = id;
        this.problems = StructureFileReader.named(Collections.unmodifiableList(new ArrayList<>(problems)));
        this.notes = Collections.unmodifiableList(new ArrayList<>(notes));
    }

    /** Whether a person who writes this means the file: its name, or the id of what it is for. */
    public boolean isCalled(String written) {
        return isCalled(written, name, id);
    }

    static boolean isCalled(String written, String name, @Nullable ResourceLocation id) {
        return written.equals(name) || id != null && written.equals(id.toString());
    }

    /** How many problems it has, in words; above a number they are not counted. */
    public String count() {
        return StructureFileReader.enough(problems) ? "more than " + (problems.size() - 1) + " problems" : problems.size() + " problem(s)";
    }
}
