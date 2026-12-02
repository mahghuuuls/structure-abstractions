package com.mahghuuuls.structureabstractions.generation;

import net.minecraft.world.World;

/** The terrain preview with its developer check against real chunks. */
public final class PreviewTools {

    private final TerrainPreview preview;
    private final PreviewCheck check;

    public PreviewTools(TerrainPreview preview) {
        this.preview = preview;
        this.check = new PreviewCheck(preview);
    }

    public TerrainPreview preview() {
        return preview;
    }

    public PreviewCheck check() {
        return check;
    }

    public void worldUnloaded(World world) {
        preview.forget(world);
        check.worldUnloaded(world);
    }

    public void reset() {
        preview.reset();
        check.reset();
    }
}
