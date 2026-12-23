package com.mahghuuuls.structureabstractions.generation;

import com.mahghuuuls.structureabstractions.api.RejectionReason;
import com.mahghuuuls.structureabstractions.api.StructureTypeSpec;
import com.mahghuuuls.structureabstractions.definition.StructureType;
import com.mahghuuuls.structureabstractions.definition.Template;
import com.mahghuuuls.structureabstractions.geometry.Box;
import com.mahghuuuls.structureabstractions.geometry.VolumeSet;
import com.mahghuuuls.structureabstractions.ledger.Candidate;
import com.mahghuuuls.structureabstractions.ledger.Placement;
import com.mahghuuuls.structureabstractions.ledger.PlacementLedger;
import com.mahghuuuls.structureabstractions.ledger.SkySettings;

import net.minecraft.util.ResourceLocation;

/**
 * In the sky: the lowest layer of the template gets a height of the type's range, with the free
 * distance between it and the highest ground or liquid block of every column below. The land is
 * only looked at: nothing is written below the template, and it has no foundation.
 */
final class SkyMode extends SiteMode {

    static final SkyMode INSTANCE = new SkyMode();

    /**
     * How much higher than its outline land can become that is planned over before it is generated and
     * decorated: a desert well stands 4 blocks high, a mossy boulder less, and one more for {@link LandShape}.
     */
    static final int DECORATION = 5;

    /** The same where ice spikes grow: up to 42 blocks above the ground, and 10 blocks high from there. */
    static final int ICE_SPIKES = 53;

    /** How far an ice spike reaches past the population area it starts in. */
    private static final int ICE_SPIKE_REACH = 4;

    private static final ResourceLocation ICE_SPIKES_BIOME = new ResourceLocation("mutated_ice_flats");

    private SkyMode() {
    }

    @Override
    int around(StructureTypeSpec spec) {
        return 0;
    }

    @Override
    int around(Placement placement) {
        return 0;
    }

    /** The heights at which the whole template is at or below the highest block of the world. */
    @Override
    int heights(StructureTypeSpec spec, Template template) {
        return Math.max(0, Math.min(spec.skyMaxY(), ChunkSummary.HEIGHT - template.sizeY()) - spec.skyMinY() + 1);
    }

    @Override
    int lowestAnchor(StructureTypeSpec spec, Template template) {
        return spec.skyMinY();
    }

    /** The highest block below decides; then every height of the range is tried from the seeded start. */
    @Override
    Fit fit(Terrain terrain, Spot spot) {
        StructureTypeSpec spec = spot.type.spec();
        int heights = heights(spec, spot.template);
        int highestAnchor = spec.skyMinY() + heights - 1;
        int needed = spec.skyFreeDistance() + (spot.ahead ? decoration(terrain, spot.columns) : 0);
        int highest = ChunkOutline.EMPTY;
        for (int[] chunk : cornersFirst(spot.columns)) {
            Fit unreadable = unreadable(terrain.surfaceReadable(chunk[0], chunk[1]), chunk[0], chunk[1]);
            if (unreadable != null) {
                return unreadable;
            }
            for (int x = Math.max(spot.columns.minX(), chunk[0] << 4); x <= Math.min(spot.columns.maxX(), (chunk[0] << 4) + 15); x++) {
                for (int z = Math.max(spot.columns.minZ(), chunk[1] << 4); z <= Math.min(spot.columns.maxZ(), (chunk[1] << 4) + 15); z++) {
                    highest = Math.max(highest, terrain.highestSurface(x, z));
                    if (free(highestAnchor, highest) < needed) {
                        return Fit.refused(RejectionReason.TERRAIN, "the land at " + x + " " + z + " reaches y " + highest + "; at y " + highestAnchor
                                + ", the highest height for this template, less than " + needed + " blocks are free above it");
                    }
                }
            }
        }
        for (int[] chunk : corners(spot.columns)) {
            // Reading the corners in full makes every vanilla structure known that starts up to 8 chunks from the columns, which span
            // at most 9 chunks.
            Fit unreadable = unreadable(terrain.readable(chunk[0], chunk[1]), chunk[0], chunk[1]);
            if (unreadable != null) {
                return unreadable;
            }
        }
        for (int i = 0; ; i++) {
            // The highest height has the free distance, so this ends.
            int anchorY = spec.skyMinY() + (spot.heightStart + i) % heights;
            if (free(anchorY, highest) >= needed) {
                return Fit.at(anchorY);
            }
        }
    }

    /** The free blocks between a lowest layer and the highest block below it. */
    private static int free(int anchorY, int highest) {
        return anchorY - highest - 1;
    }

    /** How much higher decoration can still make the land under the columns; the game decorates a population area by the biome in its middle. */
    private static int decoration(Terrain terrain, Box columns) {
        for (int cx = Box.populationAreaChunk(columns.minX() - ICE_SPIKE_REACH); cx <= Box.populationAreaChunk(columns.maxX() + ICE_SPIKE_REACH); cx++) {
            for (int cz = Box.populationAreaChunk(columns.minZ() - ICE_SPIKE_REACH); cz <= Box.populationAreaChunk(columns.maxZ() + ICE_SPIKE_REACH); cz++) {
                if (ICE_SPIKES_BIOME.equals(terrain.biome((cx << 4) + 16, (cz << 4) + 16))) {
                    return ICE_SPIKES;
                }
            }
        }
        return DECORATION;
    }

    @Override
    Box counted(VanillaStructureIndex.Piece piece) {
        return piece.above;
    }

    /** The game puts a new player on the highest block near the spawn point, which must not be a roof in the sky. */
    @Override
    int fromSpawn() {
        return 32;
    }

    @Override
    boolean countsUpward(VanillaStructureIndex.Piece piece, int top) {
        return piece.above != null && piece.above.maxY() >= top;
    }

    @Override
    String describe(VanillaStructureIndex.Piece piece) {
        return piece.aboveText();
    }

    @Override
    VolumeSet keptFromVanilla(Candidate candidate, int anchorY, Spot spot) {
        return PlacementLedger.vanillaSpace(candidate);
    }

    @Override
    Candidate withSettings(Candidate candidate, StructureType type) {
        StructureTypeSpec spec = type.spec();
        return candidate.sky(new SkySettings(spec.skyMinY(), spec.skyMaxY(), spec.skyFreeDistance()));
    }

    /** Every column still has the free distance the placement was approved with. */
    @Override
    PartBuilder.Check check(Terrain terrain, Placement placement, Template template, Box columns, Box area) {
        int needed = placement.sky().freeDistance();
        for (int x = columns.minX(); x <= columns.maxX(); x++) {
            for (int z = columns.minZ(); z <= columns.maxZ(); z++) {
                int highest = terrain.highestSurface(x, z);
                if (free(placement.anchorY(), highest) < needed) {
                    return PartBuilder.Check.fail("ground changed", "the land at " + x + " " + z + " reaches y " + highest + "; less than " + needed
                            + " blocks are free below y " + placement.anchorY());
                }
            }
        }
        return PartBuilder.Check.pass();
    }
}
