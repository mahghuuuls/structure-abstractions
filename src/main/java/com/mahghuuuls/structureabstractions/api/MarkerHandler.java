package com.mahghuuuls.structureabstractions.api;

/**
 * Initializes the content at one named marker of a placed structure, such as filling a chest.
 * The library calls it once per marker of each completed placement, after every block of the
 * placement is built and its entrances are checked, and does not call it again when the area
 * reloads or the server stops and starts normally; the handler keeps no state of its own for
 * that. After a crash or a forced stop the library cannot promise this: a call may be repeated
 * or missed.
 *
 * <p>A placement whose entrance is blocked, or whose container at a marker already holds items
 * or a loot table before this call, is suspended instead, and none of its markers is handed
 * off; a template whose container at a marker holds content is refused when it loads. A handler
 * that throws counts as called: it is not called again for that placement. The first such failure
 * of a structure type in a server run is logged with its stack trace; later ones are not.
 */
@FunctionalInterface
public interface MarkerHandler {
    void onMarker(MarkerContext context);
}
