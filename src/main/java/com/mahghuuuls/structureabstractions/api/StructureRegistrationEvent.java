package com.mahghuuuls.structureabstractions.api;

import net.minecraft.util.ResourceLocation;
import net.minecraftforge.fml.common.eventhandler.Event;

/**
 * Posted once on {@code MinecraftForge.EVENT_BUS} during the library's post-initialization. Mods
 * that add structures subscribe to it (subscribe before post-initialization) and call
 * {@link #register}. Registration closes when the event returns; a later call is refused and
 * logged. The library checks every registration and its templates after the event and disables,
 * with a logged reason, any structure type that is not valid.
 */
public class StructureRegistrationEvent extends Event {

    /**
     * Receives registrations. Implemented by the library; mods do not implement it or post this
     * event themselves. It is public only because the event must be constructed by the library
     * from another package.
     */
    public interface Registrar {
        void register(ResourceLocation id, StructureTypeSpec spec);
    }

    private final Registrar registrar;

    public StructureRegistrationEvent(Registrar registrar) {
        this.registrar = registrar;
    }

    /**
     * Registers a structure type.
     *
     * @param id   unique id; its namespace should be the registering mod's id
     * @param spec the structure type's templates and placement rules
     */
    public void register(ResourceLocation id, StructureTypeSpec spec) {
        registrar.register(id, spec);
    }
}
