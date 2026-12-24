package com.mahghuuuls.structureabstractions.api;

import net.minecraft.util.ResourceLocation;

/** The template file of one piece of a structure: in a mod's jar, or one that a pack maker provides. Immutable. */
public final class PieceFile {

    private final ResourceLocation template;
    private final boolean pack;

    private PieceFile(ResourceLocation template, boolean pack) {
        this.template = template;
        this.pack = pack;
    }

    /** Read from {@code assets/<namespace>/structures/<path>.nbt}, as {@link StructureTypeSpec.Builder#template}. */
    public static PieceFile jar(ResourceLocation template) {
        return new PieceFile(template, false);
    }

    /** Read from the pack template folder, as {@link StructureTypeSpec.Builder#packTemplate}. */
    public static PieceFile pack(ResourceLocation template) {
        return new PieceFile(template, true);
    }

    public ResourceLocation template() {
        return template;
    }

    /** True for a file from the pack template folder. */
    public boolean isPack() {
        return pack;
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof PieceFile && template.equals(((PieceFile) o).template) && pack == ((PieceFile) o).pack;
    }

    @Override
    public int hashCode() {
        return template.hashCode() * 2 + (pack ? 1 : 0);
    }

    @Override
    public String toString() {
        return template + (pack ? " (pack)" : "");
    }
}
