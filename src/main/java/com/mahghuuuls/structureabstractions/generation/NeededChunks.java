package com.mahghuuuls.structureabstractions.generation;

import com.mahghuuuls.structureabstractions.api.RequiredChunks;
import com.mahghuuuls.structureabstractions.definition.StructureType;
import com.mahghuuuls.structureabstractions.definition.Template;
import com.mahghuuuls.structureabstractions.definition.TemplateView;
import com.mahghuuuls.structureabstractions.geometry.Box;
import com.mahghuuuls.structureabstractions.geometry.Rotation;

/** The one rule for which land must exist before a structure is placed outside world generation. */
final class NeededChunks {

    private NeededChunks() {
    }

    /** The columns whose terrain a placement needs: its extent, and what its placement mode reads around it. */
    static Box columns(StructureType type, TemplateView view, int anchorX, int anchorZ) {
        return SiteMode.columns(view.extent().offset(anchorX, 0, anchorZ), view.structureSpace().offset(anchorX, 0, anchorZ).boxes(),
                SiteMode.of(type).around(type.spec()));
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
        Box read = null;
        for (Template template : type.templates()) {
            Box columns = columns(type, template.view(rotation), anchorX, anchorZ);
            read = read == null ? columns : read.union(columns);
        }
        if (read == null) {
            throw new IllegalArgumentException("structure type " + type.id() + " has no template");
        }
        return new RequiredChunks((read.minX() - 23) >> 4, (read.minZ() - 23) >> 4, (read.maxX() + 1) >> 4, (read.maxZ() + 1) >> 4);
    }
}
