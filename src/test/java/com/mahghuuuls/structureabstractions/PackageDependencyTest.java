package com.mahghuuuls.structureabstractions;

import static com.mahghuuuls.structureabstractions.PackageDependencyRules.SourceFolder.MAIN;
import static com.mahghuuuls.structureabstractions.PackageDependencyRules.SourceFolder.PILOT;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;

import com.mahghuuuls.structureabstractions.PackageDependencyRules.SourceFolder;

/**
 * Fails the build when library or pilot sources break the package dependency rules.
 */
class PackageDependencyTest {

    private static final Pattern PACKAGE_LINE = Pattern.compile("^\\s*package\\s+([\\w.]+)\\s*;", Pattern.MULTILINE);
    private static final String ROOT = PackageDependencyRules.ROOT;

    // Real sources.

    @Test
    void librarySourcesFollowTheDependencyRules() throws IOException {
        assertNoViolations(Paths.get("src", "main", "java"), MAIN);
    }

    @Test
    void pilotSourcesUseOnlyThePublicApi() throws IOException {
        assertNoViolations(Paths.get("src", "pilot", "java"), PILOT);
    }

    @Test
    void scansRealSourceFolders() throws IOException {
        assertFalse(javaFiles(Paths.get("src", "main", "java")).isEmpty(), "no library sources found; the scan would pass vacuously");
        assertFalse(javaFiles(Paths.get("src", "pilot", "java")).isEmpty(), "no pilot sources found; the scan would pass vacuously");
    }

    // The rule table equals this reviewed list. A change to either one must be a deliberate,
    // reviewed change to the package boundaries, so both must be edited together.

    @Test
    void ruleTableEqualsTheReviewedList() {
        assertAllowed("geometry");
        assertAllowed("config");
        assertAllowed("api");
        assertAllowed("definition", "api", "geometry");
        assertAllowed("diagnostics", "api", "config");
        assertAllowed("ledger", "api", "definition", "diagnostics", "geometry");
        assertAllowed("generation", "api", "config", "definition", "diagnostics", "geometry", "ledger");
        assertAllowed("clash", "api", "config", "definition", "diagnostics", "geometry", "ledger");
        assertAllowed("creatures", "api", "config", "definition", "diagnostics", "geometry", "ledger");
        assertAllowed("command", "api", "clash", "config", "creatures", "definition", "diagnostics", "generation", "geometry", "ledger");
        assertAllowed("integration", "config", "diagnostics", "geometry", "ledger");
        assertAllowed("mixin", "integration");
        assertAllowed("pilot", "api");
    }

    // Each rule is enforced on source text.

    @Test
    void allowedReferencesPass() {
        assertAccepted(MAIN, ROOT + ".definition", "import " + ROOT + ".geometry.Box;");
        assertAccepted(MAIN, ROOT + ".ledger", "import " + ROOT + ".definition.StructureType;");
        assertAccepted(MAIN, ROOT + ".command", "import " + ROOT + ".clash.ClashMonitor;");
        assertAccepted(MAIN, ROOT + ".diagnostics", "import " + ROOT + ".config.LibraryConfig;");
    }

    @Test
    void forbiddenReferencesFail() {
        assertRejected(MAIN, ROOT + ".definition", "import " + ROOT + ".ledger.PlacementLedger;");
        assertRejected(MAIN, ROOT + ".config", "import " + ROOT + ".diagnostics.DiagnosticLog;");
        assertRejected(MAIN, ROOT + ".diagnostics", "import " + ROOT + ".ledger.PlacementLedger;");
        assertRejected(MAIN, ROOT + ".clash", "import " + ROOT + ".generation.PlacementBuilder;");
        assertRejected(MAIN, ROOT + ".api", "import " + ROOT + ".ledger.PlacementLedger;");
        assertRejected(MAIN, ROOT + ".geometry", "import " + ROOT + ".api.RejectionReason;");
    }

    @Test
    void fullyQualifiedNamesCountLikeImports() {
        assertRejected(MAIN, ROOT + ".api", "class A { " + ROOT + ".ledger.PlacementLedger ledger; }");
    }

    @Test
    void commentsAndStringsDoNotCount() {
        assertAccepted(MAIN, ROOT + ".api", "/** See {@link " + ROOT + ".ledger.PlacementLedger}. */ class A {}");
        assertAccepted(MAIN, ROOT + ".ledger", "// org.spongepowered is not used here\nclass A { String s = \"zone.rong.mixinbooter.X\"; }");
        assertAccepted(MAIN, ROOT + ".geometry", "/* net.minecraft.util.math.BlockPos uses the same axes */ class A {}");
    }

    @Test
    void escapedQuotesDoNotHideLaterCode() {
        assertRejected(MAIN, ROOT + ".api", "class A { char q = '\\''; String s = \"a \\\" b // c\"; " + ROOT + ".ledger.PlacementLedger l; }");
        assertRejected(MAIN, ROOT + ".api", "class A { /* \"quoted\" */ " + ROOT + ".ledger.PlacementLedger l; }");
    }

    @Test
    void geometryMayNotUseMinecraft() {
        assertRejected(MAIN, ROOT + ".geometry", "import net.minecraft.util.math.BlockPos;");
        assertRejected(MAIN, ROOT + ".geometry", "import net.minecraftforge.common.MinecraftForge;");
    }

    @Test
    void mixinTypesOnlyInIntegrationAndMixin() {
        assertRejected(MAIN, ROOT + ".ledger", "import org.spongepowered.asm.mixin.Mixin;");
        assertRejected(MAIN, ROOT, "import zone.rong.mixinbooter.ILateMixinLoader;");
        assertRejected(MAIN, ROOT + ".generation", "import com.llamalad7.mixinextras.injector.wrapoperation.Operation;");
        assertAccepted(MAIN, ROOT + ".integration", "import zone.rong.mixinbooter.ILateMixinLoader;");
        assertAccepted(MAIN, ROOT + ".mixin.rexs", "import org.spongepowered.asm.mixin.Mixin;");
        assertAccepted(MAIN, ROOT + ".mixin.dungeons2", "import org.spongepowered.asm.mixin.gen.Accessor;");
    }

    @Test
    void coreAndCommandsMayNotUseAdapters() {
        assertRejected(MAIN, ROOT + ".generation", "import " + ROOT + ".integration.AdapterRegistry;");
        assertRejected(MAIN, ROOT + ".ledger", "import " + ROOT + ".mixin.rexs.SomeMixin;");
        assertRejected(MAIN, ROOT + ".command", "import " + ROOT + ".integration.AdapterRegistry;");
    }

    @Test
    void rootWiringMayUseAdaptersButNotMixins() {
        assertAccepted(MAIN, ROOT, "import " + ROOT + ".integration.AdapterRegistry;");
        assertRejected(MAIN, ROOT, "import " + ROOT + ".mixin.rexs.SomeMixin;");
        assertRejected(MAIN, ROOT, "import " + ROOT + ".integration.rexs.RexsAdapter;");
    }

    @Test
    void adaptersReachTheLedgerOnlyThroughTheGate() {
        assertAccepted(MAIN, ROOT + ".integration", "import " + ROOT + ".ledger.ExternalStructureGate;");
        assertRejected(MAIN, ROOT + ".integration", "import " + ROOT + ".ledger.PlacementLedger;");
        assertRejected(MAIN, ROOT + ".integration.rexs", "import " + ROOT + ".ledger.ExternalStructureGate;");
        assertRejected(MAIN, ROOT + ".integration.rexs", "import " + ROOT + ".ledger.PlacementLedger;");
        assertRejected(MAIN, ROOT + ".integration.dungeons2", "import " + ROOT + ".ledger.ExternalStructureGate;");
        assertAccepted(MAIN, ROOT + ".integration.dungeons2", "import " + ROOT + ".integration.AdapterHook;");
        assertRejected(MAIN, ROOT + ".integration.ancientwarfare", "import " + ROOT + ".ledger.ExternalStructureGate;");
        assertAccepted(MAIN, ROOT + ".mixin.ancientwarfare", "import " + ROOT + ".integration.ancientwarfare.AncientWarfareHooks;");
        assertRejected(MAIN, ROOT + ".mixin.ancientwarfare", "import " + ROOT + ".integration.dungeons2.DungeonsHooks;");
        assertRejected(MAIN, ROOT + ".integration.castle", "import " + ROOT + ".ledger.ExternalStructureGate;");
        assertAccepted(MAIN, ROOT + ".integration.castle", "import " + ROOT + ".integration.AdapterHook;");
        assertAccepted(MAIN, ROOT + ".mixin.castle", "import " + ROOT + ".integration.castle.CastleHooks;");
        assertRejected(MAIN, ROOT + ".mixin.castle", "import " + ROOT + ".integration.ancientwarfare.AncientWarfareHooks;");
    }

    @Test
    void adaptersStayApart() {
        assertRejected(MAIN, ROOT + ".integration.rexs", "import " + ROOT + ".integration.castle.CastleAdapter;");
        assertRejected(MAIN, ROOT + ".mixin.rexs", "import " + ROOT + ".integration.castle.CastleHooks;");
        assertRejected(MAIN, ROOT + ".mixin.rexs", "import " + ROOT + ".mixin.castle.CastleMixin;");
        assertRejected(MAIN, ROOT + ".mixin.rexs", "import " + ROOT + ".integration.AdapterRegistry;");
        assertAccepted(MAIN, ROOT + ".mixin.rexs", "import " + ROOT + ".integration.rexs.RexsHooks;");
        assertAccepted(MAIN, ROOT + ".integration.rexs", "import " + ROOT + ".integration.AdapterRegistry;");
        assertAccepted(MAIN, ROOT + ".integration.rexs", "import " + ROOT + ".integration.*;");
        assertRejected(MAIN, ROOT + ".mixin.rexs", "import " + ROOT + ".integration.*;");
        assertRejected(MAIN, ROOT + ".integration.dungeons2", "import " + ROOT + ".integration.rexs.RexsEnvelope;");
        assertRejected(MAIN, ROOT + ".mixin.dungeons2", "import " + ROOT + ".integration.rexs.RexsHooks;");
        assertRejected(MAIN, ROOT + ".mixin.dungeons2", "import " + ROOT + ".mixin.rexs.StructureGeneratorMixin;");
        assertAccepted(MAIN, ROOT + ".mixin.dungeons2", "import " + ROOT + ".integration.dungeons2.DungeonsHooks;");
    }

    @Test
    void mixinsNeedAnAdapterPackage() {
        assertRejected(MAIN, ROOT + ".mixin", "class Loose {}");
    }

    @Test
    void nothingDependsOnCommands() {
        for (String top : Arrays.asList("geometry", "config", "api", "definition", "diagnostics", "ledger", "generation", "clash", "integration", "mixin.rexs", "mixin.dungeons2", "mixin.ancientwarfare")) {
            assertRejected(MAIN, ROOT + "." + top, "import " + ROOT + ".command.RootCommand;");
        }
    }

    @Test
    void rootPackageClasses() {
        assertAccepted(MAIN, ROOT + ".config", "import " + ROOT + ".Tags;");
        assertRejected(MAIN, ROOT + ".geometry", "import " + ROOT + ".Tags;");
        assertRejected(MAIN, ROOT + ".ledger", "import " + ROOT + ".StructureAbstractionsMod;");
        assertRejected(PILOT, ROOT + ".pilot", "import " + ROOT + ".Tags;");
        assertRejected(PILOT, ROOT + ".pilot", "import " + ROOT + ".*;");
    }

    @Test
    void pilotUsesOnlyTheApiFromItsOwnFolder() {
        assertAccepted(PILOT, ROOT + ".pilot", "import " + ROOT + ".api.StructureRegistrationEvent;");
        assertRejected(PILOT, ROOT + ".pilot", "import " + ROOT + ".ledger.PlacementLedger;");
        assertRejected(PILOT, ROOT + ".generation", "class Sneaky {}");
        assertRejected(MAIN, ROOT + ".pilot", "class Misplaced {}");
    }

    @Test
    void unknownPackagesFail() {
        assertRejected(MAIN, ROOT + ".util", "class Helpers {}");
        assertRejected(MAIN, ROOT + ".ledger", "import " + ROOT + ".apiX.Foo;");
        assertRejected(MAIN, ROOT + "x.api", "class Outside {}");
    }

    private static void assertAllowed(String top, String... expected) {
        List<String> sorted = new ArrayList<>(Arrays.asList(expected));
        Collections.sort(sorted);
        assertEquals(sorted, PackageDependencyRules.rulesFor(top), "allowed targets of " + top);
    }

    private static void assertRejected(SourceFolder folder, String filePackage, String text) {
        assertFalse(PackageDependencyRules.violations(folder, filePackage, text).isEmpty(), "expected a violation for " + filePackage + ": " + text);
    }

    private static void assertAccepted(SourceFolder folder, String filePackage, String text) {
        assertEquals(Collections.emptyList(), PackageDependencyRules.violations(folder, filePackage, text));
    }

    private static void assertNoViolations(Path folder, SourceFolder kind) throws IOException {
        List<String> problems = new ArrayList<>();
        for (Path file : javaFiles(folder)) {
            String text = new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
            Matcher matcher = PACKAGE_LINE.matcher(text);
            if (!matcher.find()) {
                problems.add(file + ": no package declaration");
                continue;
            }
            for (String problem : PackageDependencyRules.violations(kind, matcher.group(1), text)) {
                problems.add(file + ": " + problem);
            }
        }
        assertTrue(problems.isEmpty(), String.join(System.lineSeparator(), problems));
    }

    private static List<Path> javaFiles(Path folder) throws IOException {
        if (!Files.isDirectory(folder)) {
            return Collections.emptyList();
        }
        try (Stream<Path> paths = Files.walk(folder)) {
            return paths.filter(p -> p.toString().endsWith(".java")).collect(Collectors.toList());
        }
    }
}
