package com.mahghuuuls.structureabstractions.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.AnnotationVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.ClassReader;

class HookCheckTest {

    @AfterEach
    void forget() {
        HookCheck.clearForTests();
    }

    /** A class with the given super class and methods; each method may call others ({owner, name, desc}) and read fields. */
    private static byte[] type(String name, String superName, String[] interfaces, int access, Method... methods) {
        ClassWriter w = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        w.visit(Opcodes.V1_8, access, name, null, superName, interfaces);
        for (Method m : methods) {
            MethodVisitor mv = w.visitMethod(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC, m.name, "()V", null, null);
            if (m.annotation != null) {
                mv.visitAnnotation(m.annotation, false).visitEnd();
            }
            mv.visitCode();
            for (String[] call : m.calls) {
                if (call[2].startsWith("(")) {
                    mv.visitMethodInsn(Opcodes.INVOKESTATIC, call[0], call[1], call[2], false);
                } else {
                    mv.visitFieldInsn(Opcodes.GETSTATIC, call[0], call[1], call[2]);
                    mv.visitInsn(Opcodes.POP);
                }
            }
            mv.visitInsn(Opcodes.RETURN);
            mv.visitMaxs(0, 0);
            mv.visitEnd();
        }
        w.visitEnd();
        return w.toByteArray();
    }

    private static final class Method {
        final String name;
        final String annotation;
        final List<String[]> calls;

        Method(String name, String annotation, String[]... calls) {
            this.name = name;
            this.annotation = annotation;
            this.calls = Arrays.asList(calls);
        }
    }

    private static ClassNode node(byte[] bytes) {
        ClassNode n = new ClassNode();
        new ClassReader(bytes).accept(n, 0);
        return n;
    }

    private static final String INJECT = "Lorg/spongepowered/asm/mixin/injection/Inject;";
    private static final String REDIRECT = "Lorg/spongepowered/asm/mixin/injection/Redirect;";

    @Test
    void aHandlerAttachesWhenTheTargetCallsItUnderItsOwnOrARenamedName() {
        ClassNode mixin = node(type("pkg/ThingMixin", "java/lang/Object", null, Opcodes.ACC_PUBLIC,
                new Method("sa$before", INJECT), new Method("sa$swap", REDIRECT), new Method("helper", null)));
        ClassNode both = node(type("mod/Thing", "java/lang/Object", null, Opcodes.ACC_PUBLIC,
                new Method("run", null, new String[]{"mod/Thing", "handler$zza000$sa$before", "()V"},
                        new String[]{"mod/Thing", "sa$swap", "()V"})));
        assertEquals(Collections.emptyList(), HookCheck.unattached(mixin, both));

        ClassNode one = node(type("mod/Thing", "java/lang/Object", null, Opcodes.ACC_PUBLIC,
                new Method("run", null, new String[]{"mod/Thing", "sa$swap", "()V"}),
                new Method("handler$zza000$sa$before", null)));
        assertEquals(Collections.singletonList("sa$before"), HookCheck.unattached(mixin, one),
                "a merged handler that nothing calls did not attach");

        ClassNode elsewhere = node(type("mod/Thing", "java/lang/Object", null, Opcodes.ACC_PUBLIC,
                new Method("run", null, new String[]{"other/Owner", "sa$before", "()V"}, new String[]{"mod/Thing", "sa$swap", "()V"})));
        assertEquals(Collections.singletonList("sa$before"), HookCheck.unattached(mixin, elsewhere), "only calls on the target itself count");
    }

    @Test
    void anAccessorFitsWhenTheTargetImplementsIt() {
        ClassNode accessor = node(type("pkg/ThingAccessor", "java/lang/Object", null,
                Opcodes.ACC_PUBLIC | Opcodes.ACC_INTERFACE | Opcodes.ACC_ABSTRACT));
        ClassNode with = node(type("mod/Thing", "java/lang/Object", new String[]{"pkg/ThingAccessor"}, Opcodes.ACC_PUBLIC));
        ClassNode without = node(type("mod/Thing", "java/lang/Object", null, Opcodes.ACC_PUBLIC));
        assertEquals(Collections.emptyList(), HookCheck.unattached(accessor, with));
        assertEquals(Collections.singletonList("accessor"), HookCheck.unattached(accessor, without));
    }

    /** A Mixin class with its @Mixin annotation, as the compiler keeps it. */
    private static byte[] mixin(String name, boolean accessor, List<String> valueTargets, List<String> stringTargets, String... handlers) {
        ClassWriter w = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        int access = Opcodes.ACC_PUBLIC | (accessor ? Opcodes.ACC_INTERFACE | Opcodes.ACC_ABSTRACT : 0);
        w.visit(Opcodes.V1_8, access, name, null, "java/lang/Object", null);
        AnnotationVisitor a = w.visitAnnotation(HookCheck.MIXIN, false);
        AnnotationVisitor values = a.visitArray("value");
        for (String t : valueTargets) {
            values.visit(null, Type.getObjectType(t));
        }
        values.visitEnd();
        AnnotationVisitor strings = a.visitArray("targets");
        for (String t : stringTargets) {
            strings.visit(null, t);
        }
        strings.visitEnd();
        a.visit("remap", Boolean.FALSE);
        a.visitEnd();
        for (String h : handlers) {
            MethodVisitor mv = w.visitMethod(Opcodes.ACC_PRIVATE, h, "()V", null, null);
            mv.visitAnnotation(INJECT, false).visitEnd();
            mv.visitCode();
            mv.visitInsn(Opcodes.RETURN);
            mv.visitMaxs(0, 0);
            mv.visitEnd();
        }
        w.visitEnd();
        return w.toByteArray();
    }

    @Test
    void theDeclaredTargetsAndHandlersAreReadFromTheMixinClass() {
        HookCheck.Declared d = HookCheck.declared(node(mixin("pkg/CaveMixin", false, Arrays.asList("mod/FireCave", "mod/IceCave"),
                Collections.singletonList("mod.StormCave"), "sa$before")));
        assertEquals("pkg.CaveMixin", d.mixin);
        assertEquals(Arrays.asList("mod.FireCave", "mod.IceCave", "mod.StormCave"), d.targets);
        assertEquals(Collections.singletonList("sa$before"), d.handlers);
        HookCheck.Declared a = HookCheck.declared(node(mixin("pkg/ThingAccessor", true, Collections.singletonList("mod/Thing"),
                Collections.<String>emptyList())));
        assertEquals(Collections.emptyList(), a.handlers);
    }

    @Test
    void everyDeclaredTargetMustBeAppliedWithEveryHookAttached() {
        List<HookCheck.Declared> declared = Arrays.asList(
                new HookCheck.Declared("pkg.CaveMixin", Arrays.asList("mod.FireCave", "mod.IceCave"), Collections.singletonList("sa$before")),
                new HookCheck.Declared("pkg.ThingAccessor", Collections.singletonList("mod.Thing"), Collections.<String>emptyList()));
        List<String> loaded = new java.util.ArrayList<>();
        assertEquals("CaveMixin on mod.FireCave", HookCheck.check(declared, t -> {
            loaded.add(t);
            return true;
        }), "nothing was applied yet");
        assertEquals(Collections.singletonList("mod.FireCave"), loaded, "each target is loaded so its Mixins can apply");

        HookCheck.applied("pkg.CaveMixin", "mod.FireCave", Collections.<String>emptyList());
        HookCheck.applied("pkg.CaveMixin", "mod.IceCave", Collections.singletonList("sa$before"));
        HookCheck.applied("pkg.ThingAccessor", "mod.Thing", Collections.<String>emptyList());
        assertEquals("CaveMixin.sa$before", HookCheck.check(declared, t -> true), "one target without the hook is enough");

        HookCheck.applied("pkg.CaveMixin", "mod.IceCave", Collections.<String>emptyList());
        assertNull(HookCheck.check(declared, t -> true));
        assertEquals("ThingAccessor on mod.Thing", HookCheck.check(declared, t -> !t.equals("mod.Thing")),
                "a target class that cannot load does not fit, even if it was recorded");
        assertEquals("Empty has no target", HookCheck.check(Collections.singletonList(
                new HookCheck.Declared("pkg.Empty", Collections.<String>emptyList(), Collections.<String>emptyList())), t -> true));
    }

    @Test
    void aConfigurationIsReadWithItsMixins() throws IOException {
        Map<String, byte[]> files = new HashMap<>();
        files.put("mixins.test.json", ("{\"package\": \"pkg\", \"required\": false, \"mixins\": [\"CaveMixin\"],"
                + " \"injectors\": {\"defaultRequire\": 0}}").getBytes(StandardCharsets.UTF_8));
        files.put("pkg/CaveMixin.class", mixin("pkg/CaveMixin", false, Collections.singletonList("mod/FireCave"),
                Collections.<String>emptyList(), "sa$before"));
        List<HookCheck.Declared> declared = HookCheck.declared("mixins.test.json", files::get);
        assertEquals(1, declared.size());
        assertEquals(Collections.singletonList("mod.FireCave"), declared.get(0).targets);
        files.remove("pkg/CaveMixin.class");
        org.junit.jupiter.api.Assertions.assertThrows(IOException.class, () -> HookCheck.declared("mixins.test.json", files::get));
        org.junit.jupiter.api.Assertions.assertThrows(IOException.class, () -> HookCheck.declared("mixins.none.json", files::get));
    }

    @Test
    void theShippedMixinsDeclareTheirTargetsAndHandlers() throws IOException {
        ClassLoader loader = getClass().getClassLoader();
        int mixins = 0;
        for (Adapter adapter : AdapterCatalog.all()) {
            assertFalse(adapter.hookClasses().isEmpty(), adapter.id());
            for (String c : adapter.hookClasses()) {
                assertNotNull(HookCheck.bytes(loader, c.replace('.', '/') + ".class"), c);
            }
            if (adapter.mixinConfig() == null) {
                continue;
            }
            String json = new String(HookCheck.bytes(loader, adapter.mixinConfig()), StandardCharsets.UTF_8);
            assertTrue(json.contains("\"defaultRequire\": 0"), adapter.id());
            assertTrue(json.contains("\"plugin\": \"" + HookCheckPlugin.class.getName() + "\""), adapter.id());
            for (HookCheck.Declared d : HookCheck.declared(adapter.mixinConfig(), name -> HookCheck.bytes(loader, name))) {
                mixins++;
                assertFalse(d.targets.isEmpty(), d.mixin);
                assertTrue(d.mixin.endsWith("Accessor") == d.handlers.isEmpty(), d.mixin + " " + d.handlers);
            }
        }
        assertEquals(18, mixins);
        HookCheck.Declared caves = HookCheck.declared(node(HookCheck.bytes(loader,
                "com/mahghuuuls/structureabstractions/mixin/iceandfire/DragonCaveMixin.class")));
        assertEquals(3, caves.targets.size(), caves.targets.toString());
    }

    @Test
    void theMembersOfOtherModsAHookUsesMustExist() {
        Map<String, byte[]> files = new HashMap<>();
        files.put("mod/Base.class", type("mod/Base", "net/minecraft/world/gen/feature/WorldGenerator", null, Opcodes.ACC_PUBLIC,
                new Method("inherited", null)));
        files.put("mod/Thing.class", type("mod/Thing", "mod/Base", null, Opcodes.ACC_PUBLIC, new Method("run", null)));
        String[] run = {"mod/Thing", "run", "()V"};
        String[] inherited = {"mod/Thing", "inherited", "()V"};
        String[] fromMinecraft = {"mod/Thing", "func_180709_b", "()V"};
        String[] own = {"com/mahghuuuls/structureabstractions/Other", "x", "()V"};
        String[] platform = {"java/lang/System", "gc", "()V"};
        files.put("sa/Hooks.class", type("sa/Hooks", "java/lang/Object", null, Opcodes.ACC_PUBLIC,
                new Method("a", null, run, inherited, fromMinecraft, own, platform)));
        List<String> hooks = Collections.singletonList("sa.Hooks");
        assertNull(HookCheck.missingReference(hooks, files::get));

        files.put("mod/Base.class", type("mod/Base", "java/lang/Object", null, Opcodes.ACC_PUBLIC, new Method("inherited", null)));
        files.put("mod/Thing.class", type("mod/Thing", "mod/Base", null, Opcodes.ACC_PUBLIC, new Method("runAll", null)));
        files.put("sa/Hooks.class", type("sa/Hooks", "java/lang/Object", null, Opcodes.ACC_PUBLIC, new Method("a", null, inherited)));
        assertNull(HookCheck.missingReference(hooks, files::get), "found in the mod's own super class");
        files.put("sa/Hooks.class", type("sa/Hooks", "java/lang/Object", null, Opcodes.ACC_PUBLIC, new Method("a", null, run)));
        assertEquals("Hooks: mod.Thing.run()V", HookCheck.missingReference(hooks, files::get));
        files.put("mod/Base.class", type("mod/Base", "net/minecraft/world/gen/feature/WorldGenerator", null, Opcodes.ACC_PUBLIC));
        assertNull(HookCheck.missingReference(hooks, files::get),
                "below a Minecraft class the member may be Minecraft's or Forge's, which are not checked");

        files.remove("mod/Thing.class");
        assertEquals("Hooks: mod.Thing", HookCheck.missingReference(hooks, files::get));
        assertEquals("sa.None not found", HookCheck.missingReference(Collections.singletonList("sa.None"), files::get));

        files.put("mod/Plain.class", type("mod/Plain", "java/lang/Object", null, Opcodes.ACC_PUBLIC));
        files.put("sa/Plain.class", type("sa/Plain", "java/lang/Object", null, Opcodes.ACC_PUBLIC,
                new Method("a", null, new String[]{"mod/Plain", "toString", "()Ljava/lang/String;"})));
        assertNull(HookCheck.missingReference(Collections.singletonList("sa.Plain"), files::get), "Object's own methods fit");
        files.put("sa/Plain.class", type("sa/Plain", "java/lang/Object", null, Opcodes.ACC_PUBLIC,
                new Method("a", null, new String[]{"mod/Plain", "gone", "()V"})));
        assertEquals("Plain: mod.Plain.gone()V", HookCheck.missingReference(Collections.singletonList("sa.Plain"), files::get),
                "a class of the mod that extends only Object must declare what is used");

        files.put("mod/Plain.class", type("mod/Plain", "java/lang/Object", null, Opcodes.ACC_PUBLIC));
        files.put("sa/Field.class", type("sa/Field", "java/lang/Object", null, Opcodes.ACC_PUBLIC,
                new Method("a", null, new String[]{"mod/Plain", "SIZE", "I"})));
        assertEquals("Field: mod.Plain.SIZE", HookCheck.missingReference(Collections.singletonList("sa.Field"), files::get));
    }

    @Test
    void nestedHookClassesAreCheckedToo() {
        Map<String, byte[]> files = new HashMap<>();
        ClassWriter outer = new ClassWriter(0);
        outer.visit(Opcodes.V1_8, Opcodes.ACC_PUBLIC, "sa/Hooks", null, "java/lang/Object", null);
        outer.visitInnerClass("sa/Hooks$1", null, null, 0);
        outer.visitEnd();
        files.put("sa/Hooks.class", outer.toByteArray());
        files.put("sa/Hooks$1.class", type("sa/Hooks$1", "java/lang/Object", null, Opcodes.ACC_PUBLIC,
                new Method("a", null, new String[]{"mod/Gone", "x", "()V"})));
        assertEquals("Hooks$1: mod.Gone", HookCheck.missingReference(Collections.singletonList("sa.Hooks"), files::get));
    }
}
