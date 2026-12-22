package com.mahghuuuls.structureabstractions.generation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import com.mahghuuuls.structureabstractions.api.RejectionReason;
import com.mahghuuuls.structureabstractions.api.StructureTypeSpec;
import com.mahghuuuls.structureabstractions.definition.Declarations;
import com.mahghuuuls.structureabstractions.definition.StructureType;
import com.mahghuuuls.structureabstractions.definition.Template;
import com.mahghuuuls.structureabstractions.definition.TemplateBlock;
import com.mahghuuuls.structureabstractions.definition.TemplateBlocks;
import com.mahghuuuls.structureabstractions.geometry.Box;
import com.mahghuuuls.structureabstractions.geometry.Rotation;
import com.mahghuuuls.structureabstractions.geometry.VolumeSet;
import com.mahghuuuls.structureabstractions.ledger.Candidate;
import com.mahghuuuls.structureabstractions.ledger.OccurrenceLimit;
import com.mahghuuuls.structureabstractions.ledger.SpacingRule;

import net.minecraft.init.Blocks;
import net.minecraft.init.Bootstrap;
import net.minecraft.util.ResourceLocation;

/** What each placement mode reads and answers for one spot, apart from the planner's order. */
class SiteModeTest {

    private static final ResourceLocation ID = new ResourceLocation("test:site");

    @BeforeAll
    static void bootstrap() {
        Bootstrap.register();
    }

    /** Land that notes which chunks it was asked for; flat stone at 64 unless a test changes a column. */
    private static class Land implements Terrain {
        final Set<String> asked = new TreeSet<>();

        @Override
        public int dimension() {
            return 0;
        }

        @Override
        public boolean hasSkyLight() {
            return true;
        }

        @Override
        public long seed() {
            return 0;
        }

        @Override
        public int buildHeight() {
            return 256;
        }

        @Override
        public int groundHeight(int x, int z, boolean allowWater) {
            return 64;
        }

        @Override
        public boolean isNewTerrain(int chunkX, int chunkZ) {
            return true;
        }

        @Override
        public int groundBelow(int x, int y, int z, int limit) {
            return Math.min(y, 64);
        }

        @Override
        public boolean isAir(int x, int y, int z) {
            return y > 64;
        }

        @Override
        public ChunkSummary.Kind undergroundKind(int x, int y, int z) {
            return y > 64 || y < 0 ? ChunkSummary.Kind.OPEN : ChunkSummary.Kind.SOLID;
        }

        @Override
        public String readable(int chunkX, int chunkZ) {
            asked.add(chunkX + " " + chunkZ);
            return null;
        }

        @Override
        public boolean isLoadedAndDecorated(int chunkX, int chunkZ) {
            return true;
        }

        @Override
        public boolean decorationRunning() {
            return false;
        }

        @Override
        public ResourceLocation biome(int x, int z) {
            return new ResourceLocation("minecraft:plains");
        }

        @Override
        public Set<String> biomeTypes(int x, int z) {
            return Collections.emptySet();
        }

        @Override
        public List<VanillaStructureIndex.Piece> vanillaPieces(Box area) {
            return Collections.emptyList();
        }
    }

    /** Land wet in one column of chunk 1 1 and 20 blocks higher in one column of chunk 0 0, which is read first. */
    private static final class UnevenThenWet extends Land {
        @Override
        public int groundHeight(int x, int z, boolean allowWater) {
            return x == 20 && z == 20 ? LIQUID : x == 3 && z == 3 ? 84 : 64;
        }
    }

    private static StructureType type(StructureTypeSpec.Builder spec, int side, Declarations declarations) {
        List<TemplateBlock> blocks = new ArrayList<>();
        for (int x = 0; x < side; x++) {
            for (int z = 0; z < side; z++) {
                blocks.add(new TemplateBlock(x, 0, z, Blocks.STONEBRICK.getDefaultState(), null, false));
            }
        }
        Template template = new Template(ID, side, 8, side, TemplateBlocks.of(blocks), declarations);
        return new StructureType(ID, spec.template(ID).build(), Collections.singletonList(template), EnumSet.of(Rotation.NONE),
                Collections.<String>emptyList());
    }

    /** The type's one template unturned with its anchor at 0 0. */
    private static SiteMode.Spot spot(StructureType type, boolean ahead) {
        return new SiteMode.Spot(type, type.templates().get(0), Rotation.NONE, 0, 0, 0, ahead);
    }

    @Test
    void anUndergroundSiteReadsTheRockAroundItsSpaceAndNoLandUnderItsTunnel() {
        // The space covers chunk 0 0 but for its edge, so the shell of 1 stays inside it; the tunnel goes on to chunk 3.
        VolumeSet space = VolumeSet.of(Box.between(1, 0, 1, 14, 7, 14));
        VolumeSet tunnel = VolumeSet.of(Box.between(15, 1, 7, 60, 3, 8));
        Declarations declared = new Declarations(0, space, Collections.emptyList(), Collections.emptyList(), tunnel, VolumeSet.empty(),
                VolumeSet.empty());
        StructureType type = type(StructureTypeSpec.builder().underground(10, 40), 16, declared);
        SiteMode.Spot spot = spot(type, true);
        assertEquals(60, spot.extent.maxX(), "the tunnel is part of the extent");
        assertEquals(60, spot.columns.maxX(), "and must be new terrain");
        Land land = new Land();
        assertNull(SiteMode.of(type).fit(land, spot).reason);
        assertEquals(Collections.singleton("0 0"), land.asked);
        Land wider = new Land();
        StructureType shell = type(StructureTypeSpec.builder().underground(10, 40).undergroundShell(3), 16, declared);
        assertNull(SiteMode.of(shell).fit(wider, spot(shell, true)).reason);
        assertEquals(9, wider.asked.size(), "a shell of 3 reaches every chunk around: " + wider.asked);
    }

    @Test
    void aSpotPlannedAheadStopsAtTheFirstColumnThatDoesNotFit() {
        StructureType type = type(StructureTypeSpec.builder(), 32, Declarations.none());
        Land land = new UnevenThenWet();
        assertEquals(RejectionReason.TERRAIN, SiteMode.of(type).fit(land, spot(type, true)).reason);
        assertEquals(Collections.singleton("0 0"), land.asked, "no land is made after the column that decides");
    }

    @Test
    void aSpotOnFinishedLandNamesALiquidBeforeUnevenGround() {
        StructureType type = type(StructureTypeSpec.builder(), 32, Declarations.none());
        assertEquals(RejectionReason.LIQUID, SiteMode.of(type).fit(new UnevenThenWet(), spot(type, false)).reason);
    }

    @Test
    void onlyAnUndergroundSiteKeepsTheRockAroundItAwayFromVanillaStructures() {
        Declarations declared = new Declarations(0, VolumeSet.of(Box.between(0, 0, 0, 15, 7, 15)), Collections.emptyList(), Collections.emptyList(),
                VolumeSet.empty(), VolumeSet.empty(), VolumeSet.empty());
        StructureType deep = type(StructureTypeSpec.builder().underground(10, 40).undergroundShell(2).undergroundCover(5), 16, declared);
        VolumeSet space = VolumeSet.of(Box.between(0, 20, 0, 15, 27, 15));
        Candidate candidate = new Candidate(ID, ID, 0, 0, 20, 0, Rotation.NONE, space, VolumeSet.empty(), Collections.<Box>emptyList(), VolumeSet.empty(),
                SpacingRule.of(0, null, Collections.<String>emptySet()), false, OccurrenceLimit.UNLIMITED);
        VolumeSet kept = SiteMode.of(deep).keptFromVanilla(candidate, 20, spot(deep, true));
        assertTrue(kept.contains(-2, 18, -2), "the shell, 2 blocks beside and below");
        assertTrue(kept.contains(7, 32, 7), "the cover, 5 blocks above");
        assertFalse(kept.contains(-3, 20, 0));
        assertFalse(kept.contains(7, 33, 7));
        StructureType surface = type(StructureTypeSpec.builder(), 16, Declarations.none());
        assertEquals(space.bounds(), SiteMode.of(surface).keptFromVanilla(candidate, 20, spot(surface, true)).bounds());
    }
}
