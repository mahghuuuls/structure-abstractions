package com.mahghuuuls.structureabstractions.meter;

/**
 * Which code a chunk load is charged to, read from the call stack: the library's (any class of the
 * library's packages but this meter's and the pilot's), or else the pilot's. Code a Mixin merges into
 * another mod's class carries that class's name, so it counts only through the library class it calls.
 */
final class StackCheck {

    static final String LIBRARY = "com.mahghuuuls.structureabstractions.";

    private StackCheck() {
    }

    /** The index of the first library frame from the top of the stack, or -1. */
    static int libraryFrame(StackTraceElement[] stack) {
        for (int i = 0; i < stack.length; i++) {
            String type = stack[i].getClassName();
            if (type.startsWith(LIBRARY) && !type.startsWith(LIBRARY + "meter.") && !type.startsWith(LIBRARY + "pilot.")) {
                return i;
            }
        }
        return -1;
    }

    /** Whether a pilot frame is on the stack. */
    static boolean pilotFrame(StackTraceElement[] stack) {
        for (StackTraceElement frame : stack) {
            if (frame.getClassName().startsWith(LIBRARY + "pilot.")) {
                return true;
            }
        }
        return false;
    }

    /** The nearest-rank percentile of sorted values. */
    static long rank(long[] sorted, int percent) {
        int index = (int) Math.ceil(percent / 100.0 * sorted.length) - 1;
        return sorted[Math.max(0, index)];
    }
}
