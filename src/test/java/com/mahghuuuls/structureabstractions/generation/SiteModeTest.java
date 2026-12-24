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
    static class Land implements Terrain {
        final Set<String> asked = new TreeSet<>();
        /** The chunks asked for their surface only. */
        final Set<String> outlined = new TreeSet<>();

        @Override
        public int dimension() {
            return 0;
        }

        @Override
        public String dimensionType() {
            return "overworld";
        }

        @Override
        public boolean roofed() {
            return false;
        }

        @Override
        public int usableHeight() {
            return 256;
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
        public OpenSpace.Cell cell(int x, int y, int z) {
            return OpenSpace.Cell.of(undergroundKind(x, y, z), true);
        }

        @Override
        public String readable(int chunkX, int chunkZ) {
            asked.add(chunkX + " " + chunkZ);
            return null;
        }

        @Override
        public int highestSurface(int x, int z) {
            return 64;
        }

        @Override
        public int seaSurface() {
            return 62;
        }

        @Override
        public int waterDepth(int x, int z) {
            return 0;
        }

        @Override
        public String surfaceReadable(int chunkX, int chunkZ) {
            outlined.add(chunkX + " " + chunkZ);
            return null;
        }

        @Override
        public boolean isLoadedAndDecorated(int chunkX, int chunkZ) {
            return true;
        }

        @Override
        public java.util.List<net.minecraft.util.math.ChunkPos> populating() {
            return java.util.Collections.emptyList();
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
        public int[] spawn() {
            throw new UnsupportedOperationException();
        }

        @Override
        public String knowStarts(Box columns) {
            return null;
        }

        /** What the game or another mod recorded here. */
        final List<VanillaStructureIndex.Piece> pieces = new ArrayList<>();

        @Override
        public List<VanillaStructureIndex.Piece> vanillaPieces(Box area, java.util.function.Function<VanillaStructureIndex.Piece, Box> form) {
            return pieces;
        }
    }

    /** Land wet in one column of chunk 1 1 and 20 blocks higher in one column of chunk 0 0, which is read first. */
    private static final class UnevenThenWet extends Land {
        @Override
        public int groundHeight(int x, int z, boolean allowWater) {
            return x == 20 && z == 20 ? LIQUID : x == 3 && z == 3 ? 84 : 64;
        }
    }

    /** Land under the open sky, for the modes that do not read it. */
    static final Land OPEN = new Land();

    static StructureType type(StructureTypeSpec.Builder spec, int side, Declarations declarations) {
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
    static SiteMode.Spot spot(StructureType type, boolean ahead) {
        return new SiteMode.Spot(SiteMode.of(type, OPEN), type, type.templates().get(0), Rotation.NONE, 0, 0, 0, ahead);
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
        assertNull(SiteMode.of(type, OPEN).fit(land, spot).reason);
        assertEquals(Collections.singleton("0 0"), land.asked);
        Land wider = new Land();
        StructureType shell = type(StructureTypeSpec.builder().underground(10, 40).undergroundShell(3), 16, declared);
        assertNull(SiteMode.of(shell, OPEN).fit(wider, spot(shell, true)).reason);
        assertEquals(9, wider.asked.size(), "a shell of 3 reaches every chunk around: " + wider.asked);
    }

    /** Rock from bedrock to bedrock, as the Nether without its caves; the rock of its roof is solid like any other. */
    private static final class Roofed extends Land {
        @Override
        public boolean roofed() {
            return true;
        }

        @Override
        public int usableHeight() {
            return 123;
        }

        @Override
        public ChunkSummary.Kind undergroundKind(int x, int y, int z) {
            return y > 127 || y < 0 ? ChunkSummary.Kind.OPEN : ChunkSummary.Kind.SOLID;
        }
    }

    @Test
    void belowARoofTheWholeCoverStaysUnderIt() {
        // 8 high with a cover of 4: the space can start at y 111 at most, so the cover ends at y 122.
        StructureType type = type(StructureTypeSpec.builder().underground(100, 123).undergroundCover(4), 16, Declarations.none());
        Set<Integer> chosen = new TreeSet<>();
        for (int start = 0; start < SiteMode.of(type, OPEN).heights(type.spec(), type.templates().get(0)); start++) {
            FoundSpot fit = SiteMode.of(type, OPEN).fit(new Roofed(), new SiteMode.Spot(SiteMode.of(type, OPEN), type, type.templates().get(0), Rotation.NONE, 0, 0, start, false));
            assertNull(fit.reason, fit.detail);
            chosen.add(fit.anchorY);
        }
        assertEquals(100, chosen.iterator().next());
        assertEquals(12, chosen.size(), "y 100 to 111: " + chosen);
        StructureType high = type(StructureTypeSpec.builder().underground(112, 125), 16, Declarations.none());
        FoundSpot none = SiteMode.of(high, OPEN).fit(new Roofed(), spot(high, false));
        assertEquals(RejectionReason.INVALID, none.reason);
        assertTrue(none.detail.contains("below the roof of this dimension at y 123"), none.detail);
    }

    private static final int NO_LAND = ChunkOutline.EMPTY;

    /** Land at one height with one column at another, and a biome of its own when set. */
    private static class OneHill extends Land {
        final int ground;
        final int hillX;
        final int hillZ;
        final int hill;
        String biome = "minecraft:plains";

        OneHill(int ground, int hillX, int hillZ, int hill) {
            this.ground = ground;
            this.hillX = hillX;
            this.hillZ = hillZ;
            this.hill = hill;
        }

        @Override
        public int highestSurface(int x, int z) {
            return x == hillX && z == hillZ ? hill : ground;
        }

        @Override
        public ResourceLocation biome(int x, int z) {
            return new ResourceLocation(biome);
        }
    }

    private static StructureTypeSpec.Builder sky(int minY, int maxY) {
        return StructureTypeSpec.builder().sky(minY, maxY);
    }

    @Test
    void aSkySiteTriesEveryHeightFromItsStartAndKeepsTheFreeDistance() {
        StructureType type = type(sky(90, 100), 16, Declarations.none());
        // The hill reaches y 64: 32 free blocks need a lowest layer at y 97 or above.
        Land land = new OneHill(40, 5, 9, 64);
        Set<Integer> chosen = new TreeSet<>();
        for (int start = 0; start < 11; start++) {
            FoundSpot fit = SiteMode.of(type, OPEN).fit(land, new SiteMode.Spot(SiteMode.of(type, OPEN), type, type.templates().get(0), Rotation.NONE, 0, 0, start, false));
            assertNull(fit.reason, fit.detail);
            assertEquals(90 + start >= 97 ? 90 + start : 97, fit.anchorY, "start " + start);
            assertTrue(fit.foundation.fills().isEmpty(), "nothing is written below a sky structure");
            chosen.add(fit.anchorY);
        }
        assertEquals(4, chosen.size(), "every height that fits can be chosen: " + chosen);
        assertNull(SiteMode.of(type, OPEN).fit(new OneHill(40, 5, 9, 67), spot(type, false)).reason, "one height is left, y 100");
        FoundSpot none = SiteMode.of(type, OPEN).fit(new OneHill(40, 5, 9, 68), spot(type, false));
        assertEquals(RejectionReason.TERRAIN, none.reason);
        assertTrue(none.detail.contains("5 9 reaches y 68"), none.detail);
        assertNull(SiteMode.of(type, OPEN).fit(new OneHill(NO_LAND, 0, 0, NO_LAND), spot(type, false)).reason, "over nothing at all");
    }

    @Test
    void aSkySiteStaysBelowTheTopOfTheWorld() {
        // The template is 8 high, so its lowest layer can be at y 248 at most.
        StructureType type = type(sky(246, 255), 16, Declarations.none());
        assertEquals(3, SiteMode.of(type, OPEN).heights(type.spec(), type.templates().get(0)));
        for (int start = 0; start < 3; start++) {
            assertEquals(246 + start, SiteMode.of(type, OPEN).fit(new Land(), new SiteMode.Spot(SiteMode.of(type, OPEN), type, type.templates().get(0), Rotation.NONE, 0, 0, start,
                    true)).anchorY);
        }
    }

    @Test
    void aSkySitePlannedAheadLeavesRoomForWhatTheGameDecoratesLater() {
        StructureType type = type(sky(100, 100), 16, Declarations.none());
        assertNull(SiteMode.of(type, OPEN).fit(new OneHill(62, 0, 0, 62), spot(type, true)).reason, "37 blocks are free");
        assertEquals(RejectionReason.TERRAIN, SiteMode.of(type, OPEN).fit(new OneHill(63, 0, 0, 63), spot(type, true)).reason);
        assertNull(SiteMode.of(type, OPEN).fit(new OneHill(64, 0, 0, 64), spot(type, false)).reason, "land that is finished gets no higher");
        OneHill ice = new OneHill(15, 0, 0, 15);
        ice.biome = "minecraft:mutated_ice_flats";
        assertEquals(RejectionReason.TERRAIN, SiteMode.of(type, OPEN).fit(ice, spot(type, true)).reason, "84 blocks free; ice spikes need 85");
        ice = new OneHill(14, 0, 0, 14);
        ice.biome = "minecraft:mutated_ice_flats";
        assertNull(SiteMode.of(type, OPEN).fit(ice, spot(type, true)).reason);
    }

    @Test
    void aSkySiteLooksAtTheSurfaceOfItsColumnsAndInFullOnlyAtTheCorners() {
        StructureType type = type(sky(120, 130), 40, Declarations.none());
        Land land = new Land();
        assertNull(SiteMode.of(type, OPEN).fit(land, spot(type, true)).reason);
        assertEquals(9, land.outlined.size());
        assertEquals(new TreeSet<>(java.util.Arrays.asList("0 0", "0 2", "2 0", "2 2")), land.asked);
        // The first corner has a mountain: no other land is made.
        Land mountain = new OneHill(64, 3, 3, 130);
        assertEquals(RejectionReason.TERRAIN, SiteMode.of(type, OPEN).fit(mountain, spot(type, true)).reason);
        assertEquals(Collections.singleton("0 0"), mountain.outlined);
        assertTrue(mountain.asked.isEmpty());
    }

    @Test
    void aSpotPlannedAheadStopsAtTheFirstColumnThatDoesNotFit() {
        StructureType type = type(StructureTypeSpec.builder(), 32, Declarations.none());
        Land land = new UnevenThenWet();
        assertEquals(RejectionReason.TERRAIN, SiteMode.of(type, OPEN).fit(land, spot(type, true)).reason);
        assertEquals(Collections.singleton("0 0"), land.asked, "no land is made after the column that decides");
    }

    @Test
    void aSpotOnFinishedLandNamesALiquidBeforeUnevenGround() {
        StructureType type = type(StructureTypeSpec.builder(), 32, Declarations.none());
        assertEquals(RejectionReason.LIQUID, SiteMode.of(type, OPEN).fit(new UnevenThenWet(), spot(type, false)).reason);
    }

    @Test
    void onlyAnUndergroundSiteKeepsTheRockAroundItAwayFromVanillaStructures() {
        Declarations declared = new Declarations(0, VolumeSet.of(Box.between(0, 0, 0, 15, 7, 15)), Collections.emptyList(), Collections.emptyList(),
                VolumeSet.empty(), VolumeSet.empty(), VolumeSet.empty());
        StructureType deep = type(StructureTypeSpec.builder().underground(10, 40).undergroundShell(2).undergroundCover(5), 16, declared);
        VolumeSet space = VolumeSet.of(Box.between(0, 20, 0, 15, 27, 15));
        Candidate candidate = new Candidate(ID, ID, 0, 0, 20, 0, Rotation.NONE, space, VolumeSet.empty(), Collections.<Box>emptyList(), VolumeSet.empty(),
                SpacingRule.of(0, null, Collections.<String>emptySet()), false, OccurrenceLimit.UNLIMITED);
        VolumeSet kept = SiteMode.of(deep, OPEN).keptFromVanilla(candidate, 20, spot(deep, true));
        assertTrue(kept.contains(-2, 18, -2), "the shell, 2 blocks beside and below");
        assertTrue(kept.contains(7, 32, 7), "the cover, 5 blocks above");
        assertFalse(kept.contains(-3, 20, 0));
        assertFalse(kept.contains(7, 33, 7));
        StructureType surface = type(StructureTypeSpec.builder(), 16, Declarations.none());
        assertEquals(space.bounds(), SiteMode.of(surface, OPEN).keptFromVanilla(candidate, 20, spot(surface, true)).bounds());
    }

    /** Land of stone from one height up to 64, with nothing below it. */
    private static final class Floating extends Land {
        private final int from;
        private final int thinFrom;

        /** @param thinFrom the lowest block of the one column at 3 4 */
        Floating(int from, int thinFrom) {
            this.from = from;
            this.thinFrom = thinFrom;
        }

        @Override
        public ChunkSummary.Kind undergroundKind(int x, int y, int z) {
            return y > 64 || y < (x == 3 && z == 4 ? thinFrom : from) ? ChunkSummary.Kind.OPEN : ChunkSummary.Kind.SOLID;
        }
    }

    @Test
    void floatingLandMustBeThickEnoughUnderTheFloor() {
        StructureType type = type(StructureTypeSpec.builder(), 16, Declarations.none());
        assertNull(SiteMode.of(type, OPEN).fit(new Floating(40, 60), spot(type, false)).reason, "4 blocks hold it");
        FoundSpot thin = SiteMode.of(type, OPEN).fit(new Floating(40, 61), spot(type, false));
        assertEquals(RejectionReason.TERRAIN, thin.reason);
        assertTrue(thin.detail.contains("3 4 is less than 4 blocks thick"), thin.detail);
        Land hollow = new Land() {
            @Override
            public ChunkSummary.Kind undergroundKind(int x, int y, int z) {
                return y == 62 ? ChunkSummary.Kind.OPEN : super.undergroundKind(x, y, z);
            }
        };
        assertNull(SiteMode.of(type, OPEN).fit(hollow, spot(type, false)).reason, "land with a bottom is not asked");
    }

    @Test
    void aSkySiteInTheEndLeavesRoomForSmallIslandsAndGateways() {
        StructureType type = type(sky(102, 102), 16, Declarations.none());
        StructureType higher = type(sky(103, 103), 16, Declarations.none());
        class End extends OneHill {
            End(int height) {
                super(height, 0, 0, height);
            }

            @Override
            public String dimensionType() {
                return "the_end";
            }
        }
        assertEquals(RejectionReason.TERRAIN, SiteMode.of(type, OPEN).fit(new End(NO_LAND), spot(type, true)).reason, "an island can still come up to y 70");
        assertNull(SiteMode.of(higher, OPEN).fit(new End(NO_LAND), spot(higher, true)).reason);
        assertNull(SiteMode.of(higher, OPEN).fit(new End(58), spot(higher, true)).reason);
        assertEquals(RejectionReason.TERRAIN, SiteMode.of(higher, OPEN).fit(new End(59), spot(higher, true)).reason, "a gateway can stand 12 blocks high on it");
        assertNull(SiteMode.of(type, OPEN).fit(new End(NO_LAND), spot(type, false)).reason, "finished land gets no higher");
    }

    @Test
    void theMiddleOfTheEndStaysFree() {
        Land end = new Land() {
            @Override
            public String dimensionType() {
                return "the_end";
            }
        };
        assertNull(TheEnd.tooNear(new Land(), Box.between(0, 0, 0, 15, 0, 15), true), "only in the End");
        assertTrue(TheEnd.tooNear(end, Box.between(-5, 0, -5, 15, 0, 15), false).contains("192"));
        assertTrue(TheEnd.tooNear(end, Box.between(-1039, 0, -5, -1024, 0, 15), true).contains("1024"));
        assertNull(TheEnd.tooNear(end, Box.between(-1040, 0, -5, -1025, 0, 15), true));
        assertNull(TheEnd.tooNear(end, Box.between(193, 0, -5, 200, 0, 15), false), "a request may stand nearer");
        assertNull(TheEnd.tooNear(end, Box.between(725, 0, 725, 740, 0, 740), true), "the distance is measured to the nearest corner");
        assertTrue(TheEnd.tooNear(end, Box.between(724, 0, 724, 740, 0, 740), true).contains("1024"));
    }
}
