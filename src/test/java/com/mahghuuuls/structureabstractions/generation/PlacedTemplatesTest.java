package com.mahghuuuls.structureabstractions.generation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.mahghuuuls.structureabstractions.api.StructureTypeSpec;
import com.mahghuuuls.structureabstractions.definition.Assembly;
import com.mahghuuuls.structureabstractions.definition.BlockFiles;
import com.mahghuuuls.structureabstractions.definition.DefinitionRegistry;
import com.mahghuuuls.structureabstractions.definition.Marker;
import com.mahghuuuls.structureabstractions.definition.PackTemplates;
import com.mahghuuuls.structureabstractions.definition.StructureType;
import com.mahghuuuls.structureabstractions.definition.Template;
import com.mahghuuuls.structureabstractions.diagnostics.DiagnosticLog;
import com.mahghuuuls.structureabstractions.diagnostics.GenerationStats;
import com.mahghuuuls.structureabstractions.geometry.Box;
import com.mahghuuuls.structureabstractions.geometry.Rotation;
import com.mahghuuuls.structureabstractions.geometry.VolumeSet;
import com.mahghuuuls.structureabstractions.ledger.Candidate;
import com.mahghuuuls.structureabstractions.ledger.OccurrenceLimit;
import com.mahghuuuls.structureabstractions.ledger.Placement;
import com.mahghuuuls.structureabstractions.ledger.PlacementLedger;
import com.mahghuuuls.structureabstractions.ledger.PlacementState;
import com.mahghuuuls.structureabstractions.ledger.SpacingRule;

import net.minecraft.init.Bootstrap;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.BlockPos;

/** The template of a recorded placement after the files, the lists and the server changed. */
class PlacedTemplatesTest {

    private static final ResourceLocation HALL = new ResourceLocation("test:hall");
    private static final ResourceLocation OTHER = new ResourceLocation("test:other");
    private static final String DOORS = "{\"format\": 2, \"doors\": [{\"name\": \"front\", \"cells\": [[3,1,0],[3,2,0]]}, "
            + "{\"name\": \"back\", \"cells\": [[3,1,6],[3,2,6]]}]}";

    private final BlockFiles files = new BlockFiles().put("test:hall", 7, 5, 7, DOORS).put("test:other", 3, 3, 3, null);
    private long nextId = 1;
    private final PlacementLedger ledger = new PlacementLedger(0, new PlacementLedger.IdSource() {
        @Override
        public long next() {
            return nextId++;
        }

        @Override
        public void keepAbove(long usedId) {
        }
    }, () -> { });

    private final List<String> warnings = new ArrayList<>();

    private static final class Quiet implements DefinitionRegistry.Report {
        private final List<String> warnings;

        Quiet(List<String> warnings) {
            this.warnings = warnings;
        }

        @Override
        public void info(String message) {
        }

        @Override
        public void warn(String message) {
            warnings.add(message);
        }

        @Override
        public void error(String message) {
        }
    }

    @BeforeAll
    static void bootstrap() {
        Bootstrap.register();
    }

    @BeforeEach
    void count() {
        files.read = 0;
    }

    /** A server start: the type loads the templates it lists now. */
    private DefinitionRegistry start(ResourceLocation... listed) {
        DefinitionRegistry registry = new DefinitionRegistry(new Quiet(warnings));
        StructureTypeSpec.Builder spec = StructureTypeSpec.builder();
        for (ResourceLocation id : listed) {
            spec.template(id);
        }
        registry.register(HALL, spec.build());
        registry.closeAndLoad(files, files, new PackTemplates(new File("no-such-folder")));
        return registry;
    }

    /** A server start with one type of these settings. */
    private DefinitionRegistry start(ResourceLocation id, StructureTypeSpec.Builder spec) {
        DefinitionRegistry registry = new DefinitionRegistry(new Quiet(warnings));
        registry.register(id, spec.build());
        registry.closeAndLoad(files, files, new PackTemplates(new File("no-such-folder")));
        return registry;
    }

    private Placement place(Template template) {
        Candidate c = new Candidate(HALL, template.id(), 0, 100 * (int) nextId, 60, 0, Rotation.NONE,
                VolumeSet.of(Box.ofSize(100 * (int) nextId, 60, 0, 7, 5, 7)), VolumeSet.empty(), new ArrayList<Box>(), VolumeSet.empty(),
                SpacingRule.of(0, null, Collections.<String>emptySet()), false, OccurrenceLimit.UNLIMITED);
        return ledger.reserve(c.withAssembly(template.assembly()).withBuildRecord(VolumeSet.empty(), template.identity())).placement();
    }

    private Placement opened(DefinitionRegistry registry, String... doors) {
        StructureType type = registry.get(HALL);
        return place(type.opened(type.templates().get(0), java.util.Arrays.asList(doors)));
    }

    @Test
    void anOpenedTemplateIsMadeAgainAfterARestart() {
        Placement p = opened(start(HALL), "front");
        PlacedTemplates after = new PlacedTemplates(start(HALL));
        assertTrue(after.registered(p));
        Template again = after.same(p);
        assertNotNull(again);
        assertEquals(p.templateIdentity(), again.identity());
        assertEquals("[back " + Box.between(3, 1, 6, 3, 2, 6) + " kind room]", again.declarations().doors().toString());
        assertSame(again, after.template(p), "it is made once");
    }

    @Test
    void aTemplateNoListNamesAnyMoreIsReadFromItsFileOnce() {
        Placement p = opened(start(HALL), "front", "back");
        DefinitionRegistry registry = start(OTHER);
        PlacedTemplates after = new PlacedTemplates(registry, 1);
        files.read = 0;
        assertNotNull(after.same(p));
        assertEquals(1, files.read);
        // The file is replaced while the server runs: what was read stays until the server stops,
        // also when more templates were made than are kept, so that this one is made again.
        List<Placement> others = new ArrayList<>();
        DefinitionRegistry first = start(HALL);
        for (String[] doors : new String[][] {{"front"}, {"back"}, {"back", "front"}, {"front", "front"}}) {
            others.add(opened(first, doors));
        }
        files.put("test:hall", 7, 5, 7, DOORS, "1,1,1 planks");
        files.read = 0;
        for (Placement other : others) {
            assertNotNull(after.same(other));
        }
        assertNotNull(after.same(p));
        assertEquals(0, files.read);
        after.reset();
        assertEquals("template changed", after.find(p).reason);
        assertTrue(after.find(p).detail.startsWith("its template test:hall is not"), after.find(p).detail);
        assertNull(after.same(p));

        // The plain form of the same template is not looked for beyond the lists, as before.
        Placement plain = place(start(HALL).get(HALL).templates().get(0));
        assertFalse(after.registered(plain));
        assertEquals("missing definition", after.find(plain).reason);
    }

    @Test
    void aMissingFileADisabledTypeAndAChangedDoorStopTheBuild() {
        Placement p = opened(start(HALL), "front");
        DefinitionRegistry registry = start(HALL);
        files.put("test:hall", 7, 5, 7, DOORS.replace("[[3,1,0],[3,2,0]]", "[[2,1,0],[3,2,0]]"));
        assertNotNull(new PlacedTemplates(registry).same(p), "loaded before the change");
        assertEquals("template changed", new PlacedTemplates(start(HALL)).find(p).reason);
        files.put("test:hall", 7, 5, 7, null);
        assertEquals("template changed", new PlacedTemplates(start(HALL)).find(p).reason);
        files.remove("test:hall");
        PlacedTemplates gone = new PlacedTemplates(start(OTHER));
        assertEquals("missing definition", gone.find(p).reason);
        assertTrue(gone.find(p).detail.contains("test:hall is not there"), gone.find(p).detail);
        assertFalse(gone.registered(p));
        // A broken file is there; it is named with its problem once, when it is needed.
        files.put("test:hall", 7, 5, 7, DOORS.replace("front", "Front"));
        PlacedTemplates broken = new PlacedTemplates(start(OTHER));
        warnings.clear();
        assertTrue(broken.registered(p));
        assertTrue(warnings.isEmpty());
        assertEquals("missing definition", broken.find(p).reason);
        assertEquals("missing definition", broken.find(p).reason);
        assertEquals(1, warnings.size(), warnings.toString());
        assertTrue(warnings.get(0).contains("test:hall") && warnings.get(0).contains("lower-case letters"), warnings.get(0));
        files.remove("test:hall");
        assertFalse(new PlacedTemplates(start(HALL)).registered(p), "a type that lists a missing file is disabled");
        files.put("test:hall", 7, 5, 7, DOORS);
        assertTrue(new PlacedTemplates(start(HALL)).registered(p));
        assertFalse(new PlacedTemplates(start(HALL, new ResourceLocation("test:lost"))).registered(p), "also when its own file is there");
    }

    private DiagnosticLog log() {
        return new DiagnosticLog(new DiagnosticLog.Sink() {
            @Override
            public void info(String message) {
            }

            @Override
            public void warn(String message) {
                warnings.add(message);
            }

            @Override
            public void error(String message, Throwable cause) {
            }
        }, false);
    }

    @Test
    void anUnfinishedPlacementWhoseFileIsGoneIsSuspendedWithTheNameOfTheFile() {
        Placement p = opened(start(HALL), "front");
        Placement plain = place(start(HALL).get(HALL).templates().get(0));
        PlacedTemplates there = new PlacedTemplates(start(HALL));
        assertNull(there.missingFile(p));
        files.remove("test:hall");
        PlacedTemplates gone = new PlacedTemplates(start(OTHER));
        warnings.clear();
        RecoveryService recovery = new RecoveryService(gone, null, log());
        recovery.worldLoaded(null, ledger);
        assertEquals("SUSPENDED missing definition", p.state() + " " + p.stateReason());
        assertEquals("SUSPENDED missing definition", plain.state() + " " + plain.stateReason());
        assertEquals(2, warnings.size(), warnings.toString());
        assertTrue(warnings.get(0).contains("placement #" + p.id() + " ") && warnings.get(0).contains("test:hall is not there"), warnings.get(0));
        assertTrue(warnings.get(1).contains("2 placement record(s)"), warnings.get(1));
        recovery.worldLoaded(null, ledger);
        assertEquals(2, warnings.size(), "said once");
        assertNull(new PlacedTemplates(start(HALL, new ResourceLocation("test:lost"))).missingFile(p), "a disabled type is named for itself");
    }

    @Test
    void aWaitingMarkerIsHandedOffAtItsPlaceAfterItsFileChanged() {
        Placement p = opened(start(HALL), "front");
        ledger.setState(p, PlacementState.UNDER_CONSTRUCTION, null);
        ledger.setState(p, PlacementState.COMPLETED, null);
        ledger.queueHandoff(p, new Marker("loot", 104, 61, 3, 1));
        files.put("test:hall", 7, 5, 7, DOORS, "1,1,1 planks");
        List<String> handed = new ArrayList<>();
        DefinitionRegistry registry = new DefinitionRegistry(new Quiet(warnings));
        registry.register(HALL, StructureTypeSpec.builder().template(HALL).onMarker("loot", m -> handed.add(m.pos() + " " + m.facing())).build());
        registry.closeAndLoad(files, files, new PackTemplates(new File("no-such-folder")));
        PlacedTemplates now = new PlacedTemplates(registry);
        assertNull(now.template(p), "its template cannot be made again");
        MarkerHandoff handoff = new MarkerHandoff(now, new ChestLoot(now, new ServerRunRules(null, null, null), log()), new GenerationStats(), log());
        SmallWorld world = new SmallWorld();
        world.getChunk(6, 0);
        handoff.handOffQueued(world, ledger, p, 6, 0);
        assertEquals("[" + new BlockPos(104, 61, 3) + " " + EnumFacing.byHorizontalIndex(1) + "]", handed.toString());
        handoff.handOffQueued(world, ledger, p, 6, 0);
        assertEquals(1, handed.size(), "never twice");
        assertTrue(p.pendingHandoffs().isEmpty());
    }

    @Test
    void theNumberOfAnOpenedTemplateComesFromItsPiecesOnly() {
        StructureType type = start(HALL).get(HALL);
        Template file = type.templates().get(0);
        Template open = type.opened(file, java.util.Arrays.asList("front", "back"));
        assertEquals(open.assembly().identity(), open.identity());
        java.util.Set<Long> numbers = new java.util.HashSet<>();
        for (Assembly.Source source : Assembly.Source.values()) {
            for (long number : new long[] {file.identity(), 5}) {
                for (String[] doors : new String[][] {{"front"}, {"back"}, {"front", "back"}}) {
                    for (ResourceLocation id : new ResourceLocation[] {HALL, OTHER}) {
                        numbers.add(Assembly.opened(new Assembly.Piece(id, source, number, java.util.Arrays.asList(doors))).identity());
                    }
                }
            }
        }
        assertEquals(24, numbers.size(), "each part of it counts");
        assertTrue(numbers.contains(open.identity()));
    }

    @Test
    void onlySoManyBlocksOfMadeTemplatesAreKept() {
        DefinitionRegistry registry = start(HALL);
        Placement front = opened(registry, "front");
        Placement back = opened(registry, "back");
        PlacedTemplates one = new PlacedTemplates(registry, 1);
        Template first = one.same(front);
        assertSame(first, one.same(front), "the last one always stays");
        assertNotNull(one.same(back));
        assertNotSame(first, one.same(front));
        PlacedTemplates both = new PlacedTemplates(registry, 2 * first.memory());
        Template kept = both.same(front);
        assertNotNull(both.same(back));
        assertSame(kept, both.same(front));
        PlacedTemplates less = new PlacedTemplates(registry, 2 * first.memory() - 1);
        kept = less.same(front);
        assertNotNull(less.same(back));
        assertNotSame(kept, less.same(front));
    }

    @Test
    void aPlainPlacementIsAnsweredAsBefore() {
        DefinitionRegistry registry = start(HALL);
        Template file = registry.get(HALL).templates().get(0);
        Placement p = place(file);
        PlacedTemplates now = new PlacedTemplates(registry);
        assertSame(file, now.same(p));
        files.put("test:hall", 7, 5, 7, null);
        PlacedTemplates after = new PlacedTemplates(start(HALL));
        assertEquals("template changed", after.find(p).reason);
        assertEquals("its template test:hall is not the one it was planned with", after.find(p).detail);
        assertNull(after.same(p));
        assertNotNull(after.template(p), "still there for a look at its markers");
        assertTrue(after.registered(p));
    }

    @Test
    void aPlacementWithAnOpenDoorIsPlannedInEveryTurnAndRemembersTheDoor() {
        files.put("test:hall", 7, 5, 7, DOORS.replace("\"name\": \"front\"", "\"name\": \"front\", \"kind\": \"way_in\""));
        StructureTypeSpec.Builder spec = StructureTypeSpec.builder().template(HALL).underground(20, 24);
        StructureType plain = start(HALL, spec).get(HALL);
        StructureType type = start(HALL, spec.cavePath()).get(HALL);
        CandidatePlanner planner = new CandidatePlanner(new GenerationStats(), null, null, null, null, null, null, null, new ServerRunRules(null, null, null));
        for (Rotation r : Rotation.values()) {
            CandidatePlannerTest.FakeTerrain land = new CandidatePlannerTest.FakeTerrain();
            CandidatePlanner.Outcome closed = planner.evaluateTest(land, ledger, plain, 500 * (int) nextId, 8, r);
            int x = 500 * (int) nextId;
            // Air all around the hall, five blocks away.
            for (int dx = -9; dx <= 16; dx++) {
                for (int dz = -9; dz <= 16; dz++) {
                    for (int y = 21; y < 25 && (dx < -4 || dx > 11 || dz < -4 || dz > 11); y++) {
                        land.voids.add((x + dx) + "," + y + "," + (8 + dz));
                    }
                }
            }
            CandidatePlanner.Outcome open = planner.evaluateTest(land, ledger, type, x, 8, r);
            assertNull(open.reason, "turned by " + r);
            assertEquals("[test:hall open front]", open.placement.assembly().toString());
            assertEquals(open.template.identity(), open.placement.templateIdentity());
            assertTrue(closed.placement.assembly().isPlain());
            assertEquals(closed.placement.structureSpace().offset(open.placement.anchorX() - closed.placement.anchorX(), 0, 0), open.placement.structureSpace());
            assertEquals(open.template.identity(), new PlacedTemplates(start(HALL)).same(open.placement).identity(), "made again after a restart");
        }
    }
}
