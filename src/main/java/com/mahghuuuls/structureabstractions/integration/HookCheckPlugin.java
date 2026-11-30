package com.mahghuuuls.structureabstractions.integration;

import java.util.Collections;
import java.util.List;
import java.util.Set;

import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

/**
 * The Mixin configuration plugin every adapter configuration names. It changes nothing Mixin
 * does: after each Mixin is applied to a target class, it records which of the Mixin's handlers
 * the transformed class calls, for {@link HookCheck}. Because the configurations ask for no
 * injection to be required, a handler whose target code is gone is skipped by Mixin without a
 * log line; this record is how the library knows.
 */
public final class HookCheckPlugin implements IMixinConfigPlugin {

    @Override
    public void onLoad(String mixinPackage) {
    }

    @Override
    public String getRefMapperConfig() {
        return null;
    }

    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        return true;
    }

    @Override
    public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {
    }

    @Override
    public List<String> getMixins() {
        return null;
    }

    @Override
    public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
    }

    @Override
    public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
        List<String> unattached;
        try {
            unattached = HookCheck.unattached(mixinInfo.getClassNode(0), targetClass);
        } catch (RuntimeException | LinkageError e) {
            // Never stop the game from loading: a Mixin that cannot be checked counts as not attached.
            unattached = Collections.singletonList("check failed: " + e);
        }
        HookCheck.applied(mixinClassName, targetClassName.replace('/', '.'), unattached);
    }
}
