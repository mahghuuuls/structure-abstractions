package com.mahghuuuls.structureabstractions.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.InputStream;
import java.net.URISyntaxException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.AnnotationVisitor;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TypeInsnNode;
import org.spongepowered.asm.mixin.MixinEnvironment;
import org.spongepowered.asm.mixin.extensibility.IMixinConfig;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

/** How the hook checks are wired into the game: the Mixin plugin, the class loading, and the hooks' first steps. */
class HookWiringTest {

    private static final String ROOT = "com/mahghuuuls/structureabstractions/";

    @AfterEach
    void forget() {
        HookCheck.clearForTests();
    }

    private static ClassNode node(byte[] bytes) {
        ClassNode n = new ClassNode();
        new ClassReader(bytes).accept(n, 0);
        return n;
    }

    private static byte[] resource(String name) {
        byte[] b = HookCheck.bytes(HookWiringTest.class.getClassLoader(), name);
        assertNotNull(b, name);
        return b;
    }

    /** A plain public class, so a class loader can define it. */
    private static byte[] plainClass(String internalName, String[]... calls) {
        ClassWriter w = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        w.visit(Opcodes.V1_8, Opcodes.ACC_PUBLIC, internalName, null, "java/lang/Object", null);
        MethodVisitor mv = w.visitMethod(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC, "run", "()V", null, null);
        mv.visitCode();
        for (String[] c : calls) {
            mv.visitMethodInsn(Opcodes.INVOKESTATIC, c[0], c[1], c[2], false);
        }
        mv.visitInsn(Opcodes.RETURN);
        mv.visitMaxs(0, 0);
        mv.visitEnd();
        w.visitEnd();
        return w.toByteArray();
    }

    private static byte[] mixinClass(String internalName, String target, String handler) {
        ClassWriter w = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        w.visit(Opcodes.V1_8, Opcodes.ACC_PUBLIC, internalName, null, "java/lang/Object", null);
        AnnotationVisitor a = w.visitAnnotation(HookCheck.MIXIN, false);
        AnnotationVisitor v = a.visitArray("value");
        v.visit(null, Type.getObjectType(target));
        v.visitEnd();
        a.visitEnd();
        MethodVisitor mv = w.visitMethod(Opcodes.ACC_PRIVATE, handler, "()V", null, null);
        mv.visitAnnotation("Lorg/spongepowered/asm/mixin/injection/Inject;", false).visitEnd();
        mv.visitCode();
        mv.visitInsn(Opcodes.RETURN);
        mv.visitMaxs(0, 0);
        mv.visitEnd();
        w.visitEnd();
        return w.toByteArray();
    }

    /**
     * A class loader that serves resources from a map and defines the classes in another map;
     * defining a class runs the given step, as Mixin's transformer would apply Mixins then.
     */
    private static final class GameLoader extends ClassLoader {
        final Map<String, byte[]> resources = new HashMap<>();
        final Map<String, byte[]> classes = new HashMap<>();
        final List<String> defined = new ArrayList<>();
        Runnable onDefine = () -> {
        };

        GameLoader() {
            super(null);
        }

        @Override
        protected Class<?> findClass(String name) throws ClassNotFoundException {
            byte[] b = classes.get(name);
            if (b == null) {
                throw new ClassNotFoundException(name);
            }
            defined.add(name);
            onDefine.run();
            return defineClass(name, b, 0, b.length);
        }

        @Override
        public InputStream getResourceAsStream(String name) {
            byte[] b = resources.get(name);
            return b == null ? null : new ByteArrayInputStream(b);
        }
    }

    private static GameLoader gameWithOneMixin() {
        GameLoader loader = new GameLoader();
        loader.resources.put("mixins.test.json", "{\"package\": \"pkg\", \"mixins\": [\"CaveMixin\"]}".getBytes(StandardCharsets.UTF_8));
        loader.resources.put("pkg/CaveMixin.class", mixinClass("pkg/CaveMixin", "mod/FireCave", "sa$before"));
        loader.classes.put("mod.FireCave", plainClass("mod/FireCave"));
        return loader;
    }

    @Test
    void theMixinsApplyWhenTheCheckLoadsTheirTargets() {
        GameLoader loader = gameWithOneMixin();
        loader.onDefine = () -> HookCheck.applied("pkg.CaveMixin", "mod.FireCave", Collections.<String>emptyList());
        assertNull(HookCheck.confirmMixins("mixins.test.json", loader));
        assertEquals(Collections.singletonList("mod.FireCave"), loader.defined, "the target class is loaded by the check");
    }

    @Test
    void aTargetThatIsMissingOrNotTransformedDoesNotFit() {
        GameLoader loader = gameWithOneMixin();
        assertEquals("CaveMixin on mod.FireCave", HookCheck.confirmMixins("mixins.test.json", loader), "loaded, but no Mixin applied");
        GameLoader without = gameWithOneMixin();
        without.classes.clear();
        assertEquals("CaveMixin on mod.FireCave", HookCheck.confirmMixins("mixins.test.json", without));
        assertTrue(HookCheck.confirmMixins("mixins.none.json", without).startsWith("mixins.none.json unreadable"));
    }

    @Test
    void theGameCheckAsksTheMixinsFirstThenTheMembers() {
        GameLoader loader = gameWithOneMixin();
        loader.resources.put("sa/Hooks.class", plainClass("sa/Hooks", new String[]{"mod/FireCave", "gone", "()V"}));
        loader.resources.put("mod/FireCave.class", plainClass("mod/FireCave"));
        Adapter withMixins = new Adapter("test", "Test Mod", "testmod", "mixins.test.json", "Prevent", "Avoid", "none", "00")
                .withHookClasses("sa.Hooks");
        assertEquals("CaveMixin on mod.FireCave", AdapterRegistry.unfit(withMixins, loader));
        HookCheck.applied("pkg.CaveMixin", "mod.FireCave", Collections.<String>emptyList());
        assertEquals("Hooks: mod.FireCave.gone()V", AdapterRegistry.unfit(withMixins, loader));
        loader.resources.put("sa/Hooks.class", plainClass("sa/Hooks", new String[]{"mod/FireCave", "run", "()V"}));
        assertNull(AdapterRegistry.unfit(withMixins, loader));
        Adapter events = new Adapter("events", "Test Mod", "testmod", () -> {
        }, "Prevent", "Avoid", "none", "00").withHookClasses("sa.Missing");
        assertEquals("sa.Missing not found", AdapterRegistry.unfit(events, loader), "an adapter without Mixins gets the member check");
    }

    @Test
    void thePluginRecordsEachAppliedMixinUnderItsDottedNames() {
        ClassNode mixin = node(mixinClass("pkg/CaveMixin", "mod/FireCave", "sa$before"));
        ClassNode target = node(plainClass("mod/FireCave", new String[]{"mod/FireCave", "handler$zza000$sa$before", "()V"}));
        HookCheckPlugin plugin = new HookCheckPlugin();
        plugin.postApply("mod/FireCave", target, "pkg.CaveMixin", info(mixin));
        List<HookCheck.Declared> declared = Collections.singletonList(HookCheck.declared(mixin));
        assertNull(HookCheck.check(declared, t -> true));

        ClassNode bare = node(plainClass("mod/FireCave"));
        plugin.postApply("mod.FireCave", bare, "pkg.CaveMixin", info(mixin));
        assertEquals("CaveMixin.sa$before", HookCheck.check(declared, t -> true));

        plugin.postApply("mod.FireCave", bare, "pkg.CaveMixin", info(null));
        assertTrue(HookCheck.check(declared, t -> true).startsWith("CaveMixin.check failed: "), "a Mixin that cannot be read counts as not attached");
        assertTrue(plugin.shouldApplyMixin("mod.FireCave", "pkg.CaveMixin"), "the plugin changes nothing Mixin does");
        assertNull(plugin.getMixins());
    }

    private static IMixinInfo info(ClassNode node) {
        return new IMixinInfo() {
            @Override
            public IMixinConfig getConfig() {
                return null;
            }

            @Override
            public String getName() {
                return "CaveMixin";
            }

            @Override
            public String getClassName() {
                return "pkg.CaveMixin";
            }

            @Override
            public String getClassRef() {
                return "pkg/CaveMixin";
            }

            @Override
            public byte[] getClassBytes() {
                return null;
            }

            @Override
            public boolean isDetachedSuper() {
                return false;
            }

            @Override
            public ClassNode getClassNode(int flags) {
                if (node == null) {
                    throw new IllegalStateException("unreadable");
                }
                return node;
            }

            @Override
            public List<String> getTargetClasses() {
                return Collections.singletonList("mod.FireCave");
            }

            @Override
            public int getPriority() {
                return 1000;
            }

            @Override
            public MixinEnvironment.Phase getPhase() {
                return null;
            }
        };
    }

    /**
     * Code a hook may run before it asks whether its adapter is on: the platform, Minecraft, Mixin's
     * callback objects and the library's own classes outside the adapters. Not the adapter's
     * accessors or Mixin fields (package {@code mixin/}), and of the adapter packages under
     * {@code integration/} only the guard itself.
     */
    private static boolean allowedBeforeTheGuard(String owner) {
        if (owner.startsWith(ROOT + "mixin/")) {
            return false;
        }
        if (owner.startsWith(ROOT + "integration/") && owner.substring((ROOT + "integration/").length()).contains("/")) {
            return false;
        }
        return owner.startsWith("java/") || owner.startsWith("net/minecraft/") || owner.startsWith("org/spongepowered/")
                || owner.startsWith(ROOT);
    }

    /** The adapter package under {@code integration/} that a hook class belongs to, such as {@code castle}. */
    private static String adapterPackage(String hookClass) {
        String rest = hookClass.startsWith(ROOT + "mixin/") ? hookClass.substring((ROOT + "mixin/").length())
                : hookClass.substring((ROOT + "integration/").length());
        return rest.substring(0, rest.indexOf('/'));
    }

    /**
     * Null when the entry point asks its own adapter's {@code active()} before it uses anything of
     * the supported mod or of the adapter; otherwise what it does wrong.
     *
     * @param redirected the call a redirect handler replaces, which it may make first, as the mod did; or an empty text
     */
    static String unguarded(String hookClass, MethodNode m, String redirected) {
        String guard = ROOT + "integration/" + adapterPackage(hookClass) + "/";
        for (AbstractInsnNode insn = m.instructions.getFirst(); insn != null; insn = insn.getNext()) {
            String owner = null;
            String member = null;
            if (insn instanceof MethodInsnNode) {
                MethodInsnNode call = (MethodInsnNode) insn;
                if (call.name.equals("active") && call.desc.equals("()Z") && call.owner.startsWith(guard)
                        && call.owner.endsWith("Hooks") && call.getOpcode() == Opcodes.INVOKESTATIC) {
                    return null;
                }
                owner = call.owner;
                member = "L" + call.owner + ";" + call.name + call.desc;
            } else if (insn instanceof FieldInsnNode) {
                owner = ((FieldInsnNode) insn).owner;
                member = owner + "." + ((FieldInsnNode) insn).name;
            } else if (insn instanceof TypeInsnNode) {
                Type type = Type.getObjectType(((TypeInsnNode) insn).desc);
                owner = (type.getSort() == Type.ARRAY ? type.getElementType() : type).getInternalName();
                member = "type " + owner;
            }
            if (owner != null && !allowedBeforeTheGuard(owner) && !member.equals(redirected)) {
                return hookClass + "." + m.name + " uses " + member + " before it asks whether its adapter is on";
            }
        }
        return hookClass + "." + m.name + " never asks " + guard + "*Hooks.active()";
    }

    @Test
    void everyHookEntryPointAsksWhetherItsAdapterIsOnBeforeItReadsTheMod() {
        int handlers = 0;
        List<String> classes = new ArrayList<>();
        for (Adapter adapter : AdapterCatalog.all()) {
            if (adapter.mixinConfig() != null) {
                for (HookCheck.Declared d : declaredOf(adapter)) {
                    classes.add(d.mixin.replace('.', '/'));
                }
            }
        }
        classes.add(ROOT + "integration/recurrentcomplex/RecurrentComplexEvents");
        for (String c : classes) {
            ClassNode n = node(resource(c + ".class"));
            for (MethodNode m : n.methods) {
                String redirected = entryPoint(m);
                if (redirected == null) {
                    continue;
                }
                handlers++;
                assertNull(unguarded(c, m, redirected));
            }
        }
        assertEquals(30, handlers, "28 Mixin handlers and 2 event handlers");
    }

    @Test
    void onlyTheLakesOfBiomesOPlentyAreAskedFor() {
        String mixin = ROOT + "mixin/biomesoplenty/";
        int asked = 0;
        for (MethodNode m : node(resource(mixin + "BOPGeneratorBaseMixin.class")).methods) {
            if (entryPoint(m) == null) {
                continue;
            }
            boolean lakes = false;
            for (AbstractInsnNode i : m.instructions.toArray()) {
                if (i.getOpcode() == Opcodes.INSTANCEOF && ((TypeInsnNode) i).desc.equals(mixin + "LakeGeneratorAccessor")) {
                    assertEquals(Opcodes.IFEQ, i.getNext().getOpcode(), "another generator skips the question");
                    lakes = true;
                } else if (i instanceof MethodInsnNode && ((MethodInsnNode) i).name.equals("cancelLakes")) {
                    assertTrue(lakes, "the mod's trees, flowers and ores must stay near a placement");
                    asked++;
                }
            }
        }
        assertEquals(1, asked);
    }

    /** A handler body made of the given instructions, for the checker's own test. */
    private static MethodNode body(AbstractInsnNode... insns) {
        MethodNode m = new MethodNode(Opcodes.ACC_PRIVATE | Opcodes.ACC_STATIC, "sa$afterPlan", "()V", null, null);
        for (AbstractInsnNode i : insns) {
            m.instructions.add(i);
        }
        m.instructions.add(new InsnNode(Opcodes.RETURN));
        return m;
    }

    private static MethodInsnNode call(int opcode, String owner, String name, String desc) {
        return new MethodInsnNode(opcode, owner, name, desc, opcode == Opcodes.INVOKEINTERFACE);
    }

    @Test
    void theGuardCheckFindsAHookThatReadsTheModFirst() {
        String mixin = ROOT + "mixin/dungeons2/DungeonGenerationJobMixin";
        String hooks = ROOT + "integration/dungeons2/DungeonsHooks";
        String accessor = ROOT + "mixin/dungeons2/DungeonGenerationJobAccessor";
        String read = "()Lcom/someguyssoftware/dungeons2/model/Dungeon;";
        assertNull(unguarded(mixin, body(call(Opcodes.INVOKESTATIC, hooks, "active", "()Z"), new TypeInsnNode(Opcodes.CHECKCAST, accessor),
                call(Opcodes.INVOKEINTERFACE, accessor, "getStructureAbstractionsDungeon", read)), ""));
        assertTrue(unguarded(mixin, body(call(Opcodes.INVOKEINTERFACE, accessor, "getStructureAbstractionsDungeon", read),
                call(Opcodes.INVOKESTATIC, hooks, "active", "()Z")), "").contains("before it asks"),
                "the round-1 defect: the accessor read first, the guard after it");
        assertTrue(unguarded(mixin, body(new TypeInsnNode(Opcodes.CHECKCAST, accessor)), "").contains("uses type " + accessor),
                "a cast to an accessor before the guard");
        assertTrue(unguarded(mixin, body(call(Opcodes.INVOKESTATIC, hooks, "cancelPlan", "()Z")), "").contains("before it asks"),
                "another method of the adapter's hooks before the guard");
        assertTrue(unguarded(mixin, body(call(Opcodes.INVOKESTATIC, ROOT + "integration/castle/CastleHooks", "active", "()Z")), "")
                .contains("before it asks"), "another adapter's guard is no guard");
        assertTrue(unguarded(mixin, body(new FieldInsnNode(Opcodes.GETSTATIC, "com/someguyssoftware/dungeons2/Dungeons2", "instance",
                "Ljava/lang/Object;")), "").contains("before it asks"), "a field of the mod before the guard");
        assertTrue(unguarded(mixin, body(new FieldInsnNode(Opcodes.GETFIELD, mixin, "MAX", "I")), "").contains("before it asks"),
                "a Mixin field, which is the mod's field, before the guard");
        assertTrue(unguarded(mixin, body(), "").contains("never asks"));
        String owner = "com/github/alexthe666/iceandfire/world/gen/VillageAvoidance";
        assertNull(unguarded(ROOT + "mixin/iceandfire/WorldGenEventsMixin", body(call(Opcodes.INVOKESTATIC, owner, "intersects", "()Z"),
                call(Opcodes.INVOKESTATIC, ROOT + "integration/iceandfire/IceAndFireHooks", "active", "()Z")),
                "L" + owner + ";intersects()Z"), "a redirect handler may make the call it replaces first");
        assertTrue(unguarded(ROOT + "mixin/iceandfire/WorldGenEventsMixin", body(call(Opcodes.INVOKESTATIC, owner, "intersects", "()Z")), "")
                .contains("before it asks"), "outside a redirect the same call is the mod's code before the guard");
    }

    /**
     * Null when the method is no hook entry point; otherwise the call a redirect handler replaces
     * (which it may make before the guard, as the mod did), or an empty text.
     */
    private static String entryPoint(MethodNode m) {
        List<AnnotationNode> all = new ArrayList<>();
        if (m.visibleAnnotations != null) {
            all.addAll(m.visibleAnnotations);
        }
        if (m.invisibleAnnotations != null) {
            all.addAll(m.invisibleAnnotations);
        }
        for (AnnotationNode a : all) {
            if (a.desc.equals("Lorg/spongepowered/asm/mixin/injection/Inject;") || a.desc.equals("Lnet/minecraftforge/fml/common/eventhandler/SubscribeEvent;")) {
                return "";
            }
            if (a.desc.equals("Lorg/spongepowered/asm/mixin/injection/Redirect;")) {
                for (int i = 0; i < a.values.size(); i += 2) {
                    if ("at".equals(a.values.get(i))) {
                        AnnotationNode at = (AnnotationNode) a.values.get(i + 1);
                        for (int j = 0; j < at.values.size(); j += 2) {
                            if ("target".equals(at.values.get(j))) {
                                return (String) at.values.get(j + 1);
                            }
                        }
                    }
                }
                return "";
            }
        }
        return null;
    }

    private static List<HookCheck.Declared> declaredOf(Adapter adapter) {
        try {
            return HookCheck.declared(adapter.mixinConfig(), name -> HookCheck.bytes(HookWiringTest.class.getClassLoader(), name));
        } catch (java.io.IOException e) {
            throw new AssertionError(e);
        }
    }

    @Test
    void eachAdapterNamesEveryClassOfItsPackageExceptItsDeclaration() throws URISyntaxException {
        for (Adapter adapter : AdapterCatalog.all()) {
            String first = adapter.hookClasses().get(0);
            String pkg = first.substring(0, first.lastIndexOf('.'));
            // The folder that holds the main classes of the adapter's package (tests share the package name elsewhere).
            URL url = getClass().getClassLoader().getResource(first.replace('.', '/') + ".class");
            assertNotNull(url, first);
            Set<String> found = new TreeSet<>();
            File[] files = new File(url.toURI()).getParentFile().listFiles();
            assertNotNull(files, pkg);
            for (File f : files) {
                String name = f.getName();
                if (name.endsWith(".class") && !name.contains("$") && !name.endsWith("Adapter.class")) {
                    found.add(pkg + "." + name.substring(0, name.length() - ".class".length()));
                }
            }
            assertEquals(found, new TreeSet<>(adapter.hookClasses()), adapter.id());
            assertFalse(found.isEmpty(), adapter.id());
        }
    }
}
