package com.mahghuuuls.structureabstractions.definition;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Consumer;

import javax.annotation.Nullable;

import com.mahghuuuls.structureabstractions.api.CreatureEntry;
import com.mahghuuuls.structureabstractions.api.CreatureSet;
import com.mahghuuuls.structureabstractions.api.PieceFile;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.ResourceLocation;

/**
 * What arrives at the creature places of one structure type, checked against the game: the one
 * answer to "which creatures belong to this place". Immutable.
 */
public final class CreatureContents {

    private static final int HIGHEST_WEIGHT = 1_000_000;
    private static final int FARTHEST = 128;
    private static final int WIDEST_SPREAD = 16;
    /** In seconds, more than eleven days; counted in ticks it still fits an int. */
    private static final int LONGEST_WAIT = 1_000_000;

    /** One kind of creature of a group, ready to be made. */
    public static final class Creature {
        private final CreatureEntry entry;
        private final CreatureBody body;
        private final boolean missing;

        private Creature(CreatureEntry entry, CreatureBody body, boolean missing) {
            this.entry = entry;
            this.body = body;
            this.missing = missing;
        }

        /** What its author wrote. */
        public CreatureEntry entry() {
            return entry;
        }

        /** What arrives, with its riders. */
        public CreatureBody body() {
            return body;
        }

        /** How many living creatures one of it is, with its riders. */
        private long bodies() {
            return body.kinds().size();
        }

        /** Whether it is optional and it or a rider of it is not registered, so that it never arrives. */
        public boolean missing() {
            return missing;
        }
    }

    /** One group of a place. A missing creature keeps its position, so the positions do not depend on the mods that are there. */
    public static final class Group {
        private final int weight;
        private final List<Creature> creatures;

        private Group(int weight, List<Creature> creatures) {
            this.weight = weight;
            this.creatures = Collections.unmodifiableList(creatures);
        }

        public int weight() {
            return weight;
        }

        public List<Creature> creatures() {
            return creatures;
        }

        /** Whether some creature of it can arrive; else it is never chosen. */
        public boolean usable() {
            return creatures.stream().anyMatch(c -> !c.missing);
        }
    }

    /** The contents of one place. */
    public static final class Place {
        private final CreatureSet set;
        private final List<Group> groups;

        private Place(CreatureSet set, List<Group> groups) {
            this.set = set;
            this.groups = Collections.unmodifiableList(groups);
        }

        /** What its author wrote. */
        public CreatureSet set() {
            return set;
        }

        /** All groups in the order of the author, also those that are not usable here. */
        public List<Group> groups() {
            return groups;
        }

        /** How many creatures of it can live at the same time, riders included; for a place where they return each counts as the one with the most riders. */
        long mostLiving() {
            if (!set.returns()) {
                return groups.stream().mapToLong(g -> g.creatures.stream().filter(c -> !c.missing).mapToLong(c -> c.entry.most() * c.bodies()).sum()).max().orElse(0);
            }
            long most = groups.stream().flatMap(g -> g.creatures.stream()).filter(c -> !c.missing).mapToLong(Creature::bodies).max().orElse(0);
            return most * Math.min(set.mostAlive(), set.total());
        }
    }

    static final CreatureContents NONE = new CreatureContents(Collections.<PieceFile, Map<String, Place>>emptyMap());

    /** By the file of a template and the name its author gave the place. */
    private final Map<PieceFile, Map<String, Place>> places;

    private CreatureContents(Map<PieceFile, Map<String, Place>> places) {
        this.places = places;
    }

    /** Finds the contents of the places of a type while its files load, one file after the other. */
    static final class Loading {
        private final DefinitionEnvironment env;
        private final Collection<String> reasons;
        private final Consumer<String> warn;
        private final Consumer<String> info;
        private final Set<PieceFile> seen = new HashSet<>();
        /** What the code of the mod gives, by place. */
        private final Map<String, CreatureSet> code;
        private final Set<String> unused;
        private final Map<PieceFile, Map<String, Place>> all = new HashMap<>();

        /**
         * @param code    the sets that the code of the mod gives, by the name of the place
         * @param reasons gets what makes the type unusable
         * @param warn    gets a line for each creature whose data has something that is ignored
         * @param info    gets a line for each optional creature that is not there
         */
        Loading(DefinitionEnvironment env, Map<String, CreatureSet> code, Collection<String> reasons, Consumer<String> warn, Consumer<String> info) {
            this.env = env;
            this.code = code;
            unused = new LinkedHashSet<>(code.keySet());
            this.reasons = reasons;
            this.warn = warn;
            this.info = info;
        }

        /** The places of one of the type's templates or pieces. A file that the type lists again is looked at once. */
        void add(PieceFile file, Template template) {
            if (!seen.add(file)) {
                return;
            }
            Map<String, Place> found = new HashMap<>();
            for (CreaturePlace p : template.declarations().creatures()) {
                String what = "template " + file + " creature place " + p.name();
                unused.remove(p.name());
                CreatureSet given = code.get(p.name());
                if (given == null && code.containsKey(p.name())) {
                    reasons.add(what + " gets null instead of creatures from the code of the mod");
                    continue;
                }
                if ((p.declared() == null) == (given == null)) {
                    reasons.add(what + (given == null ? " has no creatures: its file names only the place, and no code gives them"
                            : " gets its creatures twice, from its file and from the code of the mod"));
                    continue;
                }
                Place place = check(what, given == null ? p.declared() : given, env, reasons, warn, info);
                if (place != null) {
                    found.put(p.name(), place);
                }
            }
            if (!found.isEmpty()) {
                all.put(file, found);
            }
        }

        /** Tells of creatures from the code that no place got, such as after a typing mistake. For the end, also of a type that is off. */
        void warnUnused() {
            unused.forEach(name -> warn.accept("the code of the mod gives creatures for the place " + name + ", but no usable template declares such a place"));
        }

        /** What was found, for a type without a problem. */
        CreatureContents done() {
            return all.isEmpty() ? NONE : new CreatureContents(new HashMap<>(all));
        }
    }

    /**
     * Checks the creatures of one place.
     *
     * @param what names the place in every line
     * @return the contents, or null when a problem was added
     */
    @Nullable
    static Place check(String what, CreatureSet set, DefinitionEnvironment env, Collection<String> problems, Consumer<String> warn, Consumer<String> info) {
        List<String> found = new ArrayList<>();
        if (set.distance() < 1 || set.distance() > FARTHEST) {
            found.add("has distance " + set.distance() + "; it must be 1 to " + FARTHEST);
        }
        if (set.spread() < 0 || set.spread() > WIDEST_SPREAD) {
            found.add("has spread " + set.spread() + "; it must be 0 to " + WIDEST_SPREAD);
        }
        if (set.returns()) {
            if (set.total() < 1) {
                found.add("has a total of " + set.total() + " creatures; it must be 1 or more");
            }
            if (set.mostAlive() < 1) {
                found.add("allows " + set.mostAlive() + " creatures alive; it must be 1 or more");
            }
            if (set.leastWait() < 1 || set.leastWait() > set.mostWait() || set.mostWait() > LONGEST_WAIT) {
                found.add("has a wait of " + set.leastWait() + " to " + set.mostWait() + " seconds, which is not possible; it must be 1 to " + LONGEST_WAIT);
            }
        } else if (set.mostAlive() != CreatureSet.DEFAULT_MOST_ALIVE || set.leastWait() != CreatureSet.DEFAULT_LEAST_WAIT || set.mostWait() != CreatureSet.DEFAULT_MOST_WAIT) {
            found.add("works once, so a number alive at a time and a wait have no meaning there; they are for creatures that return");
        }
        if (set.groups().isEmpty()) {
            found.add("has no group of creatures");
        }
        List<Group> groups = new ArrayList<>();
        for (CreatureSet.Group g : set.groups()) {
            if (g.weight() < 1 || g.weight() > HIGHEST_WEIGHT) {
                found.add("has a group of weight " + g.weight() + "; it must be 1 to " + HIGHEST_WEIGHT);
            }
            if (g.creatures().isEmpty()) {
                found.add("has a group without creatures");
            }
            List<Creature> creatures = new ArrayList<>();
            for (CreatureEntry entry : g.creatures()) {
                if (entry == null) {
                    found.add("has null as a creature");
                    continue;
                }
                Creature creature = creature(what, entry, env, found, warn, info);
                if (creature != null) {
                    creatures.add(creature);
                }
            }
            groups.add(new Group(g.weight(), creatures));
        }
        found.forEach(f -> problems.add(what + " " + f));
        return found.isEmpty() ? new Place(set, groups) : null;
    }

    @Nullable
    private static Creature creature(String what, CreatureEntry entry, DefinitionEnvironment env, List<String> found, Consumer<String> warn, Consumer<String> info) {
        int before = found.size();
        if (entry.least() < 1 || entry.least() > entry.most()) {
            found.add("wants " + entry.least() + " to " + entry.most() + " of " + entry.id() + ", which is not possible; the least is 1");
        }
        NBTTagCompound data = new NBTTagCompound();
        if (entry.dataText() != null) {
            Set<String> dropped = new LinkedHashSet<>();
            List<String> wrong = new ArrayList<>();
            data = CreatureData.read(entry.dataText(), dropped, wrong);
            wrong.forEach(w -> found.add(entry.id() + " " + w));
            if (!dropped.isEmpty()) {
                warn.accept(what + " " + entry.id() + " has " + String.join(", ", dropped)
                        + " in its data; that belongs to one single creature, so it is ignored");
            }
            if (data == null) {
                return null;
            }
        }
        CreatureBody body = CreatureData.body(entry.id(), data);
        boolean missing = false;
        for (ResourceLocation id : new LinkedHashSet<>(body.kinds())) {
            DefinitionEnvironment.CreatureKind kind = env.creatureKind(id);
            if (kind == DefinitionEnvironment.CreatureKind.OTHER) {
                found.add("has " + id + ", which is not a living creature with its own behavior");
            } else if (kind == DefinitionEnvironment.CreatureKind.UNKNOWN && entry.isOptional()) {
                missing = true;
                info.accept(what + " leaves out " + entry.id() + ", which is optional: " + id + " is not registered");
            } else if (kind == DefinitionEnvironment.CreatureKind.UNKNOWN) {
                found.add("needs creature " + id + ", which is not registered");
            }
        }
        return found.size() > before ? null : new Creature(entry, body, missing);
    }

    /**
     * The contents of a place of a placed template, or null when the type has no such place now.
     *
     * @param made     what the placed template was made of
     * @param template the name of the placed template
     * @param saved    the name of the place there and in the saved data
     */
    @Nullable
    public Place of(Assembly made, ResourceLocation template, String saved) {
        Assembly.MarkerName name = made.markerName(saved, template);
        for (PieceFile file : name.source == null ? new PieceFile[] {PieceFile.jar(name.piece), PieceFile.pack(name.piece)}
                : new PieceFile[] {name.source == Assembly.Source.PACK ? PieceFile.pack(name.piece) : PieceFile.jar(name.piece)}) {
            Place place = places.getOrDefault(file, Collections.<String, Place>emptyMap()).get(name.name);
            if (place != null) {
                return place;
            }
        }
        return null;
    }

    /** How many creatures of the places of one file can live at the same time, riders included. */
    long mostLiving(PieceFile file) {
        return places.getOrDefault(file, Collections.<String, Place>emptyMap()).values().stream().mapToLong(Place::mostLiving).sum();
    }

    /** The names of all places, as their authors wrote them, each once. */
    public Set<String> names() {
        Set<String> names = new TreeSet<>();
        places.values().forEach(p -> names.addAll(p.keySet()));
        return names;
    }
}
