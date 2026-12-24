package com.mahghuuuls.structureabstractions.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.mahghuuuls.structureabstractions.diagnostics.DiagnosticLog;
import com.mahghuuuls.structureabstractions.diagnostics.GenerationStats;
import com.mahghuuuls.structureabstractions.ledger.ExternalStructureGate;

class AdapterActivationTest {

    @TempDir
    Path dir;

    private final List<String> info = new ArrayList<>();
    private final List<String> warn = new ArrayList<>();
    private final List<Throwable> causes = new ArrayList<>();
    private final DiagnosticLog log = new DiagnosticLog(new DiagnosticLog.Sink() {
        @Override
        public void info(String message) {
            info.add(message);
        }

        @Override
        public void warn(String message) {
            warn.add(message);
        }

        @Override
        public void error(String message, Throwable cause) {
            warn.add("ERROR " + message);
        }

        @Override
        public void warn(String message, Throwable cause) {
            warn.add(message);
            causes.add(cause);
        }
    }, false);

    @AfterEach
    void forget() {
        AdapterActivation.clearForTests();
        AdapterRegistry.clearCurrentForTests();
        System.clearProperty(AdapterRegistry.FAIL_PROPERTY);
    }

    /** A jar stand-in with known contents, and an adapter that verifies exactly that build. */
    private File jar(String contents) throws IOException {
        Path p = dir.resolve(contents + ".jar");
        Files.write(p, contents.getBytes(StandardCharsets.UTF_8));
        return p.toFile();
    }

    private Adapter adapterFor(File verifiedJar) {
        return new Adapter("test", "Test Mod", "testmod", "mixins.test.json", "Prevent", "Avoid", "none",
                VerifiedBuilds.sha256(verifiedJar));
    }

    private static AdapterActivation.Environment env(File source, boolean on) {
        return new AdapterActivation.Environment() {
            @Override
            public File targetSource(String modId) {
                return "testmod".equals(modId) ? source : null;
            }

            @Override
            public boolean switchedOn(String adapter) {
                return on;
            }
        };
    }

    @Test
    void reasonsInOrder() throws IOException {
        File good = jar("good");
        File changed = jar("changed");
        Adapter a = adapterFor(good);
        assertEquals("off: Test Mod not installed", AdapterActivation.decide(a, env(null, false), true));
        assertEquals(AdapterActivation.DISABLED, AdapterActivation.decide(a, env(good, false), true));
        assertEquals(AdapterActivation.NO_MIXIN_RUNTIME, AdapterActivation.decide(a, env(good, true), false));
        assertEquals(AdapterActivation.NO_MIXIN_RUNTIME, AdapterActivation.decide(a, env(changed, true), false),
                "without a Mixin runtime the build is not checked");
        assertEquals(AdapterActivation.UNTESTED, AdapterActivation.decide(a, env(changed, true), true));
        assertEquals(AdapterActivation.UNTESTED, AdapterActivation.decide(a, env(dir.toFile(), true), true), "a folder is no verified build");
        assertEquals(AdapterActivation.ACTIVE, AdapterActivation.decide(a, env(good, true), true));
    }

    @Test
    void anAdapterWithoutMixinsNeedsNoMixinRuntimeAndStartsItsEventsWhenActive() throws IOException {
        File good = jar("good");
        File changed = jar("changed");
        int[] started = new int[1];
        Adapter e = new Adapter("events", "Test Mod", "testmod", () -> started[0]++, "Prevent", "Avoid", "none",
                VerifiedBuilds.sha256(good));
        assertEquals(AdapterActivation.ACTIVE, AdapterActivation.decide(e, env(good, true), false));
        assertEquals(AdapterActivation.UNTESTED, AdapterActivation.decide(e, env(changed, true), false));
        assertEquals(AdapterActivation.DISABLED, AdapterActivation.decide(e, env(good, false), false));
        assertEquals(AdapterActivation.ACTIVE, AdapterActivation.atStartup(e, env(good, true)), "nothing asks at late load");

        AdapterRegistry unfit = new AdapterRegistry(log, new GenerationStats());
        unfit.load(java.util.Arrays.asList(e), env(changed, true));
        assertEquals(0, started[0], "nothing starts before the hooks are confirmed");
        unfit.confirmHooks(adapter -> "Events: mod.Thing.gone()V");
        assertEquals(0, started[0], "an untested build whose hooks do not fit starts nothing");
        AdapterRegistry untested = new AdapterRegistry(log, new GenerationStats());
        untested.load(java.util.Arrays.asList(e), env(changed, true));
        untested.confirmHooks(adapter -> null);
        assertEquals(1, started[0], "an untested build whose hooks fit starts its events");
        AdapterRegistry registry = new AdapterRegistry(log, new GenerationStats());
        registry.load(java.util.Arrays.asList(e), env(good, true));
        registry.makeCurrentForTests();
        assertFalse(AdapterRegistry.active("events"), "no adapter acts before its hooks are confirmed");
        registry.confirmHooks(adapter -> null);
        assertEquals(2, started[0]);
        assertTrue(AdapterRegistry.active("events"));

        Adapter broken = new Adapter("broken", "Test Mod", "testmod", () -> {
            throw new IllegalStateException("boom");
        }, "Prevent", "Avoid", "none", VerifiedBuilds.sha256(good));
        AdapterRegistry r2 = new AdapterRegistry(log, new GenerationStats());
        r2.load(java.util.Arrays.asList(broken), env(good, true));
        r2.confirmHooks(adapter -> null);
        r2.makeCurrentForTests();
        assertFalse(AdapterRegistry.active("broken"));
        assertEquals("off: failed: java.lang.IllegalStateException: boom", r2.rows().get(0).state);
    }

    @Test
    void theLateLoadersAnswerIsKeptForStartup() throws IOException {
        File good = jar("good");
        Adapter a = adapterFor(good);
        assertEquals(AdapterActivation.NO_MIXIN_RUNTIME, AdapterActivation.atStartup(a, env(good, true)), "no late load: no Mixin runtime");
        assertTrue(AdapterActivation.atLateLoad(a, env(good, true)));
        assertEquals(AdapterActivation.ACTIVE, AdapterActivation.atStartup(a, env(good, true)));

        Adapter other = new Adapter("other", "Other", "testmod", "mixins.other.json", "Prevent", "Avoid", "none", "00");
        assertTrue(AdapterActivation.atLateLoad(other, env(good, true)), "an untested build's Mixins are queued too");
        AdapterActivation.lateLoadFailed(other, new IllegalStateException("boom"));
        assertEquals("off: failed: java.lang.IllegalStateException: boom", AdapterActivation.atStartup(other, env(good, true)));
    }

    @Test
    void sha256OfAKnownText() throws IOException {
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", VerifiedBuilds.sha256(jar("abc")));
        assertNull(VerifiedBuilds.sha256(dir.toFile()));
        assertNull(VerifiedBuilds.sha256(null));
    }

    @Test
    void theRegistryLogsOneLinePerAdapterAndContainsFailures() throws IOException {
        File good = jar("good");
        File changed = jar("changed");
        Adapter a = adapterFor(good);
        Adapter b = new Adapter("unverified", "Other Mod", "testmod", "mixins.u.json", "Prevent", "Avoid", "none", "00");
        AdapterActivation.atLateLoad(a, env(good, true));
        GenerationStats stats = new GenerationStats();
        AdapterRegistry registry = new AdapterRegistry(log, stats);
        java.util.List<Adapter> catalog = java.util.Arrays.asList(a, b);
        registry.load(catalog, new AdapterActivation.Environment() {
            @Override
            public File targetSource(String modId) {
                return changed;
            }

            @Override
            public boolean switchedOn(String adapter) {
                return true;
            }
        });
        registry.makeCurrentForTests();
        assertEquals(0, info.size(), "the lines are logged once the hooks are confirmed");
        registry.confirmHooks(adapter -> null);
        assertEquals(2, info.size());
        assertEquals("Adapter test (Test Mod): active", info.get(0));
        assertTrue(info.get(1).startsWith("Adapter unverified (Other Mod): off: Mixin runtime missing"), info.get(1));
        assertTrue(AdapterRegistry.active("test"));
        assertFalse(AdapterRegistry.active("unverified"));
        assertEquals(2, registry.rows().size());
        assertEquals("Prevent", registry.rows().get(0).libraryFirst);

        AdapterRegistry.decided("test", "k", resultOf(ExternalStructureGate.Decision.CANCEL, true));
        AdapterRegistry.decided("test", "k", resultOf(ExternalStructureGate.Decision.CANCEL, false));
        AdapterRegistry.decided("test", "m", resultOf(ExternalStructureGate.Decision.PROCEED, true));
        assertEquals(1, stats.adapterCancellations(), "a saved answer is not counted again");
        assertEquals(1, stats.adapterRecords());

        AdapterRegistry.checkDeveloperFailure("test");
        System.setProperty(AdapterRegistry.FAIL_PROPERTY, "test");
        IllegalStateException forced = org.junit.jupiter.api.Assertions.assertThrows(IllegalStateException.class,
                () -> AdapterRegistry.checkDeveloperFailure("test"));
        AdapterRegistry.failed("test", "structure camp at 1 2 3", forced);
        AdapterRegistry.failed("test", "structure camp at 4 5 6", forced);
        assertFalse(AdapterRegistry.active("test"), "off for the rest of the start");
        assertEquals(1, warn.size(), "one WARN line");
        assertTrue(warn.get(0).contains("structure camp at 1 2 3") && warn.get(0).contains("forced failure"), warn.get(0));
        assertEquals(java.util.Collections.singletonList(forced), causes, "the error itself reaches the log, so its stack trace is kept");
        assertTrue(registry.rows().get(0).state.startsWith("off: failed: "), registry.rows().get(0).state);
    }

    @Test
    void anUntestedBuildWhoseHooksFitIsActiveWithOneWarning() throws IOException {
        File good = jar("good");
        File changed = jar("changed");
        Adapter a = adapterFor(good);
        assertTrue(AdapterActivation.atLateLoad(a, env(changed, true)), "its Mixins are queued");
        AdapterRegistry registry = new AdapterRegistry(log, new GenerationStats());
        registry.load(java.util.Collections.singletonList(a), env(changed, true));
        registry.makeCurrentForTests();
        registry.confirmHooks(adapter -> null);
        assertTrue(AdapterRegistry.active("test"));
        assertEquals(0, info.size());
        assertEquals(java.util.Collections.singletonList("Adapter test (Test Mod): active: untested build; installed jar SHA-256 "
                + VerifiedBuilds.sha256(changed) + "; every hook attached, but the library was not tested with this build"), warn);
        assertEquals(AdapterActivation.UNTESTED, registry.rows().get(0).state);

        AdapterRegistry.failed("test", "structure camp at 1 2 3", new IllegalStateException("boom"));
        assertFalse(AdapterRegistry.active("test"), "an error in a hook still turns it off");
    }

    @Test
    void aHookThatDidNotAttachKeepsTheAdapterOffWithOneWarning() throws IOException {
        File good = jar("good");
        File changed = jar("changed");
        Adapter a = adapterFor(good);
        AdapterActivation.atLateLoad(a, env(changed, true));
        AdapterRegistry registry = new AdapterRegistry(log, new GenerationStats());
        registry.load(java.util.Collections.singletonList(a), env(changed, true));
        registry.makeCurrentForTests();
        registry.confirmHooks(adapter -> "GeneratorMixin.sa$beforeBuild");
        assertFalse(AdapterRegistry.active("test"));
        String state = "off: hook did not attach (GeneratorMixin.sa$beforeBuild)";
        assertEquals(state, registry.rows().get(0).state);
        assertEquals(java.util.Collections.singletonList("Adapter test (Test Mod): " + state + "; installed jar SHA-256 "
                + VerifiedBuilds.sha256(changed) + "; Test Mod continues unchanged"), warn);
    }

    @Test
    void aVerifiedBuildIsCheckedTooAndACheckThatFailsCountsAsNotAttached() throws IOException {
        File good = jar("good");
        Adapter a = adapterFor(good);
        Adapter b = new Adapter("second", "Second Mod", "testmod", "mixins.second.json", "Prevent", "Avoid", "none", VerifiedBuilds.sha256(good));
        AdapterActivation.atLateLoad(a, env(good, true));
        AdapterActivation.atLateLoad(b, env(good, true));
        List<String> asked = new ArrayList<>();
        AdapterRegistry registry = new AdapterRegistry(log, new GenerationStats());
        registry.load(java.util.Arrays.asList(a, b), env(good, true));
        registry.makeCurrentForTests();
        registry.confirmHooks(adapter -> {
            asked.add(adapter.id());
            if (adapter.id().equals("second")) {
                throw new IllegalStateException("unreadable");
            }
            return "GeneratorMixin on mod.Generator";
        });
        assertEquals(java.util.Arrays.asList("test", "second"), asked);
        assertEquals("off: hook did not attach (GeneratorMixin on mod.Generator)", registry.rows().get(0).state);
        assertEquals("off: hook did not attach (check failed: java.lang.IllegalStateException: unreadable)", registry.rows().get(1).state);
        assertFalse(AdapterRegistry.active("test"));
        assertFalse(AdapterRegistry.active("second"));
        assertEquals(2, warn.size());
    }

    @Test
    void anAdapterThatIsOffIsNotChecked() throws IOException {
        File good = jar("good");
        Adapter a = adapterFor(good);
        AdapterRegistry registry = new AdapterRegistry(log, new GenerationStats());
        registry.load(java.util.Collections.singletonList(a), env(good, false));
        registry.confirmHooks(adapter -> {
            throw new AssertionError("not asked");
        });
        assertEquals(java.util.Collections.singletonList("Adapter test (Test Mod): off: disabled in config"), info);
    }

    @Test
    void everyShippedAdapterNamesItsHookClasses() {
        for (Adapter a : AdapterCatalog.all()) {
            assertFalse(a.hookClasses().isEmpty(), a.id());
            for (String c : a.hookClasses()) {
                assertTrue(c.startsWith("com.mahghuuuls.structureabstractions.integration."), c);
            }
        }
        assertEquals(java.util.Arrays.asList("com.mahghuuuls.structureabstractions.integration.recurrentcomplex.RecurrentComplexEnvelope",
                "com.mahghuuuls.structureabstractions.integration.recurrentcomplex.RecurrentComplexEvents",
                "com.mahghuuuls.structureabstractions.integration.recurrentcomplex.RecurrentComplexHooks"),
                AdapterCatalog.all().get(6).hookClasses());
    }

    @Test
    void theShippedCatalogHasItsAdaptersWithTheirPinnedBuilds() {
        assertEquals(15, AdapterCatalog.all().size());
        Adapter rexs = AdapterCatalog.all().get(0);
        assertEquals("rexs", rexs.id());
        assertEquals("additionalstructures", rexs.targetModId());
        assertTrue(rexs.verifiedSha256().contains("e67d245d68db8c8e292f08ee078ad1e5190ae292d014833784142849de499694"));
        assertEquals(rexs, AdapterCatalog.byMixinConfig("mixins.structureabstractions.rexs.json"));
        Adapter dungeons = AdapterCatalog.all().get(1);
        assertEquals("dungeons2", dungeons.id());
        assertEquals("dungeons2", dungeons.targetModId());
        assertTrue(dungeons.verifiedSha256().contains("d18667902b76c8261c27a48392cc365a9a2d95d05c9ed59a5407e675e45cdcc2"));
        assertEquals(dungeons, AdapterCatalog.byMixinConfig("mixins.structureabstractions.dungeons2.json"));
        assertEquals("Structures generated before the adapter was active are unknown to the library", rexs.limits());
        assertEquals("Structures generated before the adapter was active are unknown to the library", dungeons.limits());
        Adapter aw2 = AdapterCatalog.all().get(2);
        assertEquals("Structures generated before the adapter was active are unknown to the library; towns included; "
                + "Ancient Warfare 2's own forced chunk generation remains; a rare liquid cascade can pass the recorded envelope; "
                + "with library placements Ancient Warfare 2 can generate much more terrain and need more memory", aw2.limits());
        for (Adapter a : AdapterCatalog.all()) {
            assertEquals("Prevent", a.libraryFirst(), a.id());
            assertEquals("Avoid", a.externalFirst(), a.id());
        }
        assertEquals("ancientwarfare", aw2.id());
        assertEquals("ancientwarfarestructure", aw2.targetModId());
        assertTrue(aw2.verifiedSha256().contains("978df201769377420f0585820437dd6a99140ebc54ea0e9efbbac894b43e7754"));
        assertEquals(aw2, AdapterCatalog.byMixinConfig("mixins.structureabstractions.ancientwarfare.json"));
        Adapter castle = AdapterCatalog.all().get(3);
        assertEquals("castle", castle.id());
        assertEquals("castle_dungeons", castle.targetModId());
        assertTrue(castle.verifiedSha256().contains("5c8cce266eeff4727fac61a2be2ff5f3d9629ed0257cc56f939d57d157c8836d"));
        assertEquals(castle, AdapterCatalog.byMixinConfig("mixins.structureabstractions.castle.json"));
        assertEquals("Structures generated before the adapter was active are unknown to the library; "
                + "Castle Dungeons' own reach into chunks up to 2 away remains; "
                + "a rare chain of breaking plants can pass the recorded envelope", castle.limits());
        Adapter cqr = AdapterCatalog.all().get(4);
        assertEquals("chocolatequest", cqr.id());
        assertEquals("cqrepoured", cqr.targetModId());
        assertTrue(cqr.verifiedSha256().contains("5b924094259574e291499a6416f4f4d12baeb264abac4c15b599155cc78ba9ea"));
        assertEquals(cqr, AdapterCatalog.byMixinConfig("mixins.structureabstractions.chocolatequest.json"));
        assertEquals("Structures generated before the adapter was active are unknown to the library; "
                + "dungeons placed with CQR's dungeon placer item or import command are unknown to the library; "
                + "the Wall in the North's row and 4 blocks on each side are reserved from the first start with the wall on, and stay reserved; "
                + "a rare chain of breaking plants can pass the recorded envelope", cqr.limits());
        Adapter dld = AdapterCatalog.all().get(5);
        assertEquals("doomlike", dld.id());
        assertEquals("dldungeonsjbg", dld.targetModId());
        assertTrue(dld.verifiedSha256().contains("ee9b54c35280c5d9ee70ac50e0c47d5bff51d4c2ac0c10240e2ce54824a9d9c6"));
        assertEquals(dld, AdapterCatalog.byMixinConfig("mixins.structureabstractions.doomlike.json"));
        assertEquals("Structures generated before the adapter was active are unknown to the library; "
                + "a dungeon's parts built before the adapter was active stay; "
                + "a dungeon that Doomlike Dungeons plans again after a restart is decided again, and its parts built under the earlier plan stay; "
                + "a rare chain of breaking plants or liquid cascade can pass the recorded envelope", dld.limits());
        Adapter rc = AdapterCatalog.all().get(6);
        assertEquals("recurrentcomplex", rc.id());
        assertEquals("reccomplex", rc.targetModId());
        assertTrue(rc.verifiedSha256().contains("f0019fd07cfea901c2e52da75064d24195d23ce730cee2d1c4789fb6473a8819"));
        assertNull(rc.mixinConfig(), "it needs no Mixin");
        assertTrue(rc.startEvents() != null, "it starts event handlers instead");
        assertEquals("Prevent", rc.libraryFirst());
        assertEquals("Avoid", rc.externalFirst());
        assertEquals("Structures generated before the adapter was active are unknown to the library; "
                + "static and child structures cannot be cancelled: they are recorded, and reported when they hit a library placement; "
                + "trees, big mushrooms and cacti it grows in place of vanilla ones are not recorded, like vanilla ones, and are cancelled only where their box and reach would meet a library placement, so a chain of leaves they clear can, rarely, reach one; "
                + "parts a structure's world scripts build without a name are not seen, and commands they run can change blocks outside the recorded envelope; "
                + "a structure built at once, not chunk by chunk (such as by a command), can clear a chain of floating leaves or logs past its envelope", rc.limits());
        Adapter iaf = AdapterCatalog.all().get(7);
        assertEquals("iceandfire", iaf.id());
        assertEquals("iceandfire", iaf.targetModId());
        assertTrue(iaf.verifiedSha256().contains("17f2f99ad9f99cf5be1c171a1b37d5ce70b454d7cca10c9c4891e9a8550b7d1a"));
        assertEquals(iaf, AdapterCatalog.byMixinConfig("mixins.structureabstractions.iceandfire.json"));
        assertEquals("Prevent", iaf.libraryFirst());
        assertEquals("Avoid", iaf.externalFirst());
        assertEquals("Structures generated before the adapter was active are unknown to the library; "
                + "dragon dens and myrmex hives are decided on their largest possible size, so many are cancelled near library placements; "
                + "a myrmex hive holds its largest possible size while it builds, then only what it built, and an entrance tunnel climbing more than 64 blocks can pass that largest size; "
                + "Ice and Fire's structure locator can still point at a dragon den, myrmex hive or pixie village the library cancelled; "
                + "a rare liquid flow or chain of reacting blocks can pass the recorded envelope; "
                + "dragons breaking blocks later is not generation and is not covered", iaf.limits());
        Adapter natura = AdapterCatalog.all().get(8);
        assertEquals("natura", natura.id());
        assertEquals("natura", natura.targetModId());
        assertTrue(natura.verifiedSha256().contains("912bf41c93bd99f56bbec430e1fcbfa6d363d4d03fa2ede98ca9a5dbb71b3865"));
        assertEquals(natura, AdapterCatalog.byMixinConfig("mixins.structureabstractions.natura.json"));
        assertEquals("Redwoods only: world generation plants none within about 25 columns of a library placement, also above a deep one; "
                + "a redwood that grows from a sapling is not stopped", natura.limits());
        Adapter cities = AdapterCatalog.all().get(9);
        assertEquals("betternether", cities.id());
        assertEquals("betternether", cities.targetModId());
        assertTrue(cities.verifiedSha256().contains("0b89ac61174b8555573b8916159db082881f9da5de2632232a155ee330e4bece"));
        assertEquals(cities, AdapterCatalog.byMixinConfig("mixins.structureabstractions.betternether.json"));
        Adapter bastions = AdapterCatalog.all().get(10);
        assertEquals("netherbackport", bastions.id());
        assertEquals("nb", bastions.targetModId());
        assertTrue(bastions.verifiedSha256().contains("0e33279ffe83da7ff18e19c01fa17cf31eb66873f9676a9164a4c0cf58f08490"));
        assertEquals(bastions, AdapterCatalog.byMixinConfig("mixins.structureabstractions.netherbackport.json"));
        Adapter end = AdapterCatalog.all().get(11);
        assertEquals("endexpansion", end.id());
        assertEquals("ee", end.targetModId());
        assertTrue(end.verifiedSha256().contains("5138d5452f9e9abd5a0ccb9483d83be52b0607ba24bed2896a863fc8e7d6105a"));
        assertEquals(end, AdapterCatalog.byMixinConfig("mixins.structureabstractions.endexpansion.json"));
        Adapter additions = AdapterCatalog.all().get(12);
        assertEquals("dungeonadditions", additions.id());
        assertEquals("da", additions.targetModId());
        assertTrue(additions.verifiedSha256().contains("5dfc1c4dc3897d716c1251c89455caf55a4d49e768938971e947ea1b55e79c47"));
        assertEquals(additions, AdapterCatalog.byMixinConfig("mixins.structureabstractions.dungeonadditions.json"));
        Adapter rtg = AdapterCatalog.all().get(13);
        assertEquals("rtg", rtg.id());
        assertEquals("rtg", rtg.targetModId());
        assertTrue(rtg.verifiedSha256().contains("51d35d965c4031a9cf5ddab3c2a3ac849238e124e1b8d230309f1f1f0c6bfa59"));
        assertEquals(rtg, AdapterCatalog.byMixinConfig("mixins.structureabstractions.rtg.json"));
        Adapter lakes = AdapterCatalog.all().get(14);
        assertEquals("biomesoplenty", lakes.id());
        assertEquals("biomesoplenty", lakes.targetModId());
        assertTrue(lakes.verifiedSha256().contains("1c53d3ee39f557162591f618c58b79dc6861d24522ef785794ee4a815f8a3908"));
        assertEquals(lakes, AdapterCatalog.byMixinConfig("mixins.structureabstractions.biomesoplenty.json"));
        assertNull(AdapterCatalog.byMixinConfig("mixins.other.json"));
        assertEquals(java.util.Arrays.asList("mixins.structureabstractions.rexs.json", "mixins.structureabstractions.dungeons2.json",
                "mixins.structureabstractions.ancientwarfare.json", "mixins.structureabstractions.castle.json",
                "mixins.structureabstractions.chocolatequest.json", "mixins.structureabstractions.doomlike.json",
                "mixins.structureabstractions.iceandfire.json", "mixins.structureabstractions.natura.json",
                "mixins.structureabstractions.betternether.json", "mixins.structureabstractions.netherbackport.json",
                "mixins.structureabstractions.endexpansion.json", "mixins.structureabstractions.dungeonadditions.json",
                "mixins.structureabstractions.rtg.json", "mixins.structureabstractions.biomesoplenty.json"),
                new LateMixinLoader().getMixinConfigs());
    }

    private static ExternalStructureGate.Result resultOf(ExternalStructureGate.Decision decision, boolean first) {
        try {
            java.lang.reflect.Constructor<ExternalStructureGate.Result> c =
                    ExternalStructureGate.Result.class.getDeclaredConstructor(ExternalStructureGate.Decision.class, boolean.class);
            c.setAccessible(true);
            return c.newInstance(decision, first);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }
}
