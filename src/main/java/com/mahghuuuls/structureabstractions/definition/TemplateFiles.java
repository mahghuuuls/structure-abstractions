package com.mahghuuuls.structureabstractions.definition;

import java.io.IOException;
import java.io.InputStream;

import javax.annotation.Nullable;

import net.minecraft.util.ResourceLocation;

/**
 * One source of template files: the mods' jars, the pack template folder or an operator's exports.
 * What a file must hold is the same for every source and belongs to {@link TemplateReader}.
 */
public interface TemplateFiles {

    /** The ending of the structure file. */
    String STRUCTURE = ".nbt";
    /** The ending of the optional sidecar with the declarations. */
    String SIDECAR = ".sa.json";

    /** Opens one file of a template, or returns null when there is none. */
    @Nullable
    InputStream open(ResourceLocation template, String ending) throws IOException;

    /** Where that file belongs, for messages. */
    String place(ResourceLocation template, String ending);

    /**
     * How a message names the template when something is wrong in the file with that ending, or in
     * one of several. The author of a jar's or an export's template knows the place.
     */
    default String name(ResourceLocation template, String... endings) {
        return "template " + template;
    }
}
