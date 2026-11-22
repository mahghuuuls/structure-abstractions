package com.mahghuuuls.structureabstractions.api;

/**
 * Initializes the content at one named marker of a placed structure, such as filling a chest.
 * The library calls it once per marker of each completed placement, after every block of the
 * placement is built and its entrances are checked, and does not call it again when the area
 * reloads or the server stops and starts normally. After a crash or a forced stop the library
 * cannot promise this: a call may be repeated or missed.
 */
@FunctionalInterface
public interface MarkerHandler {
    void onMarker(MarkerContext context);
}
