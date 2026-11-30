package com.mahghuuuls.structureabstractions.integration;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;

import javax.annotation.Nullable;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.InnerClassNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TypeInsnNode;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

/**
 * Confirms, before an adapter acts, that each of its hooks fits the installed build of its mod,
 * so an untested build can be used when everything fits and is left unchanged when
 * something does not. Two checks:
 * <ul>
 * <li>Mixins: {@link HookCheckPlugin} records each Mixin applied to each target class and the
 * handlers the transformed class never calls. A Mixin whose target class is missing, or whose
 * apply failed, is never recorded. {@link #confirmMixins} loads each declared target class
 * without initializing it, so its Mixins apply now, before any world loads, then compares.</li>
 * <li>Members: {@link #missingReference} reads the adapter's own hook classes and checks that
 * every class, field and method of other mods they use exists, by reading class files only.</li>
 * </ul>
 * Both report the first thing that does not fit, for the adapter's WARN line.
 * <p>
 * Known limits: a member reached through a Minecraft or Forge super class is not checked; method
 * handles of lambdas and class constants are not checked; Mixin checks a handler's targets and shadows,
 * not other calls it makes, so a handler calls only its hook class; and a
 * handler counts as attached when the transformed class calls it at least once, even where Mixin
 * skipped some of its injection points, so a changed build can still behave differently. Every
 * hook entry point asks {@link AdapterHook#active} before it reads anything of the mod, so the
 * hooks that did attach do nothing while their adapter is off.
 */
public final class HookCheck {

    static final String MIXIN = "Lorg/spongepowered/asm/mixin/Mixin;";
    private static final Set<String> HANDLERS = new HashSet<>(java.util.Arrays.asList(
            "Lorg/spongepowered/asm/mixin/injection/Inject;",
            "Lorg/spongepowered/asm/mixin/injection/Redirect;"));

    /**
     * Code a hook may use that this check does not look into: the platform, Minecraft and Forge
     * (whose names in the jar differ from the running names), Mixin and the library itself.
     */
    private static final String[] NOT_CHECKED = {"java/", "javax/", "sun/", "jdk/", "net/minecraft/", "net/minecraftforge/",
            "org/spongepowered/", "com/mahghuuuls/structureabstractions/"};

    private static final Set<String> OBJECT_METHODS = new HashSet<>(java.util.Arrays.asList(
            "equals", "hashCode", "toString", "getClass", "notify", "notifyAll", "wait", "clone", "finalize"));

    /** Mixin class name, then target class name (both with dots), then the handlers that did not attach. */
    private static final Map<String, Map<String, List<String>>> APPLIED = new HashMap<>();

    private HookCheck() {
    }

    /** One Mixin as its class declares it. */
    static final class Declared {
        final String mixin;
        final List<String> targets;
        final List<String> handlers;

        Declared(String mixin, List<String> targets, List<String> handlers) {
            this.mixin = mixin;
            this.targets = targets;
            this.handlers = handlers;
        }

        String simpleName() {
            return mixin.substring(mixin.lastIndexOf('.') + 1);
        }
    }

    /** Called by {@link HookCheckPlugin} after Mixin applied one Mixin to one target class. */
    static synchronized void applied(String mixin, String target, List<String> unattached) {
        APPLIED.computeIfAbsent(mixin, k -> new LinkedHashMap<>()).put(target, new ArrayList<>(unattached));
    }

    @Nullable
    private static synchronized List<String> appliedTo(String mixin, String target) {
        Map<String, List<String>> byTarget = APPLIED.get(mixin);
        return byTarget == null ? null : byTarget.get(target);
    }

    /** Forgets what was applied; for tests only. */
    static synchronized void clearForTests() {
        APPLIED.clear();
    }

    /**
     * The Mixin's injector handlers that the transformed target class never calls. Mixin may
     * rename a handler it merges, keeping the original name after its last added {@code $}. An
     * accessor Mixin (an interface) has no handler: it fits when the target class implements it.
     */
    static List<String> unattached(ClassNode mixin, ClassNode target) {
        List<String> missing = new ArrayList<>();
        if ((mixin.access & Opcodes.ACC_INTERFACE) != 0) {
            if (target.interfaces == null || !target.interfaces.contains(mixin.name)) {
                missing.add("accessor");
            }
            return missing;
        }
        Set<String> called = new HashSet<>();
        for (MethodNode m : target.methods) {
            for (AbstractInsnNode insn = m.instructions.getFirst(); insn != null; insn = insn.getNext()) {
                if (insn instanceof MethodInsnNode && ((MethodInsnNode) insn).owner.equals(target.name)) {
                    called.add(((MethodInsnNode) insn).name);
                }
            }
        }
        for (String handler : handlers(mixin)) {
            boolean found = called.contains(handler);
            for (String name : called) {
                found |= name.endsWith("$" + handler);
            }
            if (!found) {
                missing.add(handler);
            }
        }
        return missing;
    }

    /** The Mixin's targets (dotted names) and handlers, read from its class. */
    static Declared declared(ClassNode mixin) {
        List<String> targets = new ArrayList<>();
        for (AnnotationNode a : annotations(mixin.invisibleAnnotations, mixin.visibleAnnotations)) {
            if (!MIXIN.equals(a.desc) || a.values == null) {
                continue;
            }
            for (int i = 0; i + 1 < a.values.size(); i += 2) {
                String key = (String) a.values.get(i);
                Object value = a.values.get(i + 1);
                if (!(value instanceof List)) {
                    continue;
                }
                for (Object v : (List<?>) value) {
                    if ("value".equals(key) && v instanceof Type) {
                        targets.add(((Type) v).getClassName());
                    } else if ("targets".equals(key) && v instanceof String) {
                        targets.add(((String) v).replace('/', '.'));
                    }
                }
            }
        }
        boolean accessor = (mixin.access & Opcodes.ACC_INTERFACE) != 0;
        return new Declared(mixin.name.replace('/', '.'), targets, accessor ? Collections.<String>emptyList() : handlers(mixin));
    }

    private static List<String> handlers(ClassNode mixin) {
        List<String> handlers = new ArrayList<>();
        for (MethodNode m : mixin.methods) {
            for (AnnotationNode a : annotations(m.invisibleAnnotations, m.visibleAnnotations)) {
                if (HANDLERS.contains(a.desc)) {
                    handlers.add(m.name);
                }
            }
        }
        return handlers;
    }

    private static List<AnnotationNode> annotations(@Nullable List<AnnotationNode> a, @Nullable List<AnnotationNode> b) {
        List<AnnotationNode> all = new ArrayList<>();
        if (a != null) {
            all.addAll(a);
        }
        if (b != null) {
            all.addAll(b);
        }
        return all;
    }

    /**
     * Null when every Mixin of the configuration applied to every target class it declares with
     * every hook attached; otherwise the first that did not, as {@code <Mixin>.<handler>} or
     * {@code <Mixin> on <target>}. Each target class is loaded without being initialized, so its
     * Mixins apply now if they have not yet.
     */
    @Nullable
    static String confirmMixins(String config, ClassLoader loader) {
        List<Declared> declared;
        try {
            declared = declared(config, name -> bytes(loader, name));
        } catch (IOException | RuntimeException e) {
            return config + " unreadable: " + e;
        }
        return check(declared, target -> {
            try {
                Class.forName(target, false, loader);
                return true;
            } catch (Exception | Error e) {
                if (e instanceof VirtualMachineError) {
                    throw (VirtualMachineError) e;
                }
                // Never stop the game from loading: a target that cannot load is a hook that did not attach.
                return false;
            }
        });
    }

    /** Every Mixin a configuration lists, read from the class files the reader supplies. */
    static List<Declared> declared(String config, Function<String, byte[]> classFiles) throws IOException {
        byte[] json = classFiles.apply(config);
        if (json == null) {
            throw new IOException("not found");
        }
        JsonObject root;
        try (Reader reader = new InputStreamReader(new java.io.ByteArrayInputStream(json), StandardCharsets.UTF_8)) {
            root = new JsonParser().parse(reader).getAsJsonObject();
        }
        String pkg = root.get("package").getAsString();
        List<Declared> all = new ArrayList<>();
        for (JsonElement e : root.getAsJsonArray("mixins")) {
            String name = (pkg + "." + e.getAsString()).replace('.', '/') + ".class";
            byte[] bytes = classFiles.apply(name);
            if (bytes == null) {
                throw new IOException(name + " not found");
            }
            all.add(declared(read(bytes)));
        }
        return all;
    }

    /** {@link #confirmMixins} once the Mixins are read; {@code load} loads one target class and says whether it exists. */
    @Nullable
    static String check(List<Declared> declared, Predicate<String> load) {
        for (Declared d : declared) {
            if (d.targets.isEmpty()) {
                return d.simpleName() + " has no target";
            }
            for (String target : d.targets) {
                boolean exists = load.test(target);
                List<String> unattached = appliedTo(d.mixin, target);
                if (!exists || unattached == null) {
                    return d.simpleName() + " on " + target;
                }
                if (!unattached.isEmpty()) {
                    return d.simpleName() + "." + unattached.get(0);
                }
            }
        }
        return null;
    }

    /**
     * Null when every class, field and method of other mods that the named classes (and their
     * nested classes) use exists in the installed jars; otherwise the first one that does not, as
     * {@code <class>: <owner>.<member>}. Reads class files only and loads no class.
     *
     * @param classes   dotted names of the adapter's own hook classes
     * @param classFiles returns a class file's bytes by its resource name, or null when it is missing
     */
    @Nullable
    static String missingReference(List<String> classes, Function<String, byte[]> classFiles) {
        Map<String, ClassNode> cache = new HashMap<>();
        List<String> queue = new ArrayList<>(classes);
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < queue.size(); i++) {
            String own = queue.get(i).replace('.', '/');
            if (!seen.add(own)) {
                continue;
            }
            ClassNode node = node(own, classFiles, cache);
            if (node == null) {
                return own.replace('/', '.') + " not found";
            }
            if (node.innerClasses != null) {
                for (InnerClassNode inner : node.innerClasses) {
                    if (inner.name.startsWith(own + "$")) {
                        queue.add(inner.name);
                    }
                }
            }
            String simple = own.substring(own.lastIndexOf('/') + 1);
            for (String type : referencedTypes(node)) {
                if (checked(type) && node(type, classFiles, cache) == null) {
                    return simple + ": " + type.replace('/', '.');
                }
            }
            for (MethodNode m : node.methods) {
                for (AbstractInsnNode insn = m.instructions.getFirst(); insn != null; insn = insn.getNext()) {
                    String missing = null;
                    if (insn instanceof MethodInsnNode) {
                        MethodInsnNode call = (MethodInsnNode) insn;
                        missing = member(call.owner, call.name, call.desc, true, classFiles, cache);
                    } else if (insn instanceof FieldInsnNode) {
                        FieldInsnNode field = (FieldInsnNode) insn;
                        missing = member(field.owner, field.name, field.desc, false, classFiles, cache);
                    }
                    if (missing != null) {
                        return simple + ": " + missing;
                    }
                }
            }
        }
        return null;
    }

    /** Every class the node names in its signatures and instructions, as internal names. */
    private static Set<String> referencedTypes(ClassNode node) {
        Set<String> types = new HashSet<>();
        if (node.superName != null) {
            types.add(node.superName);
        }
        if (node.interfaces != null) {
            types.addAll(node.interfaces);
        }
        for (FieldNode f : node.fields) {
            addType(types, Type.getType(f.desc));
        }
        for (MethodNode m : node.methods) {
            addType(types, Type.getReturnType(m.desc));
            for (Type t : Type.getArgumentTypes(m.desc)) {
                addType(types, t);
            }
            for (AbstractInsnNode insn = m.instructions.getFirst(); insn != null; insn = insn.getNext()) {
                if (insn instanceof TypeInsnNode) {
                    addType(types, Type.getObjectType(((TypeInsnNode) insn).desc));
                } else if (insn instanceof MethodInsnNode) {
                    addType(types, Type.getObjectType(((MethodInsnNode) insn).owner));
                } else if (insn instanceof FieldInsnNode) {
                    addType(types, Type.getObjectType(((FieldInsnNode) insn).owner));
                }
            }
        }
        return types;
    }

    private static void addType(Set<String> types, Type type) {
        while (type.getSort() == Type.ARRAY) {
            type = type.getElementType();
        }
        if (type.getSort() == Type.OBJECT) {
            types.add(type.getInternalName());
        }
    }

    /** Null when the member exists in the owner, its superclasses or its interfaces, or the search reaches code not checked. */
    @Nullable
    private static String member(String owner, String name, String desc, boolean method, Function<String, byte[]> classFiles,
                                 Map<String, ClassNode> cache) {
        if (owner.startsWith("[")) {
            return null;
        }
        if (!checked(owner)) {
            return null;
        }
        List<String> queue = new ArrayList<>();
        queue.add(owner);
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < queue.size(); i++) {
            String type = queue.get(i);
            if (!seen.add(type)) {
                continue;
            }
            if (type.equals("java/lang/Object")) {
                if (method && OBJECT_METHODS.contains(name)) {
                    return null;
                }
                continue;
            }
            if (!checked(type)) {
                // Inherited from code not checked, such as a Minecraft class: assumed to fit.
                return null;
            }
            ClassNode node = node(type, classFiles, cache);
            if (node == null) {
                return type.replace('/', '.');
            }
            if (method) {
                for (MethodNode m : node.methods) {
                    if (m.name.equals(name) && m.desc.equals(desc)) {
                        return null;
                    }
                }
            } else {
                for (FieldNode f : node.fields) {
                    if (f.name.equals(name) && f.desc.equals(desc)) {
                        return null;
                    }
                }
            }
            if (node.superName != null) {
                queue.add(node.superName);
            }
            if (node.interfaces != null) {
                queue.addAll(node.interfaces);
            }
        }
        return owner.replace('/', '.') + "." + name + (method ? desc : "");
    }

    private static boolean checked(String internalName) {
        for (String prefix : NOT_CHECKED) {
            if (internalName.startsWith(prefix)) {
                return false;
            }
        }
        return true;
    }

    @Nullable
    private static ClassNode node(String internalName, Function<String, byte[]> classFiles, Map<String, ClassNode> cache) {
        if (cache.containsKey(internalName)) {
            return cache.get(internalName);
        }
        byte[] bytes = classFiles.apply(internalName + ".class");
        ClassNode node = bytes == null ? null : read(bytes);
        cache.put(internalName, node);
        return node;
    }

    private static ClassNode read(byte[] bytes) {
        ClassNode node = new ClassNode();
        new ClassReader(bytes).accept(node, ClassReader.SKIP_FRAMES);
        return node;
    }

    /** A resource's bytes from the loader, or null when it is missing or unreadable. */
    @Nullable
    static byte[] bytes(ClassLoader loader, String resource) {
        try (InputStream in = loader.getResourceAsStream(resource)) {
            if (in == null) {
                return null;
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            for (int n = in.read(buffer); n > 0; n = in.read(buffer)) {
                out.write(buffer, 0, n);
            }
            return out.toByteArray();
        } catch (IOException e) {
            return null;
        }
    }
}
