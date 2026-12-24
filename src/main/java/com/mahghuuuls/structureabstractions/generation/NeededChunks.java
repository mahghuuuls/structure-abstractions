package com.mahghuuuls.structureabstractions.generation;

import com.mahghuuuls.structureabstractions.api.RequiredChunks;
import com.mahghuuuls.structureabstractions.api.StructureTypeSpec;
import com.mahghuuuls.structureabstractions.definition.StructureType;
import com.mahghuuuls.structureabstractions.definition.Template;
import com.mahghuuuls.structureabstractions.definition.TemplateView;
import com.mahghuuuls.structureabstractions.geometry.Box;
import com.mahghuuuls.structureabstractions.geometry.Rotation;
import java.util.List;
import javax.annotation.Nullable;

/** The one rule for which land must exist before a structure is placed outside world generation. */
final class NeededChunks {

    private NeededChunks() {
    }

    /**
     * The columns whose terrain a placement needs: its extent, and what its placement mode reads
     * around it. The dimension is not known here, so a ground type that names more than the
     * overworld gets what it would read below a roof.
     */
    static Box columns(StructureType type, TemplateView view, int anchorX, int anchorZ) {
        return columns(type, view, anchorX, anchorZ, mode(type));
    }

    private static Box columns(StructureType type, TemplateView view, int anchorX, int anchorZ, @Nullable SiteMode mode) {
        return mode == null ? view.extent().offset(anchorX, 0, anchorZ) : mode.columns(type.spec(), view, anchorX, anchorZ);
    }

    /** The mode whose reading is counted, or null when only the extent is. */
    @Nullable
    private static SiteMode mode(StructureType type) {
        StructureTypeSpec spec = type.spec();
        switch (spec.placementMode()) {
            case UNDERGROUND:
                return UndergroundMode.INSTANCE;
            case CAVE_FLOOR:
                return FloorMode.CAVE;
            case CEILING:
                return CeilingMode.INSTANCE;
            case SURFACE:
                return namesMoreThanTheOverworld(spec) ? FloorMode.GROUND : null;
            default:
                return null;
        }
    }

    private static boolean namesMoreThanTheOverworld(StructureTypeSpec spec) {
        return !spec.allowedDimensionTypes().isEmpty() || spec.allowedDimensions().stream().anyMatch(d -> d != 0);
    }

    /**
     * The chunks that must be loaded and decorated. They cover every template of the type, because
     * the template is drawn from the world seed and the answer must not depend on it.
     * <p>
     * A chunk's own decoration is centred 8 to 23 blocks east and south of its corner and can
     * reach up to 31 blocks, so every chunk whose corner lies up to 31 blocks west or north of the
     * structure must already be decorated; starting 23 blocks out, rounded down to a whole chunk,
     * always includes them (sometimes one chunk more). The chunks one block around the structure
     * must be loaded, so blocks such as chests that look at their neighbours load nothing.
     */
    static RequiredChunks of(StructureType type, int anchorX, int anchorZ, Rotation rotation) {
        return read(type, anchorX, anchorZ, rotation, mode(type));
    }

    /** As {@link #of(StructureType, int, int, Rotation)} for land that is known, which may need less. */
    static RequiredChunks of(StructureType type, int anchorX, int anchorZ, Rotation rotation, SiteMode mode) {
        return read(type, anchorX, anchorZ, rotation, mode);
    }

    /** As {@link #of(StructureType, int, int, Rotation, SiteMode)}, for a turn that is found among several. */
    static RequiredChunks of(StructureType type, int anchorX, int anchorZ, List<Rotation> rotations, SiteMode mode) {
        RequiredChunks all = null;
        for (Rotation rotation : rotations) {
            RequiredChunks one = read(type, anchorX, anchorZ, rotation, mode);
            all = all == null ? one : new RequiredChunks(Math.min(all.minChunkX(), one.minChunkX()), Math.min(all.minChunkZ(), one.minChunkZ()),
                    Math.max(all.maxChunkX(), one.maxChunkX()), Math.max(all.maxChunkZ(), one.maxChunkZ()));
        }
        return all;
    }

    private static RequiredChunks read(StructureType type, int anchorX, int anchorZ, Rotation rotation, @Nullable SiteMode mode) {
        Box read = null;
        if (type.rooms() != null && mode != null) {
            // Which rooms it gets is not known here, so the largest structure counts.
            int side = type.rooms().width() - 1;
            int around = mode.reach(type.spec());
            read = Box.between(anchorX - around, 0, anchorZ - around, anchorX + side + around, 0, anchorZ + side + around);
        }
        for (Template template : type.templates()) {
            TemplateView view = template.view(rotation);
            Box columns = SoftSlope.columns(type, view, anchorX, anchorZ, columns(type, view, anchorX, anchorZ, mode));
            read = read == null ? columns : read.union(columns);
        }
        if (read == null) {
            throw new IllegalArgumentException("structure type " + type.id() + " has no template");
        }
        return new RequiredChunks((read.minX() - 23) >> 4, (read.minZ() - 23) >> 4, (read.maxX() + 1) >> 4, (read.maxZ() + 1) >> 4);
    }
}
