package com.mahghuuuls.structureabstractions.definition;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

import javax.annotation.Nullable;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import com.mahghuuuls.structureabstractions.geometry.Box;

import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.Blocks;
import net.minecraft.nbt.CompressedStreamTools;
import net.minecraft.nbt.NBTBase;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraftforge.common.util.Constants;

/**
 * Operators' captured templates, kept in the server's {@value #FOLDER} folder: for each export
 * name, {@code <name>.nbt} (the vanilla structure format), {@code <name>.sa.json} (the sidecar)
 * and {@code <name>.capture.json} (where it was captured; read when declarations are added, never
 * by the loader). An export is loaded with the same reader as a mod's template, under the id
 * {@code exports:<name>}. This class owns the authoring rules: names, the size and loading limits
 * of a capture, which block data is a container's contents, keeping or replacing files, and
 * turning world positions into template positions. Every refusal is an {@link ExportException}
 * whose message is written for the operator.
 */
public final class Exports {

    /** The export folder, relative to the server's folder. */
    public static final String FOLDER = "structureabstractions/exports";
    /** The namespace an export is loaded under. */
    public static final String NAMESPACE = "exports";
    /** The widest capture, in blocks along X and along Z. */
    public static final int MAX_WIDTH = StructureType.MAX_SIZE;
    /** The block data keys that hold a container's contents: inventories, loot tables, a jukebox's record. */
    static final String[] CONTENT_KEYS = {"Items", "LootTable", "LootTableSeed", "RecordItem"};

    private static final Pattern NAME = Pattern.compile("[a-z0-9][a-z0-9_.-]{0,63}");

    /** A refusal of an authoring step, with a message for the operator. */
    public static final class ExportException extends Exception {
        private static final long serialVersionUID = 1L;

        ExportException(String message) {
            super(message);
        }
    }

    private final File folder;

    public Exports(File folder) {
        this.folder = folder;
    }

    /** The export folder of a server whose folder is given. */
    public static Exports inServerFolder(File serverFolder) {
        return new Exports(new File(serverFolder, FOLDER));
    }

    public File folder() {
        return folder;
    }

    /** Whether the name can name an export: lower-case letters, digits, {@code _ . -}, starting with a letter or digit, at most 64. */
    public static boolean validName(String name) {
        return NAME.matcher(name).matches();
    }

    public static ResourceLocation id(String name) {
        return new ResourceLocation(NAMESPACE, name);
    }

    public File template(String name) {
        return new File(folder, name + ".nbt");
    }

    public File sidecar(String name) {
        return new File(folder, name + ".sa.json");
    }

    public File info(String name) {
        return new File(folder, name + ".capture.json");
    }

    /**
     * The game's environment with template files read from this folder: {@code
     * assets/exports/structures/<name>.nbt} and {@code .sa.json} come from the export files; no
     * other file is found.
     */
    public DefinitionEnvironment environment(DefinitionEnvironment game) {
        String prefix = "assets/" + NAMESPACE + "/structures/";
        return new DefinitionEnvironment() {
            @Nullable
            @Override
            public InputStream open(String resourcePath) throws IOException {
                if (!resourcePath.startsWith(prefix)) {
                    return null;
                }
                File f = new File(folder, resourcePath.substring(prefix.length()));
                return f.isFile() && f.getParentFile().equals(folder) ? new FileInputStream(f) : null;
            }

            @Override
            public NBTTagCompound updateStructureNbt(NBTTagCompound nbt) {
                return game.updateStructureNbt(nbt);
            }

            @Nullable
            @Override
            public IBlockState resolveBlock(String name, Map<String, String> properties) {
                return game.resolveBlock(name, properties);
            }

            @Override
            public boolean isAir(IBlockState state) {
                return game.isAir(state);
            }

            @Override
            public boolean hasTileEntity(IBlockState state) {
                return game.hasTileEntity(state);
            }

            @Override
            public boolean biomeExists(ResourceLocation biome) {
                return game.biomeExists(biome);
            }

            @Override
            public boolean biomeTypeExists(String typeName) {
                return game.biomeTypeExists(typeName);
            }
        };
    }

    // Capture.

    /** What a capture took: the template, the blocks emptied, the blocks still holding item data, and the entities left out. */
    public static final class Captured {
        public final NBTTagCompound template;
        public final int emptied;
        /** Template positions of blocks whose data still holds items under keys this library does not know as contents. */
        public final List<String> itemsKept;
        public final int entitiesLeftOut;
        /** The capture's origin, size and dimension, as saved in the capture file; null before it is saved. */
        @Nullable
        public final CaptureInfo info;
        /** Whether an existing sidecar was kept when the capture was saved. */
        public final boolean sidecarKept;

        Captured(NBTTagCompound template, int emptied, List<String> itemsKept, int entitiesLeftOut, @Nullable CaptureInfo info,
                 boolean sidecarKept) {
            this.template = template;
            this.emptied = emptied;
            this.itemsKept = itemsKept;
            this.entitiesLeftOut = entitiesLeftOut;
            this.info = info;
            this.sidecarKept = sidecarKept;
        }
    }

    /**
     * Captures the box as export {@code name} and saves it: refused before anything is read when
     * the export exists and {@code replace} is not given. The box's lowest corner is the
     * template's 0, 0, 0.
     */
    public Captured captureAndSave(String name, World world, Box box, boolean contents, boolean replace) throws ExportException {
        refuseExisting(name, replace);
        Captured taken = capture(world, box, contents);
        CaptureInfo info = new CaptureInfo(box.minX(), box.minY(), box.minZ(), box.sizeX(), box.sizeY(), box.sizeZ(),
                world.provider.getDimension());
        boolean kept = save(name, taken, info, replace);
        return new Captured(taken.template, taken.emptied, taken.itemsKept, taken.entitiesLeftOut, info, kept);
    }

    private void refuseExisting(String name, boolean replace) throws ExportException {
        if (!replace && (template(name).exists() || info(name).exists())) {
            throw new ExportException("Export " + name + " already exists in " + folder + "; add replace to capture over it.");
        }
    }

    /** Why a box cannot be captured in a world of that height, or null when it can. */
    @Nullable
    static String sizeRefusal(Box box, int worldHeight) {
        if (box.sizeX() > MAX_WIDTH || box.sizeZ() > MAX_WIDTH || box.minY() < 0 || box.maxY() >= worldHeight) {
            return "A capture is at most " + MAX_WIDTH + " by " + MAX_WIDTH + " blocks wide and long, inside the world's height; this one is "
                    + box.sizeX() + " by " + box.sizeZ() + " from y " + box.minY() + " to " + box.maxY() + ".";
        }
        return null;
    }

    /**
     * Takes the blocks in the box with the game's own structure capture, as a structure block
     * does: block states and block data, no entities, structure void left out. Without {@code
     * contents}, container contents are removed and any other item data is reported. Reads loaded
     * chunks only: an area not fully loaded is refused.
     */
    static Captured capture(World world, Box box, boolean contents) throws ExportException {
        String refusal = sizeRefusal(box, world.getHeight());
        if (refusal != null) {
            throw new ExportException(refusal);
        }
        if (!world.isAreaLoaded(new BlockPos(box.minX(), box.minY(), box.minZ()), new BlockPos(box.maxX(), box.maxY(), box.maxZ()))) {
            throw new ExportException("Part of the area is not loaded; stand near it and try again.");
        }
        net.minecraft.world.gen.structure.template.Template t = new net.minecraft.world.gen.structure.template.Template();
        t.takeBlocksFromWorld(world, new BlockPos(box.minX(), box.minY(), box.minZ()), new BlockPos(box.sizeX(), box.sizeY(), box.sizeZ()), false,
                Blocks.STRUCTURE_VOID);
        t.setAuthor("structureabstractions capture");
        NBTTagCompound nbt = t.writeToNBT(new NBTTagCompound());
        int emptied = contents ? 0 : removeContents(nbt);
        List<String> kept = contents ? new ArrayList<>() : itemsKept(nbt);
        AxisAlignedBB aabb = new AxisAlignedBB(box.minX(), box.minY(), box.minZ(), box.maxX() + 1, box.maxY() + 1, box.maxZ() + 1);
        int entities = 0;
        for (Entity e : world.getEntitiesWithinAABB(Entity.class, aabb)) {
            if (!(e instanceof EntityPlayer)) {
                entities++;
            }
        }
        return new Captured(nbt, emptied, kept, entities, null, false);
    }

    /** Removes container contents from every block's data in a captured template; returns how many blocks lost some. */
    static int removeContents(NBTTagCompound template) {
        int emptied = 0;
        NBTTagList blocks = template.getTagList("blocks", Constants.NBT.TAG_COMPOUND);
        for (int i = 0; i < blocks.tagCount(); i++) {
            NBTTagCompound b = blocks.getCompoundTagAt(i);
            if (!b.hasKey("nbt", Constants.NBT.TAG_COMPOUND)) {
                continue;
            }
            NBTTagCompound data = b.getCompoundTag("nbt");
            boolean had = false;
            for (String key : CONTENT_KEYS) {
                if (data.hasKey(key)) {
                    data.removeTag(key);
                    had = true;
                }
            }
            if (had) {
                emptied++;
            }
        }
        return emptied;
    }

    /**
     * The template positions of blocks whose data holds an item (a compound with an item id and a
     * count) anywhere, such as a modded container's inventory under a key of its own.
     */
    static List<String> itemsKept(NBTTagCompound template) {
        List<String> out = new ArrayList<>();
        NBTTagList blocks = template.getTagList("blocks", Constants.NBT.TAG_COMPOUND);
        for (int i = 0; i < blocks.tagCount(); i++) {
            NBTTagCompound b = blocks.getCompoundTagAt(i);
            if (b.hasKey("nbt", Constants.NBT.TAG_COMPOUND) && holdsItemInside(b.getCompoundTag("nbt"))) {
                NBTTagList pos = b.getTagList("pos", Constants.NBT.TAG_INT);
                out.add(pos.getIntAt(0) + "," + pos.getIntAt(1) + "," + pos.getIntAt(2));
            }
        }
        return out;
    }

    /** Whether any value inside the block data is or holds an item; the block data's own id and fields are not an item. */
    private static boolean holdsItemInside(NBTTagCompound data) {
        for (String key : data.getKeySet()) {
            if (holdsItem(data.getTag(key))) {
                return true;
            }
        }
        return false;
    }

    private static boolean holdsItem(NBTBase tag) {
        if (tag instanceof NBTTagCompound) {
            NBTTagCompound c = (NBTTagCompound) tag;
            if (c.hasKey("id", Constants.NBT.TAG_STRING) && c.hasKey("Count", Constants.NBT.TAG_ANY_NUMERIC)) {
                return true;
            }
            for (String key : c.getKeySet()) {
                if (holdsItem(c.getTag(key))) {
                    return true;
                }
            }
        } else if (tag instanceof NBTTagList) {
            NBTTagList l = (NBTTagList) tag;
            for (int i = 0; i < l.tagCount(); i++) {
                if (holdsItem(l.get(i))) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * Saves a capture: the template and the capture file, and an empty sidecar when the export has
     * none. An export that exists is kept unless {@code replace}; its sidecar is always kept.
     *
     * @return true when an existing sidecar was kept
     */
    boolean save(String name, Captured captured, CaptureInfo info, boolean replace) throws ExportException {
        refuseExisting(name, replace);
        try {
            writeTemplate(name, captured.template);
            writeInfo(name, info);
            if (sidecar(name).exists()) {
                return true;
            }
            writeSidecar(name, Declarations.none());
            return false;
        } catch (IOException e) {
            throw new ExportException("Could not write the export " + name + ": " + e);
        }
    }

    // Declarations.

    /**
     * Where the export was captured, for turning a declarer's world positions into template
     * positions. Refused when the export has no readable capture file, or when the declarer is in
     * another dimension than the capture.
     */
    public CaptureInfo captureInfo(String name, int declarerDimension) throws ExportException {
        CaptureInfo info = readInfo(name);
        if (info == null) {
            throw new ExportException("Export " + name + " has no readable capture file in " + folder + "; capture it first, since declare"
                    + " turns world positions into template positions from where it was captured.");
        }
        if (info.dimension != declarerDimension) {
            throw new ExportException("Export " + name + " was captured in dimension " + info.dimension + "; declare from that dimension.");
        }
        return info;
    }

    /** The export's declarations; refused when its sidecar cannot be read. No sidecar reads as none. */
    public Declarations declarations(String name) throws ExportException {
        List<String> problems = new ArrayList<>();
        Declarations d;
        try {
            d = readSidecar(name, problems);
        } catch (IOException e) {
            throw new ExportException("Could not read the sidecar of " + name + ": " + e);
        }
        if (!problems.isEmpty()) {
            throw new ExportException("The sidecar of " + name + " cannot be read, so nothing was changed: " + String.join("; ", problems));
        }
        return d;
    }

    public void saveDeclarations(String name, Declarations d) throws ExportException {
        try {
            writeSidecar(name, d);
        } catch (IOException e) {
            throw new ExportException("Could not write the sidecar of " + name + ": " + e);
        }
    }

    // Files.

    void writeTemplate(String name, NBTTagCompound template) throws IOException {
        Files.createDirectories(folder.toPath());
        try (OutputStream out = Files.newOutputStream(template(name).toPath())) {
            CompressedStreamTools.writeCompressed(template, out);
        }
    }

    /** The export's declarations; problems found while reading are added to the list. No sidecar reads as none. */
    Declarations readSidecar(String name, List<String> problems) throws IOException {
        File f = sidecar(name);
        if (!f.isFile()) {
            return Declarations.none();
        }
        try (Reader in = Files.newBufferedReader(f.toPath(), StandardCharsets.UTF_8)) {
            return SidecarReader.read(in, problems);
        }
    }

    void writeSidecar(String name, Declarations declarations) throws IOException {
        Files.createDirectories(folder.toPath());
        Files.write(sidecar(name).toPath(), SidecarWriter.write(declarations).getBytes(StandardCharsets.UTF_8));
    }

    void writeInfo(String name, CaptureInfo info) throws IOException {
        Files.createDirectories(folder.toPath());
        JsonObject json = new JsonObject();
        json.add("origin", ints(info.originX, info.originY, info.originZ));
        json.add("size", ints(info.size.sizeX(), info.size.sizeY(), info.size.sizeZ()));
        json.addProperty("dimension", info.dimension);
        Files.write(info(name).toPath(), (json.toString() + "\n").getBytes(StandardCharsets.UTF_8));
    }

    private static JsonArray ints(int a, int b, int c) {
        JsonArray array = new JsonArray();
        array.add(new JsonPrimitive(a));
        array.add(new JsonPrimitive(b));
        array.add(new JsonPrimitive(c));
        return array;
    }

    /** Where the export was captured, or null when it has no readable capture file. */
    @Nullable
    CaptureInfo readInfo(String name) {
        File f = info(name);
        if (!f.isFile()) {
            return null;
        }
        try (Reader in = Files.newBufferedReader(f.toPath(), StandardCharsets.UTF_8)) {
            JsonObject json = new JsonParser().parse(in).getAsJsonObject();
            JsonArray o = json.getAsJsonArray("origin");
            JsonArray s = json.getAsJsonArray("size");
            return new CaptureInfo(o.get(0).getAsInt(), o.get(1).getAsInt(), o.get(2).getAsInt(), s.get(0).getAsInt(), s.get(1).getAsInt(),
                    s.get(2).getAsInt(), json.get("dimension").getAsInt());
        } catch (IOException | RuntimeException e) {
            // Not written by capture, or edited by hand: declare then asks for a new capture.
            return null;
        }
    }

    /** Where an export was captured: its origin (the template's 0, 0, 0 in the world), size and dimension. */
    public static final class CaptureInfo {
        public final int originX;
        public final int originY;
        public final int originZ;
        /** The template's own box, from 0, 0, 0. */
        public final Box size;
        public final int dimension;

        public CaptureInfo(int originX, int originY, int originZ, int sizeX, int sizeY, int sizeZ, int dimension) {
            this.originX = originX;
            this.originY = originY;
            this.originZ = originZ;
            this.size = Box.ofSize(0, 0, 0, sizeX, sizeY, sizeZ);
            this.dimension = dimension;
        }

        /** A world position in template coordinates. */
        public int[] toTemplate(int x, int y, int z) {
            return new int[] {x - originX, toTemplateY(y), z - originZ};
        }

        /** A world height as a template layer. */
        public int toTemplateY(int y) {
            return y - originY;
        }

        /** A world box in template coordinates. */
        public Box toTemplate(Box world) {
            return world.offset(-originX, -originY, -originZ);
        }
    }
}
