package com.mahghuuuls.structureabstractions.definition;

import com.mahghuuuls.structureabstractions.api.RoomSet;
import com.mahghuuuls.structureabstractions.api.StructureTypeSpec;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.io.File;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.block.state.IBlockState;
import net.minecraft.util.ResourceLocation;

/** Rooms of blocks for the tests, the same doors and sizes as those of the pilot mod. */
public final class RoomFiles {

    public static final ResourceLocation TYPE = new ResourceLocation("test:maze");
    public final BlockFiles files = new BlockFiles();
    public final List<String> warnings = new ArrayList<>();
    /** What the rooms are made of instead of stone bricks, or null. */
    @Nullable
    public IBlockState walls;
    /** Whether {@link #room} leaves the whole west side of a room open. */
    public boolean openWest;

    /** A block of some mod that fails when it is turned. */
    public static final class Brittle extends net.minecraft.block.Block {
        public boolean whole;

        public Brittle() {
            super(net.minecraft.block.material.Material.ROCK);
        }

        @Override
        public net.minecraft.block.state.IBlockState withRotation(net.minecraft.block.state.IBlockState state, net.minecraft.util.Rotation turn) {
            if (!whole && turn == net.minecraft.util.Rotation.CLOCKWISE_180) {
                throw new IllegalStateException("no such side");
            }
            return state;
        }
    }

    /** The rooms of the pilot mod: the start room and eight others. */
    public RoomFiles() {
        room("start", 7, 5, 7, "n 3 1", "e 3 1", "s 3 1", "w 3 1 way_in");
        room("hall", 5, 5, 9, "n 2 1", "s 2 1");
        room("cross", 7, 5, 7, "n 3 1", "e 3 1", "s 3 1", "w 3 1");
        room("corner", 7, 5, 7, "n 3 1", "e 3 1");
        room("tee", 7, 5, 7, "n 3 1", "e 3 1", "w 3 1");
        room("big", 11, 7, 11, "n 5 1", "e 5 1", "s 5 1");
        room("stairs", 5, 10, 9, "n 2 1", "s 2 6");
        room("cell", 5, 5, 5, "n 2 1");
        room("treasure", 7, 5, 7, "n 3 1");
    }

    public static ResourceLocation id(String name) {
        return new ResourceLocation("test:" + name);
    }

    /** Adds a room with doors one wide and two high or as given, each as side, place along the side, lowest cell with "-&lt;width&gt;x&lt;height&gt;" and kind; a marker "loot" in its middle. */
    public void room(String name, int x, int y, int z, String... doors) {
        roomWith("", name, x, y, z, doors);
    }

    /** As {@link #room}, with more entries for its declarations. */
    public void roomWith(String more, String name, int x, int y, int z, String... doors) {
        List<String> entries = new ArrayList<>();
        for (String door : doors) {
            String[] d = door.split(" ");
            int at = Integer.parseInt(d[1]);
            String[] size = d[2].contains("-") ? d[2].substring(d[2].indexOf('-') + 1).split("x") : new String[] {"1", "2"};
            int low = Integer.parseInt(d[2].split("-")[0]);
            int more1 = Integer.parseInt(size[0]) - 1;
            boolean alongX = d[0].equals("n") || d[0].equals("s");
            int dx = d[0].equals("n") || d[0].equals("s") ? at : d[0].equals("w") ? 0 : x - 1;
            int dz = d[0].equals("w") || d[0].equals("e") ? at : d[0].equals("n") ? 0 : z - 1;
            entries.add("{\"name\": \"" + d[0] + "\", \"kind\": \"" + (d.length > 3 ? d[3] : "room") + "\", \"cells\": [[" + dx + "," + low + "," + dz + "],["
                    + (dx + (alongX ? more1 : 0)) + "," + (low + Integer.parseInt(size[1]) - 1) + "," + (dz + (alongX ? 0 : more1)) + "]]}");
        }
        // Walls, floor and ceiling of stone bricks; the inside is open.
        List<String> open = new ArrayList<>();
        for (int i = 1; i < x - 1; i++) {
            for (int j = 1; j < y - 1; j++) {
                for (int k = 1; k < z - 1; k++) {
                    open.add(i + "," + j + "," + k + " air");
                }
            }
        }
        for (int j = 0; openWest && j < y; j++) {
            for (int k = 0; k < z; k++) {
                open.add("0," + j + "," + k + " air");
            }
        }
        files.put("test:" + name, x, y, z, "{\"format\": " + (more.contains("creatures") ? 3 : 2) + ", \"markers\": [{\"name\": \"loot\", \"pos\": [" + x / 2 + ",1," + z / 2 + "], \"facing\": \"north\"}]"
                + (more.contains("clear") ? more : more + ", \"clear\": [[[1,1,1],[" + (x - 2) + "," + (y - 2) + "," + (z - 2) + "]]]") + ", \"doors\": [" + String.join(", ", entries) + "]}", open.toArray(new String[0]));
    }

    /** The pilot's set. */
    public static RoomSet.Builder set() {
        return RoomSet.builder(id("start")).room(id("hall"), 4, 0, RoomSet.NO_LIMIT).room(id("cross"), 2, 0, RoomSet.NO_LIMIT).room(id("corner"), 3, 0, RoomSet.NO_LIMIT)
                .room(id("tee"), 2, 0, RoomSet.NO_LIMIT).room(id("big"), 1, 0, 2).room(id("stairs"), 1, 0, 2).room(id("cell"), 2, 0, RoomSet.NO_LIMIT)
                .room(id("treasure"), 1, 1, 1).rooms(6, 15);
    }

    public static StructureTypeSpec.Builder spec(RoomSet.Builder set) {
        return StructureTypeSpec.builder().randomRooms(set.build()).underground(10, 60).onMarker("loot", c -> { });
    }

    /** Registers the type as a mod does. */
    public StructureType start(StructureTypeSpec.Builder spec) {
        return registry(spec).get(TYPE);
    }

    public DefinitionRegistry registry(StructureTypeSpec.Builder spec) {
        return registry(spec, TYPE);
    }

    public DefinitionRegistry registry(StructureTypeSpec.Builder spec, ResourceLocation type) {
        warnings.clear();
        DefinitionRegistry registry = new DefinitionRegistry(new DefinitionRegistry.Report() {
            @Override
            public void info(String message) {
            }

            @Override
            public void warn(String message) {
                warnings.add(message);
            }

            @Override
            public void error(String message) {
                warnings.add(message);
            }
        });
        registry.register(type, spec.build());
        DefinitionEnvironment made = (DefinitionEnvironment) Proxy.newProxyInstance(RoomFiles.class.getClassLoader(), new Class<?>[] {DefinitionEnvironment.class},
                (self, method, a) -> {
                    if (walls != null && method.getName().equals("resolveBlock") && a[0].equals("minecraft:stonebrick")) {
                        return walls;
                    }
                    try {
                        return method.invoke(files, a);
                    } catch (InvocationTargetException e) {
                        throw e.getCause();
                    }
                });
        registry.closeAndLoad(made, files, new PackTemplates(new File("no-such-folder")));
        return registry;
    }
}
