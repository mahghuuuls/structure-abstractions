package com.mahghuuuls.structureabstractions.generation;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

import javax.annotation.Nullable;

import com.mahghuuuls.structureabstractions.geometry.Box;

/**
 * Developer measurement of how often large and underground spots would pass, for the owner's
 * decisions on sizes, defaults and small cave contacts. For each populated chunk it judges one
 * square area per measured setting, starting at the chunk's population area, from real chunks
 * and previews, and counts passes and reasons with the time taken. It never reserves or writes
 * anything and saves no library record; its previews let vanilla record structure starts, as
 * every preview does. Off unless the developer switch names it.
 */
final class PassRateProbe {

    /** Developer switch: {@code -Dstructureabstractions.dev.measure=true} turns the probe on. */
    static final String PROPERTY = "structureabstractions.dev.measure";

    /** Supplies the summary of a chunk, or why there is none. */
    interface Source {
        TerrainPreview.Result summary(int chunkX, int chunkZ);
    }

    /** One measured setting. */
    static final class Setting {
        final String name;
        final int size;
        final boolean underground;
        final int variation;
        final int minY;
        final int maxY;
        final int height;
        final int shell;
        final int cover;

        private Setting(String name, int size, boolean underground, int variation, int minY, int maxY, int height, int shell, int cover) {
            this.name = name;
            this.size = size;
            this.underground = underground;
            this.variation = variation;
            this.minY = minY;
            this.maxY = maxY;
            this.height = height;
            this.shell = shell;
            this.cover = cover;
        }

        static Setting surface(int size, int variation) {
            return new Setting("surface " + size + " (variation " + variation + ")", size, false, variation, 0, 0, 0, 0, 0);
        }

        static Setting underground(int size, int height, int minY, int maxY, int shell, int cover) {
            return new Setting("underground " + size + "x" + height + " y" + minY + "-" + maxY, size, true, 0, minY, maxY, height, shell, cover);
        }
    }

    /** The settings measured by default: the three sizes at the surface with their default ground variations, and underground in three depth bands. */
    static List<Setting> defaults() {
        List<Setting> s = new ArrayList<>();
        s.add(Setting.surface(16, 2));
        s.add(Setting.surface(32, 4));
        s.add(Setting.surface(64, 6));
        for (int size : new int[]{16, 32, 64}) {
            s.add(Setting.underground(size, 8, 5, 30, 1, 4));
            s.add(Setting.underground(size, 8, 10, 40, 1, 4));
            s.add(Setting.underground(size, 8, 30, 60, 1, 4));
        }
        return s;
    }

    /** Counts for one setting. */
    static final class Tally {
        long candidates;
        long passes;
        final Map<String, Long> reasons = new LinkedHashMap<>();
        /** For underground spots that failed: the smallest contact over the band's heights, by size class. */
        final Map<String, Long> contacts = new LinkedHashMap<>();
        long nanos;
        long worstNanos;

        void add(@Nullable String reason, long took) {
            candidates++;
            if (reason == null) {
                passes++;
            } else {
                reasons.merge(reason, 1L, Long::sum);
            }
            nanos += took;
            worstNanos = Math.max(worstNanos, took);
        }
    }

    private final List<Setting> settings;
    private final Map<String, Tally> tallies = new LinkedHashMap<>();
    /** Reading the summaries of each populated chunk's area once, before the settings are judged. */
    private final Tally reads = new Tally();
    private final int reach;

    PassRateProbe(List<Setting> settings) {
        this.settings = settings;
        int r = 0;
        for (Setting s : settings) {
            tallies.put(s.name, new Tally());
            r = Math.max(r, s.size + 2 * s.shell);
        }
        reach = r;
    }

    static boolean enabled() {
        return Boolean.getBoolean(PROPERTY);
    }

    /** Judges one area per setting for the populated chunk. */
    synchronized void measure(long seed, int chunkX, int chunkZ, Source source) {
        int x0 = Box.populationAreaMin(chunkX);
        int z0 = Box.populationAreaMin(chunkZ);
        Area area = new Area(source);
        // Every summary the settings need is read first and timed apart, so each setting's time is its own check alone.
        long read = System.nanoTime();
        area.prefetch(x0 - 1, z0 - 1, x0 + reach, z0 + reach);
        reads.add(null, System.nanoTime() - read);
        for (Setting s : settings) {
            long start = System.nanoTime();
            String reason = s.underground ? underground(area, s, x0, z0, seed ^ (chunkX * 341873128712L) ^ (chunkZ * 132897987541L))
                    : surface(area, s, x0, z0);
            long took = System.nanoTime() - start;
            Tally t = tallies.get(s.name);
            t.add(reason, took);
            if (s.underground && ("cave".equals(reason) || "liquid".equals(reason))) {
                t.contacts.merge(contactClass(area, s, x0, z0), 1L, Long::sum);
            }
        }
    }

    /** One line per setting: candidates, passes, reasons and time. */
    synchronized List<String> report() {
        List<String> lines = new ArrayList<>();
        lines.add(String.format("area reads (summaries and previews of each populated chunk's area, before the settings): %d, %.1f ms total,"
                + " %.3f ms mean, %.3f ms worst", reads.candidates, reads.nanos / 1e6, reads.candidates == 0 ? 0 : reads.nanos / 1e6 / reads.candidates,
                reads.worstNanos / 1e6));
        for (Map.Entry<String, Tally> e : tallies.entrySet()) {
            Tally t = e.getValue();
            double rate = t.candidates == 0 ? 0 : 100.0 * t.passes / t.candidates;
            lines.add(String.format("%s: %d of %d passed (%.1f%%); reasons %s; time %.1f ms total, %.3f ms mean, %.3f ms worst%s",
                    e.getKey(), t.passes, t.candidates, rate, t.reasons, t.nanos / 1e6, t.candidates == 0 ? 0 : t.nanos / 1e6 / t.candidates,
                    t.worstNanos / 1e6, t.contacts.isEmpty() ? "" : "; smallest contact of the failed spots " + t.contacts));
        }
        return lines;
    }

    private List<Tally> allTallies() {
        List<Tally> all = new ArrayList<>(tallies.values());
        all.add(reads);
        return all;
    }

    synchronized Tally tally(String setting) {
        return tallies.get(setting);
    }

    synchronized void reset() {
        for (Tally t : allTallies()) {
            t.candidates = 0;
            t.passes = 0;
            t.reasons.clear();
            t.contacts.clear();
            t.nanos = 0;
            t.worstNanos = 0;
        }
    }

    /** The summaries of the chunks one judgement reads, asked for once each. */
    static final class Area {
        private final Source source;
        private final Map<Long, TerrainPreview.Result> chunks = new LinkedHashMap<>();

        Area(Source source) {
            this.source = source;
        }

        TerrainPreview.Result chunk(int x, int z) {
            int cx = x >> 4;
            int cz = z >> 4;
            return chunks.computeIfAbsent(((long) cx << 32) ^ (cz & 0xffffffffL), k -> source.summary(cx, cz));
        }

        /** Reads every chunk under the block box once. */
        void prefetch(int lowX, int lowZ, int highX, int highZ) {
            for (int x = lowX >> 4; x <= highX >> 4; x++) {
                for (int z = lowZ >> 4; z <= highZ >> 4; z++) {
                    chunk(x << 4, z << 4);
                }
            }
        }

        /** The reason of the first chunk under the block box without a summary, or null when all have one. */
        @Nullable
        String missing(int lowX, int lowZ, int highX, int highZ) {
            for (int x = lowX >> 4; x <= highX >> 4; x++) {
                for (int z = lowZ >> 4; z <= highZ >> 4; z++) {
                    TerrainPreview.Result r = chunk(x << 4, z << 4);
                    if (r.summary == null) {
                        return r.kind.reason;
                    }
                }
            }
            return null;
        }
    }

    /** Null when the square passes the surface checks; otherwise the reason. */
    static String surface(Area area, Setting s, int x0, int z0) {
        String missing = area.missing(x0, z0, x0 + s.size - 1, z0 + s.size - 1);
        if (missing != null) {
            return missing;
        }
        int min = Integer.MAX_VALUE;
        int max = Integer.MIN_VALUE;
        for (int x = x0; x < x0 + s.size; x++) {
            for (int z = z0; z < z0 + s.size; z++) {
                TerrainPreview.Result r = area.chunk(x, z);
                if (r.summary == null) {
                    return r.kind.reason;
                }
                int h = r.summary.groundHeight(x & 15, z & 15, false);
                if (h == Terrain.LIQUID) {
                    return "liquid";
                }
                min = Math.min(min, h);
                max = Math.max(max, h);
            }
        }
        return max - min > s.variation ? "terrain" : null;
    }

    /**
     * Null when some height of the band, tried from a seeded start, has its box, shell and cover
     * all holding; otherwise the reason found at the seeded start height.
     */
    static String underground(Area area, Setting s, int x0, int z0, long seed) {
        String missing = area.missing(x0 - s.shell, z0 - s.shell, x0 + s.size - 1 + s.shell, z0 + s.size - 1 + s.shell);
        if (missing != null) {
            return missing;
        }
        // The shell below the structure stays at height 5 or above.
        int low = Math.max(s.minY, 5 + s.shell);
        int top = s.maxY - s.height + 1;
        if (top < low) {
            return "invalid";
        }
        int span = top - low + 1;
        int start = low + new Random(seed).nextInt(span);
        String first = null;
        for (int i = 0; i < span; i++) {
            int y = low + (start - low + i) % span;
            String reason = undergroundAt(area, s, x0, y, z0);
            if (reason == null) {
                return null;
            }
            if (first == null) {
                first = reason;
            }
        }
        return first;
    }

    /**
     * For a failed underground spot: over every height of the band, the one with the fewest open
     * blocks inside the structure space, then the fewest in its shell and cover, as a size class.
     * Measurement only, for the owner's decision on sealing small contacts.
     */
    static String contactClass(Area area, Setting s, int x0, int z0) {
        int top = s.maxY - s.height + 1;
        int bestInside = Integer.MAX_VALUE;
        int bestAround = Integer.MAX_VALUE;
        boolean bestLiquid = false;
        for (int y = Math.max(s.minY, 5 + s.shell); y <= top; y++) {
            int inside = 0;
            int around = 0;
            boolean liquid = false;
            for (int x = x0 - s.shell; x <= x0 + s.size - 1 + s.shell; x++) {
                for (int z = z0 - s.shell; z <= z0 + s.size - 1 + s.shell; z++) {
                    TerrainPreview.Result r = area.chunk(x, z);
                    if (r.summary == null) {
                        return "unknown";
                    }
                    for (int yy = y - s.shell; yy <= y + s.height - 1 + s.cover; yy++) {
                        if (r.summary.holds(x & 15, yy, z & 15)) {
                            continue;
                        }
                        ChunkSummary.Kind k = r.summary.kind(x & 15, yy, z & 15);
                        liquid |= k == ChunkSummary.Kind.WATER || k == ChunkSummary.Kind.LAVA;
                        boolean in = x >= x0 && x < x0 + s.size && z >= z0 && z < z0 + s.size && yy >= y && yy < y + s.height;
                        if (in) {
                            inside++;
                        } else {
                            around++;
                        }
                    }
                }
            }
            if (inside < bestInside || (inside == bestInside && around < bestAround)) {
                bestInside = inside;
                bestAround = around;
                bestLiquid = liquid;
            }
        }
        if (bestInside == Integer.MAX_VALUE) {
            return "invalid";
        }
        String size = bestInside > 0 ? (bestInside <= 20 ? "inside 1-20" : bestInside <= 200 ? "inside 21-200" : "inside over 200")
                : (bestAround <= 20 ? "shell 1-20" : bestAround <= 200 ? "shell 21-200" : "shell over 200");
        return bestLiquid ? size + " with liquid" : size;
    }

    private static String undergroundAt(Area area, Setting s, int x0, int y0, int z0) {
        int lowX = x0 - s.shell;
        int highX = x0 + s.size - 1 + s.shell;
        int lowZ = z0 - s.shell;
        int highZ = z0 + s.size - 1 + s.shell;
        int lowY = y0 - s.shell;
        int highY = y0 + s.height - 1 + s.cover;
        if (lowY < 5) {
            return "invalid";
        }
        for (int x = lowX; x <= highX; x++) {
            for (int z = lowZ; z <= highZ; z++) {
                TerrainPreview.Result r = area.chunk(x, z);
                if (r.summary == null) {
                    return r.kind.reason;
                }
                for (int y = lowY; y <= highY; y++) {
                    if (!r.summary.holds(x & 15, y, z & 15)) {
                        ChunkSummary.Kind k = r.summary.kind(x & 15, y, z & 15);
                        return k == ChunkSummary.Kind.WATER || k == ChunkSummary.Kind.LAVA ? "liquid" : "cave";
                    }
                }
            }
        }
        return null;
    }
}
