package com.mahghuuuls.structureabstractions.integration;

import java.util.ArrayList;
import java.util.List;

import com.mahghuuuls.structureabstractions.config.EarlyConfigRead;

import net.minecraftforge.fml.common.Loader;
import zone.rong.mixinbooter.ILateMixinLoader;

/**
 * The one late Mixin loader (ARC-007). MixinBooter finds it when MixinBooter is installed and
 * asks it, after the mod list is known and before mods are built, which adapter Mixins to
 * queue. Each adapter's Mixins are queued only when {@link AdapterActivation} says it is active,
 * so an unknown build of a supported mod is never changed. Without MixinBooter this class is
 * never loaded and no Mixin applies. No relation to MixinBooter is declared in the metadata.
 */
public final class LateMixinLoader implements ILateMixinLoader {

    @Override
    public List<String> getMixinConfigs() {
        List<String> configs = new ArrayList<>();
        for (Adapter a : AdapterCatalog.all()) {
            if (a.mixinConfig() != null) {
                configs.add(a.mixinConfig());
            }
        }
        return configs;
    }

    @Override
    public boolean shouldMixinConfigQueue(String mixinConfig) {
        Adapter adapter = AdapterCatalog.byMixinConfig(mixinConfig);
        if (adapter == null) {
            return false;
        }
        try {
            return AdapterActivation.atLateLoad(adapter,
                    new ForgeEnvironment(a -> EarlyConfigRead.adapterEnabled(Loader.instance().getConfigDir(), a)));
        } catch (RuntimeException | LinkageError e) {
            // Never stop the game from loading: the adapter stays off and says why.
            AdapterActivation.lateLoadFailed(adapter, e);
            return false;
        }
    }
}
