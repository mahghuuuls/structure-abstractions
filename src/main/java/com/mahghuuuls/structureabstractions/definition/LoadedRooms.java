package com.mahghuuuls.structureabstractions.definition;

import com.mahghuuuls.structureabstractions.api.PieceFile;
import com.mahghuuuls.structureabstractions.api.RoomSet;
import com.mahghuuuls.structureabstractions.geometry.Box;
import com.mahghuuuls.structureabstractions.geometry.Rotation;
import net.minecraft.util.EnumFacing;

import javax.annotation.Nullable;
import java.lang.ref.SoftReference;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.ToLongFunction;

/** The files of a room set as they were loaded, and the templates that seeds make of them. */
public final class LoadedRooms {

    /** How many seeds are remembered. Candidates near each other ask for each other's templates again and again. */
    private static final int REMEMBERED = 512;
    /** Joined templates are kept for the next question up to this {@link Template#memory}, about 24 MB, and always the last one. */
    private static final long KEPT_MEMORY = 2_000_000;
    /** How far beside a way in no room may lie: the lining, the blocks it holds on to and one more. */
    private static final int BESIDE_WAY = 3;

    private final RoomSet set;
    private final Map<PieceFile, Template> files;
    private final RoomLayout layout;
    private final int width;
    private final int height;
    private final long mostMemory;
    /** The templates by their seed, the one asked for last at the end; one that is null inside says that the seed gives none. */
    private final Map<Long, Made> made = new LinkedHashMap<Long, Made>(16, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Long, Made> eldest) {
            return size() > REMEMBERED;
        }
    };

    private static final class Made {
        @Nullable
        final Assembly assembly;
        /** The files of all rooms together, from 0 0 0 on. */
        @Nullable
        final Box bounds;
        SoftReference<Template> template = new SoftReference<>(null);

        Made(@Nullable Assembly assembly, @Nullable Box bounds) {
            this.assembly = assembly;
            this.bounds = bounds;
        }
    }

    /**
     * @param files    the template of every file of the set
     * @param height   the most blocks a structure may be high
     * @param wayWidth how wide a way into the start room is, or 0 when the type asks for none
     */
    LoadedRooms(RoomSet set, Map<PieceFile, Template> files, int height, int wayWidth) {
        this(set, files, height, wayWidth, KEPT_MEMORY);
    }

    LoadedRooms(RoomSet set, Map<PieceFile, Template> files, int height, int wayWidth, long mostMemory) {
        this.set = set;
        this.mostMemory = mostMemory;
        this.files = Collections.unmodifiableMap(new LinkedHashMap<>(files));
        this.height = height;
        Template start = files.get(set.start());
        List<RoomLayout.Room> rooms = new ArrayList<>();
        long widest = Math.max(start.sizeX(), start.sizeZ());
        int largest = 0;
        for (RoomSet.Room room : set.rooms()) {
            Template file = files.get(room.file());
            rooms.add(new RoomLayout.Room(file, room.weight(), room.least(), room.most()));
            largest = Math.max(largest, Math.max(file.sizeX(), file.sizeZ()));
        }
        this.width = (int) Math.min(set.width(), widest + (long) (set.mostRooms() - 1) * largest);
        this.layout = new RoomLayout(new RoomLayout.Room(start, 1, 1, 1), rooms, set.leastRooms(), set.mostRooms(), width, height,
                wayWidth == 0 ? Collections.<Box>emptyList() : lanes(start, wayWidth));
    }

    /** What a way straight out of a door of the start room can take, at every height, since it climbs and falls. */
    private static List<Box> lanes(Template start, int wayWidth) {
        List<Box> lanes = new ArrayList<>();
        for (Door door : start.declarations().doors()) {
            if (!RoomLayout.joins(door)) {
                Box lane = door.lane(start.bounds(), wayWidth, StructureType.MAX_SIZE);
                boolean alongX = EnumFacing.byHorizontalIndex(door.side(start.bounds())).getAxis() == EnumFacing.Axis.X;
                int x = alongX ? 0 : BESIDE_WAY;
                int z = alongX ? BESIDE_WAY : 0;
                lanes.add(Box.between(lane.minX() - x, -TemplateBlocks.MAX_HEIGHT, lane.minZ() - z, lane.maxX() + x, TemplateBlocks.MAX_HEIGHT, lane.maxZ() + z));
            }
        }
        return lanes;
    }

    public RoomSet set() {
        return set;
    }

    /** Every file of the set with its template, the start room first. */
    public Map<PieceFile, Template> files() {
        return files;
    }

    public Template start() {
        return files.get(set.start());
    }

    /** The most columns a structure can take along X and along Z. */
    public int width() {
        return width;
    }

    /** The most blocks a structure can be high. */
    public int height() {
        return height;
    }

    /** The rooms a seed gives, joined; null when it gives no arrangement. The same seed gives the same rooms as long as the set and the files stay. */
    @Nullable
    public Template template(long seed) {
        Made known = made(seed);
        if (known.assembly == null) {
            return null;
        }
        Template template = known.template.get();
        if (template == null) {
            template = join(known.assembly);
            known.template = new SoftReference<>(template);
            forgetOldest(known);
        }
        return template;
    }

    /**
     * The {@link Template#bounds} of {@link #template} for the seed, null when it gives no arrangement. Nothing is
     * joined for it: planning asks for the size of far more structures than it looks at.
     */
    @Nullable
    public Box bounds(long seed) {
        return made(seed).bounds;
    }

    private Made made(long seed) {
        Made known = made.get(seed);
        if (known == null) {
            RoomLayout.Result found = layout.of(seed);
            Box all = null;
            if (found != null) {
                for (RoomLayout.Placed room : found.rooms) {
                    all = all == null ? room.box : all.union(room.box);
                }
            }
            known = new Made(found == null ? null : assembly(found), all);
            made.put(seed, known);
        }
        return known;
    }

    private void forgetOldest(Made last) {
        long memory = keptMemory();
        for (Made m : made.values()) {
            Template template = m.template.get();
            if (memory <= mostMemory || m == last) {
                return;
            }
            if (template != null) {
                memory -= template.memory();
                m.template.clear();
            }
        }
    }

    /** The {@link Template#memory} of the joined templates that are kept now. */
    long keptMemory() {
        long memory = 0;
        for (Made m : made.values()) {
            Template template = m.template.get();
            memory += template == null ? 0 : template.memory();
        }
        return memory;
    }

    /** Why a room cannot be turned and joined, as when a block of some mod fails at it, or null: then every arrangement can be made. */
    @Nullable
    String wrongRoom() {
        PieceFile first = set.start();
        for (Map.Entry<PieceFile, Template> room : files.entrySet()) {
            Template file = room.getValue();
            List<String> doors = new ArrayList<>();
            for (Door door : file.declarations().doors()) {
                doors.add(door.name());
            }
            boolean onlyStart = room.getKey().equals(first) && set.rooms().stream().noneMatch(r -> r.file().equals(first));
            for (Rotation turn : onlyStart ? new Rotation[] {Rotation.NONE} : Rotation.values()) {
                try {
                    join(Assembly.of(Arrays.asList(
                            new Assembly.Piece(start().id(), BridgeSet.source(first), start().identity(), Collections.<String>emptyList(), 0, 0, 0, Rotation.NONE, true),
                            new Assembly.Piece(file.id(), BridgeSet.source(room.getKey()), file.identity(), doors, start().sizeX(), 0, 0, turn, true))));
                } catch (RuntimeException | LinkageError e) {
                    return room.getKey() + " cannot be used turned " + turn.degrees() + " as one of random rooms: " + e;
                }
            }
        }
        return null;
    }

    /** How many of the seeds from 0 on give no arrangement. */
    int without(int seeds) {
        int none = 0;
        for (long seed = 0; seed < seeds; seed++) {
            none += layout.of(seed) == null ? 1 : 0;
        }
        return none;
    }

    RoomLayout layout() {
        return layout;
    }

    Assembly assembly(RoomLayout.Result found) {
        List<Assembly.Piece> pieces = new ArrayList<>();
        for (RoomLayout.Placed p : found.rooms) {
            PieceFile file = p.room < 0 ? set.start() : set.rooms().get(p.room).file();
            Template template = files.get(file);
            pieces.add(new Assembly.Piece(template.id(), BridgeSet.source(file), template.identity(), p.openDoors, p.box.minX(), p.box.minY(), p.box.minZ(), p.turn, true));
        }
        return Assembly.of(pieces);
    }

    private Template join(Assembly assembly) {
        return assembly.join(piece -> files.get(BridgeSet.file(piece)));
    }

    /** One of the structures with these doors of its start room opened too. */
    Template opened(Template template, List<String> doors) {
        return join(template.assembly().withOpenedInFirst(doors));
    }

    /** How many blocks the smallest structure writes at least: its start room, the rooms it must have and the smallest ones for the rest. */
    long leastBlocks() {
        long blocks = start().blocksToWrite();
        int count = 1;
        long smallest = Long.MAX_VALUE;
        for (RoomSet.Room room : set.rooms()) {
            long own = files.get(room.file()).blocksToWrite();
            blocks += own * room.least();
            count += room.least();
            smallest = Math.min(smallest, own);
        }
        return blocks + Math.max(0, set.leastRooms() - count) * smallest;
    }

    /** The largest sum that the rooms of one structure can have of a number that each room file has. */
    long mostOf(ToLongFunction<PieceFile> number) {
        long sum = number.applyAsLong(set.start());
        int free = set.mostRooms() - 1;
        List<RoomSet.Room> rooms = new ArrayList<>(set.rooms());
        for (RoomSet.Room room : rooms) {
            sum += number.applyAsLong(room.file()) * room.least();
            free -= room.least();
        }
        rooms.sort(Comparator.comparingLong((RoomSet.Room room) -> number.applyAsLong(room.file())).reversed());
        for (RoomSet.Room room : rooms) {
            int more = Math.min(free, room.most() - room.least());
            sum += number.applyAsLong(room.file()) * more;
            free -= more;
        }
        return sum;
    }

    /** The set, as text for people. */
    @Override
    public String toString() {
        return "random rooms: " + set.start() + " and " + set.rooms().size() + " more to choose from, " + set.leastRooms() + " to " + set.mostRooms()
                + " in all, at most " + width + " by " + width + " and " + height + " high";
    }
}
