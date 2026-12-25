package com.mahghuuuls.structureabstractions;

import org.junit.jupiter.api.Test;

import net.minecraftforge.fml.common.event.FMLServerStoppedEvent;

/** The game can stop a server before this library is set up, for example because another mod failed. */
class FailedStartTest {

    @Test
    void theLibraryAddsNoErrorOfItsOwn() {
        new StructureAbstractionsMod().serverStopped(new FMLServerStoppedEvent());
    }
}
