package com.mahghuuuls.structureabstractions.integration;

import java.io.File;
import java.util.function.Predicate;

import javax.annotation.Nullable;

import net.minecraftforge.fml.common.Loader;
import net.minecraftforge.fml.common.ModContainer;

/** The running game's answers for {@link AdapterActivation}: the loaded mods and a switch reader. */
final class ForgeEnvironment implements AdapterActivation.Environment {

    private final Predicate<String> switches;

    ForgeEnvironment(Predicate<String> switches) {
        this.switches = switches;
    }

    @Nullable
    @Override
    public File targetSource(String modId) {
        for (ModContainer mod : Loader.instance().getActiveModList()) {
            if (mod.getModId().equals(modId)) {
                return mod.getSource();
            }
        }
        return null;
    }

    @Override
    public boolean switchedOn(String adapter) {
        return switches.test(adapter);
    }
}
