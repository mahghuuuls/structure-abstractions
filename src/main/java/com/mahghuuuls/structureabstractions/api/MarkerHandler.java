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
 *
 * <p>A structure built in parts (wider than 16 columns) is completed when its last part is
 * written. A marker whose chunk is loaded then is handed off at once, after the same checks; a
 * marker whose chunk is not loaded is handed off once when that chunk next loads, also after a
 * restart. Its container is checked then: when it already holds content, that marker is not
 * handed off and a warning is logged, while markers handed off before stay handed off.
 *
 * <p>The library has the marker's chunk saved after the call, so a loot table set on its
 * container is kept. A handler that changes the data of a block in another chunk must mark that
 * block entity as changed itself, with {@code markDirty()}.
 *
 * <p>The markers of a structure placed by world generation are often handed off while the game
 * decorates land. A placement request made then under a free key is answered "not ready"; ask in
 * a later tick instead.
 */
@FunctionalInterface
public interface MarkerHandler {
    void onMarker(MarkerContext context);
}
