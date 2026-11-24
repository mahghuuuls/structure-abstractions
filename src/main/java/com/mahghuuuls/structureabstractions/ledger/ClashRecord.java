package com.mahghuuuls.structureabstractions.ledger;

import java.util.Arrays;

/**
 * What the clash monitor keeps about one completed placement. While it is watched: the columns
 * the build wrote, a hash of each, and the cells left out because they already differed from what
 * the build placed when the placement completed. Once the watch ends, only the outcome: clean, or
 * changed with how many columns and the first of them; the hashes are dropped, so saved data stays
 * small. Saved with the placement. Immutable.
 */
public final class ClashRecord {

    /** The state of a placement's clash watch. */
    public enum State {
        /** Still checked after later generation. */
        WATCHING,
        /** The watch ended without a counted change. */
        CLEAN,
        /** A counted change was found and reported; the watch ended. */
        CHANGED
    }

    private static final int[] NONE = new int[0];

    private final State state;
    private final int[] columns;
    private final int[] hashes;
    private final int[] excluded;
    private final int totalColumns;
    private final int changedColumns;
    private final int firstX;
    private final int firstZ;

    /**
     * @param columns  the watched columns as x, z pairs; empty once the watch ended
     * @param hashes   one hash per watched column, in the same order
     * @param excluded cells left out of the hashes, as x, y, z triples
     * @throws IllegalArgumentException when a watch has no column, a column has no hash, or a cell is incomplete
     */
    public ClashRecord(State state, int[] columns, int[] hashes, int[] excluded, int totalColumns, int changedColumns, int firstX, int firstZ) {
        if (columns.length != hashes.length * 2 || excluded.length % 3 != 0) {
            throw new IllegalArgumentException("a clash record needs one hash per column and whole cells");
        }
        if (state == State.WATCHING && hashes.length == 0) {
            throw new IllegalArgumentException("a clash watch needs at least one column");
        }
        this.state = state;
        this.columns = columns.clone();
        this.hashes = hashes.clone();
        this.excluded = excluded.clone();
        this.totalColumns = totalColumns;
        this.changedColumns = changedColumns;
        this.firstX = firstX;
        this.firstZ = firstZ;
    }

    /** A new watch over these columns and hashes, with the cells left out. */
    public static ClashRecord watching(int[] columns, int[] hashes, int[] excluded) {
        return new ClashRecord(State.WATCHING, columns, hashes, excluded, hashes.length, 0, 0, 0);
    }

    /** The watch ended clean: only the number of columns is kept. */
    public ClashRecord clean() {
        return new ClashRecord(State.CLEAN, NONE, NONE, NONE, totalColumns, 0, 0, 0);
    }

    /** The watch ended with a reported change: the count and the first changed column are kept. */
    public ClashRecord changed(int changedColumns, int firstX, int firstZ) {
        return new ClashRecord(State.CHANGED, NONE, NONE, NONE, totalColumns, changedColumns, firstX, firstZ);
    }

    public State state() {
        return state;
    }

    /** How many columns are watched now; none once the watch ended. */
    public int columnCount() {
        return hashes.length;
    }

    /** How many columns the watch started with: the columns the build wrote, less any whose every cell was left out. */
    public int totalColumns() {
        return totalColumns;
    }

    public int columnX(int i) {
        return columns[2 * i];
    }

    public int columnZ(int i) {
        return columns[2 * i + 1];
    }

    public int hash(int i) {
        return hashes[i];
    }

    /** How many cells were left out of the hashes. */
    public int excludedCount() {
        return excluded.length / 3;
    }

    /** One left-out cell's coordinate: {@code c} 0 for x, 1 for y, 2 for z. */
    public int excluded(int i, int c) {
        return excluded[3 * i + c];
    }

    int[] columns() {
        return columns.clone();
    }

    int[] hashes() {
        return hashes.clone();
    }

    int[] excluded() {
        return excluded.clone();
    }

    public int changedColumns() {
        return changedColumns;
    }

    public int firstX() {
        return firstX;
    }

    public int firstZ() {
        return firstZ;
    }

    @Override
    public boolean equals(Object o) {
        if (!(o instanceof ClashRecord)) {
            return false;
        }
        ClashRecord r = (ClashRecord) o;
        return state == r.state && Arrays.equals(columns, r.columns) && Arrays.equals(hashes, r.hashes) && Arrays.equals(excluded, r.excluded)
                && totalColumns == r.totalColumns && changedColumns == r.changedColumns && firstX == r.firstX && firstZ == r.firstZ;
    }

    @Override
    public int hashCode() {
        return 31 * (31 * state.hashCode() + Arrays.hashCode(columns)) + Arrays.hashCode(hashes);
    }
}
