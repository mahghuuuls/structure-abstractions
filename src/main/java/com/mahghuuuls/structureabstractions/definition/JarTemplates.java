package com.mahghuuuls.structureabstractions.definition;

import java.io.InputStream;

import javax.annotation.Nullable;

import net.minecraft.util.ResourceLocation;

/** The templates in mods' jars, at {@code assets/<namespace>/structures/<path>}. */
public final class JarTemplates implements TemplateFiles {

    @Nullable
    @Override
    public InputStream open(ResourceLocation template, String ending) {
        return JarTemplates.class.getClassLoader().getResourceAsStream(place(template, ending));
    }

    @Override
    public String place(ResourceLocation template, String ending) {
        return "assets/" + template.getNamespace() + "/structures/" + template.getPath() + ending;
    }
}
