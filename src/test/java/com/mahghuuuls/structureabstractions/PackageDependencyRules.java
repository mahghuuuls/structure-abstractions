package com.mahghuuuls.structureabstractions;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The package dependency rules of the library, checked against source text with comments and
 * string literals removed, so fully qualified names count as well as imports.
 *
 * <p>Each top-level package below the root may refer only to the root packages listed for it, so
 * every rule, saved format and lifecycle step keeps one owner and dependencies point one way.
 * Mixin types may appear only in the integration and mixin packages, so the core keeps working
 * when no Mixin runtime is installed. Each adapter stays in its own package pair, so one
 * adapter's breakage cannot spread to another. The pilot mod lives only in the pilot source
 * folder and may use only the public API, so it proves that API the way an outside mod would.
 *
 * <p>A few rules here are stricter than they strictly need to be, and loosening them is a
 * deliberate design change: the configuration package uses nothing else in the mod; diagnostics
 * uses only the API and the configuration; of the root-package classes only the generated
 * {@code Tags} constants may be used outside the root package, and never by geometry or the
 * pilot; root wiring may use the shared integration package but not an adapter's own package;
 * an adapter's own package reaches the ledger only through the shared integration package.
 */
final class PackageDependencyRules {

    static final String ROOT = "com.mahghuuuls.structureabstractions";

    /** Which source folder a file came from. */
    enum SourceFolder { MAIN, PILOT }

    private static final String IDENT = "[A-Za-z_$][A-Za-z0-9_$]*";
    private static final Pattern ROOT_REFERENCE =
            Pattern.compile("(?<![\\w$.])" + Pattern.quote(ROOT) + "\\.(\\*|" + IDENT + ")(?:\\.(\\*|" + IDENT + "))?");
    private static final List<String> MIXIN_PREFIXES = Arrays.asList("org.spongepowered", "zone.rong.mixinbooter", "com.llamalad7.mixinextras");
    private static final Pattern MINECRAFT_REFERENCE = Pattern.compile("(?<![\\w$.])(net\\.minecraft|net\\.minecraftforge)\\.");

    private static final String TAGS = "Tags";
    private static final Set<String> MAY_NOT_USE_TAGS = new HashSet<>(Arrays.asList("geometry", "pilot"));

    /** Top-level package mapped to the other top-level packages it may refer to. */
    private static final Map<String, Set<String>> ALLOWED = new HashMap<>();

    static {
        allow("geometry");
        allow("config");
        allow("api");
        allow("definition", "geometry", "api");
        allow("diagnostics", "api", "config");
        allow("ledger", "geometry", "definition", "api", "diagnostics");
        allow("generation", "ledger", "definition", "geometry", "diagnostics", "config", "api");
        allow("clash", "ledger", "definition", "geometry", "diagnostics", "config", "api");
        allow("creatures", "ledger", "definition", "geometry", "diagnostics", "config", "api");
        allow("command", "geometry", "api", "definition", "ledger", "generation", "clash", "creatures", "diagnostics", "config");
        allow("integration", "ledger", "geometry", "diagnostics", "config");
        allow("mixin", "integration");
        allow("pilot", "api");
    }

    private PackageDependencyRules() {
    }

    private static void allow(String from, String... to) {
        ALLOWED.put(from, new HashSet<>(Arrays.asList(to)));
    }

    /**
     * Returns every rule broken by one source file.
     *
     * @param folder      the source folder the file was found in
     * @param filePackage the package the file declares
     * @param source      the file's full text
     */
    static List<String> violations(SourceFolder folder, String filePackage, String source) {
        List<String> problems = new ArrayList<>();
        boolean isRoot = filePackage.equals(ROOT);
        if (!isRoot && !filePackage.startsWith(ROOT + ".")) {
            problems.add("file is outside the root package: " + filePackage);
            return problems;
        }
        String[] segments = isRoot ? new String[0] : filePackage.substring(ROOT.length() + 1).split("\\.");
        String top = isRoot ? "" : segments[0];
        String sub = segments.length > 1 ? segments[1] : null;

        if (!isRoot && !ALLOWED.containsKey(top)) {
            problems.add("package " + filePackage + " is not one of the approved packages");
            return problems;
        }
        if (folder == SourceFolder.PILOT && !top.equals("pilot")) {
            problems.add("pilot source folder holds " + filePackage + "; pilot sources must sit in " + ROOT + ".pilot");
        }
        if (folder == SourceFolder.MAIN && top.equals("pilot")) {
            problems.add("library source folder holds pilot package " + filePackage);
        }
        if (top.equals("mixin") && sub == null) {
            problems.add("Mixins must sit in a per-adapter package below " + ROOT + ".mixin, not in " + filePackage);
        }

        String code = stripCommentsAndLiterals(source);
        Matcher matcher = ROOT_REFERENCE.matcher(code);
        while (matcher.find()) {
            checkReference(filePackage, isRoot, top, sub, matcher.group(1), matcher.group(2), problems);
        }

        boolean mixinAllowed = top.equals("integration") || top.equals("mixin");
        for (String prefix : MIXIN_PREFIXES) {
            if (!mixinAllowed && Pattern.compile("(?<![\\w$.])" + Pattern.quote(prefix) + "\\.").matcher(code).find()) {
                problems.add(filePackage + " refers to Mixin type " + prefix);
            }
        }
        if (top.equals("geometry") && MINECRAFT_REFERENCE.matcher(code).find()) {
            problems.add(filePackage + " refers to Minecraft or Forge types");
        }
        return problems;
    }

    private static void checkReference(String filePackage, boolean isRoot, String top, String sub,
                                       String first, String second, List<String> problems) {
        boolean firstIsPackage = Character.isLowerCase(first.charAt(0));
        if (!firstIsPackage) {
            // A class in the root package, or a wildcard import of the root package.
            if (isRoot) {
                return;
            }
            if (first.equals(TAGS) && !MAY_NOT_USE_TAGS.contains(top)) {
                return;
            }
            problems.add(filePackage + " refers to " + ROOT + "." + first + " in the root package");
            return;
        }
        String target = first;
        String targetSub = second != null && (second.equals("*") || Character.isLowerCase(second.charAt(0))) ? second : null;
        String targetType = second != null && targetSub == null ? second : null;

        if (!ALLOWED.containsKey(target)) {
            problems.add(filePackage + " refers to unknown package " + ROOT + "." + target);
            return;
        }
        if (isRoot) {
            if (target.equals("mixin")) {
                problems.add(filePackage + " refers to " + ROOT + ".mixin");
            } else if (target.equals("integration") && targetSub != null && !targetSub.equals("*")) {
                problems.add(filePackage + " refers to the adapter package " + ROOT + ".integration." + targetSub);
            }
            return;
        }
        if (target.equals(top)) {
            boolean perAdapter = top.equals("integration") || top.equals("mixin");
            if (perAdapter && sub != null && targetSub != null && !targetSub.equals("*") && !sub.equals(targetSub)) {
                problems.add(filePackage + " refers to another adapter's package " + ROOT + "." + target + "." + targetSub);
            }
            return;
        }
        if (!ALLOWED.get(top).contains(target)) {
            problems.add(filePackage + " refers to " + ROOT + "." + target);
            return;
        }
        if (top.equals("mixin") && (sub == null || targetSub == null || !targetSub.equals(sub))) {
            problems.add(filePackage + " may use only its own adapter's integration package");
        } else if (top.equals("integration") && target.equals("ledger") && sub != null) {
            problems.add(filePackage + " is an adapter package; it reaches the ledger only through " + ROOT + ".integration.AdapterHook");
        } else if (top.equals("integration") && target.equals("ledger") && !"ExternalStructureGate".equals(targetType)) {
            problems.add(filePackage + " uses the ledger other than through " + ROOT + ".ledger.ExternalStructureGate");
        }
    }

    /** Java source with comments, string literals and character literals replaced by spaces. */
    static String stripCommentsAndLiterals(String source) {
        StringBuilder out = new StringBuilder(source.length());
        int i = 0;
        int n = source.length();
        while (i < n) {
            char c = source.charAt(i);
            char next = i + 1 < n ? source.charAt(i + 1) : '\0';
            if (c == '/' && next == '/') {
                while (i < n && source.charAt(i) != '\n') {
                    out.append(' ');
                    i++;
                }
            } else if (c == '/' && next == '*') {
                out.append("  ");
                i += 2;
                while (i < n && !(source.charAt(i) == '*' && i + 1 < n && source.charAt(i + 1) == '/')) {
                    out.append(source.charAt(i) == '\n' ? '\n' : ' ');
                    i++;
                }
                if (i < n) {
                    out.append("  ");
                    i += 2;
                }
            } else if (c == '"' || c == '\'') {
                char quote = c;
                out.append(' ');
                i++;
                while (i < n && source.charAt(i) != quote && source.charAt(i) != '\n') {
                    if (source.charAt(i) == '\\' && i + 1 < n) {
                        out.append(' ');
                        i++;
                    }
                    out.append(' ');
                    i++;
                }
                if (i < n) {
                    out.append(' ');
                    i++;
                }
            } else {
                out.append(c);
                i++;
            }
        }
        return out.toString();
    }

    static List<String> rulesFor(String top) {
        Set<String> allowed = ALLOWED.get(top);
        if (allowed == null) {
            return Collections.emptyList();
        }
        List<String> sorted = new ArrayList<>(allowed);
        Collections.sort(sorted);
        return sorted;
    }
}
