package com.mahghuuuls.structureabstractions.api;

import java.util.List;
import java.util.Map;

import javax.annotation.Nullable;

import net.minecraft.util.ResourceLocation;
import net.minecraft.util.Rotation;
import net.minecraft.world.World;

/**
 * What other mods ask the library for once every structure type is registered.
 * <p>
 * A mod asks for a structure under a key of its own choice, for example {@code mymod:first_house}.
 * A key starts at most one build in a dimension of a save, for ever: after the first build every
 * further request with that key changes nothing and gets the answer of {@link #lookup}. So a mod
 * may simply ask again after a restart. Only an answer that leaves the key free
 * ({@link PlacementAnswer.Status}) lets a later request with the key build.
 * <p>
 * Every method throws {@link IllegalStateException} when it is called before the library finished
 * its post-initialization. {@link #request} and {@link #lookup} may only be called with a server
 * world, on the server thread, and throw {@link IllegalStateException} otherwise.
 */
public final class StructureAbstractionsApi {

    /** What the library provides behind this class. Not for other mods. */
    public interface Provider {
        TypeStatus typeStatus(ResourceLocation type);

        Map<ResourceLocation, List<MarkerPosition>> templateMarkers(ResourceLocation type);

        @Nullable
        RequiredChunks requiredChunks(ResourceLocation type, int anchorX, int anchorZ, Rotation rotation);

        PlacementAnswer request(World world, ResourceLocation type, int anchorX, int anchorZ, Rotation rotation, String key);

        PlacementAnswer lookup(World world, String key);
    }

    private static Provider provider;

    private StructureAbstractionsApi() {
    }

    /** Called once by the library itself. Not for other mods. */
    public static void provide(Provider library) {
        if (provider != null) {
            throw new IllegalStateException("the library has provided its API already");
        }
        provider = library;
    }

    /**
     * Whether a structure type can be placed, and why not. Needs no world, but the answer for a type
     * from a structure file can differ from world to world, see {@link TypeStatus}. With pack templates the
     * answer is about the files of the game it is asked in: what a player's own game says can
     * differ from the server, and only the server places structures.
     */
    public static TypeStatus typeStatus(ResourceLocation type) {
        return library().typeStatus(type);
    }

    /**
     * The markers of a structure type, for each of its templates by name; a template without markers
     * has an empty list. Positions and facings are those in the template as built, not turned and
     * not in a world: 0 0 0 is its lowest corner. For a type made of pieces, those of each piece;
     * a template in a mod's jar and a pack template of the same name share one list. Needs no world. Empty when
     * {@link #typeStatus} says that the type is not registered or disabled.
     */
    public static Map<ResourceLocation, List<MarkerPosition>> templateMarkers(ResourceLocation type) {
        return library().templateMarkers(type);
    }

    /**
     * The chunks a request needs, before any of them exists. Needs no world and loads nothing.
     *
     * @param anchorX  x of the lowest corner of the turned template
     * @param anchorZ  z of the lowest corner of the turned template
     * @param rotation {@code NONE} places the template as built
     * @return the chunks, or null when the type is not registered, is disabled or does not allow the rotation
     */
    @Nullable
    public static RequiredChunks requiredChunks(ResourceLocation type, int anchorX, int anchorZ, Rotation rotation) {
        return library().requiredChunks(type, anchorX, anchorZ, rotation);
    }

    /**
     * Places a structure now, when the key is free and every placement rule allows the spot. The
     * rules are those of world generation without the chance roll; the height comes from the
     * ground, or from the type's range when it is underground. Two more rules hold for a request:
     * no player has ever had a chunk of the placement in view distance, as far as the save tells
     * ({@link RejectionReason#VISITED}; a short visit under library version 1.1.0 or older, or one cut
     * off by a crash or a stop, can leave no sign), and no block with saved data of its own, such as a chest, stands in its space
     * ({@link RejectionReason#OCCUPIED}). The whole structure is built
     * before this method returns, its markers handed to their handlers included. No chunk is loaded or
     * generated: make the chunks of {@link #requiredChunks} exist first. Ask from a server tick, a
     * command or an event outside world generation; while the game decorates land, also for another
     * spot, the answer for a free key is {@link PlacementAnswer.Status#NOT_READY}. A bridge can be shorter than
     * the longest one the anchor is meant for, and then begins elsewhere; the answer names its real anchor.
     *
     * @param world    the server world to build in
     * @param anchorX  x of the lowest corner of the turned template
     * @param anchorZ  z of the lowest corner of the turned template
     * @param rotation {@code NONE} places the template as built
     * @param key      1 to 200 characters without control characters; start it with your mod id
     */
    public static PlacementAnswer request(World world, ResourceLocation type, int anchorX, int anchorZ, Rotation rotation, String key) {
        return library().request(world, type, anchorX, anchorZ, rotation, key);
    }

    /**
     * What became of the key in the world's dimension. Loads no chunk and changes nothing. The
     * answer does not depend on the structure type or its template still being there.
     */
    public static PlacementAnswer lookup(World world, String key) {
        return library().lookup(world, key);
    }

    private static Provider library() {
        if (provider == null) {
            throw new IllegalStateException("Structure Abstractions has not finished its post-initialization yet");
        }
        return provider;
    }
}
