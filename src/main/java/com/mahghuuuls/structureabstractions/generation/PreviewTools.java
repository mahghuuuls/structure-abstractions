package com.mahghuuuls.structureabstractions.generation;

import java.util.Collections;
import java.util.List;

import javax.annotation.Nullable;

import net.minecraft.world.World;

/**
 * The terrain preview with its developer checks: the preview check against real chunks and the
 * pass-rate probe, which runs only when its developer switch is on.
 */
public final class PreviewTools {

    private final TerrainPreview preview;
    private final PreviewCheck check;
    @Nullable
    private final PassRateProbe probe;

    public PreviewTools(TerrainPreview preview) {
        this.preview = preview;
        this.check = new PreviewCheck(preview);
        this.probe = PassRateProbe.enabled() ? new PassRateProbe(PassRateProbe.defaults()) : null;
    }

    public TerrainPreview preview() {
        return preview;
    }

    public PreviewCheck check() {
        return check;
    }

    /** Called for each populated chunk; does nothing unless the probe is on. A measurement error is the caller's to contain. */
    void measure(World world, int chunkX, int chunkZ) {
        if (probe != null) {
            probe.measure(world.getSeed(), chunkX, chunkZ, (x, z) -> preview.summary(world, x, z));
        }
    }

    /** The probe's lines, or a note that it is off. */
    public List<String> measureReport() {
        if (probe == null) {
            return Collections.singletonList("The pass-rate probe is off; start the server with -D" + PassRateProbe.PROPERTY + "=true to measure.");
        }
        return probe.report();
    }

    public void worldUnloaded(World world) {
        preview.forget(world);
        check.worldUnloaded(world);
    }

    public void reset() {
        preview.reset();
        check.reset();
        if (probe != null) {
            probe.reset();
        }
    }
}
