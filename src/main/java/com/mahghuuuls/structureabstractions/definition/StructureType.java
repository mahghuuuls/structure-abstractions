package com.mahghuuuls.structureabstractions.definition;

import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

import com.mahghuuuls.structureabstractions.api.StructureTypeSpec;
import com.mahghuuuls.structureabstractions.geometry.Rotation;

import net.minecraft.util.ResourceLocation;

/**
 * A registered structure type after loading: its spec, its loaded templates, its allowed
 * rotations, and whether it is enabled. A disabled type keeps the reasons it was disabled.
 * Immutable.
 */
public final class StructureType {

    private final ResourceLocation id;
    private final StructureTypeSpec spec;
    private final List<Template> templates;
    private final Set<Rotation> rotations;
    private final List<String> disabledReasons;

    /**
     * Normally built by {@link DefinitionRegistry} while loading; public so tools and tests can
     * build a type from already loaded templates.
     */
    public StructureType(ResourceLocation id, StructureTypeSpec spec, List<Template> templates, Set<Rotation> rotations, List<String> disabledReasons) {
        this.id = id;
        this.spec = spec;
        this.templates = Collections.unmodifiableList(templates);
        this.rotations = Collections.unmodifiableSet(rotations.isEmpty() ? EnumSet.noneOf(Rotation.class) : EnumSet.copyOf(rotations));
        this.disabledReasons = Collections.unmodifiableList(disabledReasons);
    }

    public ResourceLocation id() {
        return id;
    }

    public StructureTypeSpec spec() {
        return spec;
    }

    /** Loaded templates; empty when the type is disabled. */
    public List<Template> templates() {
        return templates;
    }

    /** Allowed rotations in the library's rotation terms. */
    public Set<Rotation> rotations() {
        return rotations;
    }

    public boolean enabled() {
        return disabledReasons.isEmpty();
    }

    public List<String> disabledReasons() {
        return disabledReasons;
    }
}
