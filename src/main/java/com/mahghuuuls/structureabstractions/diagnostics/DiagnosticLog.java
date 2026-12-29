package com.mahghuuuls.structureabstractions.diagnostics;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import javax.annotation.Nullable;

import com.mahghuuuls.structureabstractions.api.PlacementAnswer;
import com.mahghuuuls.structureabstractions.api.RejectionReason;

import net.minecraft.util.ResourceLocation;

/**
 * The library's one logging policy. Everything the library logs goes through here:
 * <ul>
 * <li>INFO at startup: the structure types loaded and other startup facts;</li>
 * <li>WARN for significant failures: disabled structure types, invalid config values, suspended
 * placements ("Generation failure: ... is suspended"), saved placements of a structure type that
 * is not registered (once per type per server run), and later clash reports and adapter
 * failures;</li>
 * <li>ERROR for a refused structure registration (a consuming mod's mistake), unreadable
 * placement records, and unexpected failures, including a marker handler that throws, the last
 * two once per structure type per server run;</li>
 * <li>INFO when a build stops at a developer pause point or is recovered after a restart (tests
 * only);</li>
 * <li>INFO for each line of a reply to an operator's command, so a session can be read back from
 * the log; nothing is logged unless an operator asked;</li>
 * <li>INFO for each placement another mod requests, with its answer, and ERROR when one meets an
 * unexpected error; WARN when the request file cannot be written at a save;</li>
 * <li>one line per candidate and per marker handoff only while detailed logging is on; with it
 * off, no line per candidate, per chunk or per placement.</li>
 * </ul>
 */
public final class DiagnosticLog {

    /** Where the lines go: the mod's logger in the game, a list in tests. */
    public interface Sink {
        void info(String message);

        void warn(String message);

        /** A warning with the error that caused it, so the log keeps its stack trace. */
        default void warn(String message, Throwable cause) {
            warn(message + ": " + cause);
        }

        void error(String message, Throwable cause);
    }

    /** Most placements one line names. */
    private static final int MOST_NAMED = 10;

    private final Sink sink;
    private final Set<ResourceLocation> reportedFailures = new HashSet<>();
    private final Set<ResourceLocation> reportedMarkerFailures = new HashSet<>();
    private final Set<String> reportedCreatureFailures = new HashSet<>();
    private boolean detailed;

    public DiagnosticLog(Sink sink, boolean detailed) {
        this.sink = sink;
        this.detailed = detailed;
    }

    /** Forgets which failures were already logged, so a new server run reports them again. */
    public void reset() {
        reportedFailures.clear();
        reportedMarkerFailures.clear();
        reportedCreatureFailures.clear();
    }

    public boolean detailed() {
        return detailed;
    }

    /** Turns per-candidate lines on or off until the next change or restart. */
    public void setDetailed(boolean on) {
        detailed = on;
    }

    public void startup(String message) {
        sink.info(message);
    }

    /** A significant failure an operator must see. */
    public void failure(String message) {
        sink.warn(message);
    }

    /** A build stopped at a developer pause point. */
    public void buildPaused(long placementId, ResourceLocation type, String step) {
        sink.info("Placement #" + placementId + " of " + type + " paused " + step + " (developer pause points); resume it with"
                + " /structureabstractions debug resume " + placementId);
    }

    /**
     * An unfinished placement whose build passed its check, after a restart or an operator's retry,
     * and waits at its step again (pause points only).
     */
    public void buildChecked(long placementId, ResourceLocation type, String step) {
        sink.info("Placement #" + placementId + " of " + type + " passed its check and is paused " + step
                + " again (developer pause points); resume it with /structureabstractions debug resume " + placementId);
    }

    /** Saved placements of a structure type or template that is not registered or is disabled now; their records are kept. */
    public void missingDefinition(ResourceLocation type, int placements, int dimension) {
        sink.warn("Structure type " + type + ", or the template of some of its placements, is not registered or is disabled, so " + placements
                + " placement record(s) in dimension " + dimension + " are kept as they are; unfinished ones are suspended with reason"
                + " missing definition");
    }

    /** Requested placements that nothing in the save shows finished, said each time their dimension loads until an operator resolves them. */
    public void unresolvedRequests(int dimension, List<String> placements) {
        int named = Math.min(placements.size(), MOST_NAMED);
        sink.warn(placements.size() + " requested placement(s) in dimension " + dimension + " are unresolved: their builds started, and nothing in"
                + " the save shows that they finished, as after a crash or a forced stop. They keep their space and are not built again: "
                + String.join(", ", placements.subList(0, named)) + (named < placements.size() ? " and " + (placements.size() - named) + " more" : "")
                + ". /structureabstractions suspended lists them.");
    }

    /** A placement that failed a check before or after its blocks were written; its markers never run. */
    public void placementSuspended(long placementId, ResourceLocation type, int anchorX, int anchorY, int anchorZ, String reason, String detail) {
        sink.warn("Generation failure: placement #" + placementId + " of " + type + " at anchor " + anchorX + " " + anchorY + " " + anchorZ
                + " is suspended (" + reason + "): " + detail + ". Its markers stay inactive.");
    }

    /**
     * A completed placement whose placed blocks were changed by later world generation, after the
     * natural-change filter. Always a WARN. Names no other mod and promises no prevention.
     */
    public void clashReported(long placementId, ResourceLocation type, int anchorX, int anchorY, int anchorZ, int changedColumns, int columns,
                              int firstX, int firstZ) {
        sink.warn("Structure placement #" + placementId + " of " + type + " at anchor " + anchorX + " " + anchorY + " " + anchorZ
                + " was changed by later world generation: " + changedColumns + " of its " + columns + " columns no longer hold what the"
                + " library built (first at " + firstX + " " + firstZ + "). The library cannot tell which generator did it.");
    }

    /** A clash check that found only natural changes or changes of a block's state; detailed logging only. */
    public void clashNaturalOnly(long placementId, ResourceLocation type, int columns) {
        if (detailed) {
            sink.info("clash check of placement #" + placementId + " of " + type + ": " + columns + " column(s) changed only naturally"
                    + " (falling blocks, fluids, leaves, snow, plants or soil) or in a block's state; not a clash");
        }
    }

    /** A clash watch that ended without a counted change; detailed logging only. */
    public void clashWatchEnded(long placementId, ResourceLocation type, String why) {
        if (detailed) {
            sink.info("clash watch of placement #" + placementId + " of " + type + " ended clean: " + why);
        }
    }

    /** A creature that a place let arrive; logged with detailed logging only. */
    public void creatureArrived(long placementId, ResourceLocation type, String place, ResourceLocation creature, boolean whole, double x, double y, double z) {
        if (detailed) {
            sink.info("place " + place + " of placement #" + placementId + " of " + type + " let " + creature + " arrive at "
                    + String.format(java.util.Locale.ROOT, "%.1f %.1f %.1f", x, y, z) + (whole ? "" : ", without a rider that the game or another mod refused"));
        }
    }

    /** A second creature with the id of a loaded one, taken out again; logged with detailed logging only. */
    public void creatureCameTwice(long placementId, String place, String creature, double x, double y, double z) {
        if (detailed) {
            sink.info("place " + place + " of placement #" + placementId + ": a second " + creature + " with the same id was taken out at "
                    + String.format(java.util.Locale.ROOT, "%.1f %.1f %.1f", x, y, z) + ", as a crash or the game's own saving can leave one");
        }
    }

    /**
     * A creature whose making or joining failed. Logged once per structure type and place in a server run.
     *
     * @param there whether it is in the world all the same
     */
    public void creatureFailed(long placementId, ResourceLocation type, String place, ResourceLocation creature, boolean there, Throwable cause) {
        if (reportedCreatureFailures.add(type + " " + place)) {
            sink.warn("Creature " + creature + " of place " + place + " of placement #" + placementId + " of " + type + " failed, "
                    + (there ? "but it is in the world and counts as arrived" : "and the place tries again later") + "; later failures of this place are not logged", cause);
        }
    }

    /** A marker handed to its handler; logged with detailed logging only. */
    public void markerHandedOff(long placementId, ResourceLocation type, String marker, int x, int y, int z) {
        if (detailed) {
            sink.info("placement #" + placementId + " of " + type + " handed marker " + marker + " at " + x + " " + y + " " + z + " to its handler");
        }
    }

    /**
     * A marker handler that threw; the marker counts as handed off and is not called again for that
     * placement. Logged once per structure type per server run.
     */
    public void markerFailed(long placementId, ResourceLocation type, String marker, Throwable cause) {
        if (reportedMarkerFailures.add(type)) {
            sink.error("The handler of marker " + marker + " of placement #" + placementId + " of " + type + " failed; it is not called"
                    + " again for that placement, and later handler failures of this type are not logged", cause);
        }
    }

    /** A structure registration the library refused, such as a duplicate or late registration. */
    public void refusedRegistration(String message) {
        sink.error(message, null);
    }

    public void unreadableRecords(int dimension, String reason) {
        sink.error("Structure placement is off in dimension " + dimension + " because its saved placement data cannot be read: " + reason, null);
    }

    /** An adapter's state at startup: active, or off with the reason (REQ-060). */
    public void adapterStatus(String message) {
        sink.info(message);
    }

    /** An adapter's startup line that needs attention: an untested build, or a hook that did not attach. */
    public void adapterWarning(String message) {
        sink.warn(message);
    }

    /** An adapter turned off after an error in its hook; logged once per adapter per start, with the stack trace. */
    public void adapterFailure(String message, Throwable cause) {
        sink.warn(message + ": " + cause, cause);
    }

    /** An adapter's decision for one external structure; logged only while detailed logging is on. */
    public void externalDecision(String adapter, String key, String decision) {
        if (detailed) {
            sink.info("external structure " + adapter + " " + key + ": " + decision);
        }
    }

    /** An unexpected failure of one structure type during generation, logged once per type per server run. */
    public void generationFailure(ResourceLocation type, Throwable e) {
        if (reportedFailures.add(type)) {
            sink.error("Structure type " + type + " failed during generation; later failures of this type are not logged", e);
        }
    }

    /** A mod's placement request and its answer, one line each; "not ready" with detailed logging only, as a mod may ask often while land generates. */
    public void request(String key, String type, int dimension, int anchorX, int anchorZ, String rotation, PlacementAnswer answer) {
        if (detailed || answer.status() != PlacementAnswer.Status.NOT_READY) {
            sink.info("Placement request " + key + " for " + type + " in dimension " + dimension + " at anchor " + anchorX + " " + anchorZ + " rotation "
                    + rotation + ": " + answer + (answer.requiredChunks() == null ? "" : "; it needs " + answer.requiredChunks()));
        }
    }

    /** An unexpected error while a placement request was checked or built, such as another mod's block that throws. */
    public void requestFailed(String key, ResourceLocation type, String result, Throwable cause) {
        sink.error("Placement request " + key + " for " + type + " met an error: " + result, cause);
    }

    /** One line of a reply to an operator's command. */
    public void commandReply(String command, String line) {
        sink.info("[/" + command + "] " + line);
    }

    /**
     * The chunk generator could not make a scratch chunk for the terrain preview; the candidates
     * that need it are rejected for terrain. Logged only while detailed logging is on, with the
     * error; the statistics count every failure.
     */
    public void previewFailure(int chunkX, int chunkZ, Throwable cause) {
        if (detailed) {
            sink.warn("terrain preview of chunk " + chunkX + " " + chunkZ + " failed: " + cause, cause);
        }
    }

    /** One part of a placement written inside its population area; detailed logging only. */
    public void partWritten(long placementId, ResourceLocation type, int chunkX, int chunkZ, int minX, int minZ, int maxX, int maxZ, int built,
                            int parts) {
        if (detailed) {
            sink.info("Placement #" + placementId + " of " + type + " part " + chunkX + " " + chunkZ + " written in the population area x " + minX
                    + " to " + maxX + ", z " + minZ + " to " + maxZ + " (" + built + " of " + parts + " parts built)");
        }
    }

    /**
     * What taking away the cut trees of one build or part did. A search stopped at its bound is
     * always logged, as some cut tree parts may be left; otherwise detailed logging only, and
     * only when something was cut.
     */
    public void treesCut(long placementId, ResourceLocation type, int wood, int leaves, int marked, int attached, int standing, int atEdge, boolean stopped) {
        String counts = wood + " log or huge mushroom block(s) and " + leaves + " leaf block(s) removed, " + marked
                + " leaf block(s) that only a block past the columns may hold given the game's decay check, " + attached
                + " snow layer(s), cocoa pod(s) or vine(s) that hung on them taken away or trimmed, " + standing
                + " group(s) standing on ground kept, " + atEdge + " removed group(s) reaching past the columns written";
        if (stopped) {
            sink.warn("Placement #" + placementId + " of " + type + ": the search for cut trees stopped at its bound, so some cut tree parts "
                    + "above it may be left; " + counts);
        } else if (detailed && (wood > 0 || leaves > 0 || marked > 0 || attached > 0 || standing > 0)) {
            sink.info("Placement #" + placementId + " of " + type + " cut trees: " + counts);
        }
    }

    /** A suspended placement built in parts that passed an operator's retry check; its parts are written next. */
    public void partsRetried(long placementId, ResourceLocation type, int written, int waiting) {
        sink.info("Placement #" + placementId + " of " + type + " passed its retry check: " + written + " part(s) to write now, "
                + waiting + " part(s) to write as their chunks populate");
    }

    /** A change in the reserved space of a part not yet written, recorded for the part's check; detailed logging only. */
    public void partChange(long placementId, ResourceLocation type, int chunkX, int chunkZ, String change) {
        if (detailed) {
            sink.info("Placement #" + placementId + " of " + type + " part " + chunkX + " " + chunkZ + ": " + change
                    + "; the part is checked before it is written");
        }
    }

    /** A marker of a completed placement that waits for its chunk to load; detailed logging only. */
    public void markerQueued(long placementId, ResourceLocation type, String marker, int chunkX, int chunkZ) {
        if (detailed) {
            sink.info("Placement #" + placementId + " of " + type + " is complete; marker " + marker + " waits for chunk " + chunkX + " " + chunkZ
                    + " to load");
        }
    }

    /** A queued marker whose container held content when its chunk loaded; it is not handed off. */
    public void markerNotHandedOff(long placementId, ResourceLocation type, String marker, String why) {
        sink.warn("Generation failure: marker " + marker + " of placement #" + placementId + " of " + type + " was not handed off: " + why);
    }

    /** A chest that gets no loot because it had something before the structure was complete that its template does not have. */
    public void chestKept(long placementId, ResourceLocation type, String where) {
        sink.warn("The chest at " + where + " of placement #" + placementId + " of " + type + " keeps what is in it and gets no loot: before the structure was complete, something came"
                + " into it that its template does not have, from a player, a hopper or the template's own loot table");
    }

    /** Chests that waited for their land and get no loot, because their type has none for them now or their template changed. */
    public void chestsWithoutLoot(long placementId, ResourceLocation type, int chests) {
        sink.info(chests + " chest(s) of placement #" + placementId + " of " + type + " keep what is in them and get no loot: when their land loaded, the structure type had no loot for them"
                + " in this world, or its template was not the one the structure was planned with");
    }

    public void chestFilled(long placementId, ResourceLocation type, String where, ResourceLocation table) {
        if (detailed) {
            sink.info("Placement #" + placementId + " of " + type + ": the chest at " + where + " has the loot table " + table);
        }
    }

    public void chestFailed(long placementId, ResourceLocation type, String where, Throwable cause) {
        sink.error("Generation failure: the chest at " + where + " of placement #" + placementId + " of " + type + " could not get its loot", cause);
    }

    /** A candidate refused by a rule; logged only while detailed logging is on. */
    public void candidateRejected(int chunkX, int chunkZ, ResourceLocation type, @Nullable ResourceLocation template, @Nullable String rotation,
                                  int anchorX, int anchorZ, RejectionReason reason) {
        candidateRejected(chunkX, chunkZ, type, template, rotation, anchorX, anchorZ, reason, null);
    }

    /** A candidate refused, with what it met when the rule says (a vanilla piece, for example); detailed logging only. */
    public void candidateRejected(int chunkX, int chunkZ, ResourceLocation type, @Nullable ResourceLocation template, @Nullable String rotation,
                                  int anchorX, int anchorZ, RejectionReason reason, @Nullable String detail) {
        if (detailed) {
            sink.info(candidate(chunkX, chunkZ, type, template, rotation, anchorX, anchorZ) + " rejected: " + reason.displayName()
                    + (detail == null ? "" : " (" + detail + ")"));
        }
    }

    /** A candidate approved; logged only while detailed logging is on. */
    public void candidateApproved(int chunkX, int chunkZ, ResourceLocation type, ResourceLocation template, String rotation,
                                  int anchorX, int anchorZ, long placementId) {
        if (detailed) {
            sink.info(candidate(chunkX, chunkZ, type, template, rotation, anchorX, anchorZ) + " approved: placement #" + placementId);
        }
    }

    /**
     * The start of a candidate line: its chunk and type, then the choices that do not depend on
     * terrain (template, rotation, anchor columns), or "choices not drawn" when none were.
     */
    private static String candidate(int chunkX, int chunkZ, ResourceLocation type, @Nullable ResourceLocation template, @Nullable String rotation,
                                    int anchorX, int anchorZ) {
        String head = "candidate chunk " + chunkX + "," + chunkZ + " type " + type;
        return template == null ? head + " choices not drawn"
                : head + " template " + template + " rotation " + rotation + " anchor " + anchorX + "," + anchorZ;
    }
}
