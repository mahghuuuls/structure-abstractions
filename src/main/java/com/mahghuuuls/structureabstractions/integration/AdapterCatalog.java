package com.mahghuuuls.structureabstractions.integration;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import javax.annotation.Nullable;

import com.mahghuuuls.structureabstractions.integration.ancientwarfare.AncientWarfareAdapter;
import com.mahghuuuls.structureabstractions.integration.betternether.BetterNetherAdapter;
import com.mahghuuuls.structureabstractions.integration.biomesoplenty.BiomesOPlentyAdapter;
import com.mahghuuuls.structureabstractions.integration.castle.CastleAdapter;
import com.mahghuuuls.structureabstractions.integration.chocolatequest.ChocolateQuestAdapter;
import com.mahghuuuls.structureabstractions.integration.doomlike.DoomlikeAdapter;
import com.mahghuuuls.structureabstractions.integration.dungeonadditions.DungeonAdditionsAdapter;
import com.mahghuuuls.structureabstractions.integration.dungeons2.DungeonsAdapter;
import com.mahghuuuls.structureabstractions.integration.endexpansion.EndExpansionAdapter;
import com.mahghuuuls.structureabstractions.integration.iceandfire.IceAndFireAdapter;
import com.mahghuuuls.structureabstractions.integration.natura.NaturaAdapter;
import com.mahghuuuls.structureabstractions.integration.netherbackport.NetherBackportAdapter;
import com.mahghuuuls.structureabstractions.integration.recurrentcomplex.RecurrentComplexAdapter;
import com.mahghuuuls.structureabstractions.integration.rexs.RexsAdapter;
import com.mahghuuuls.structureabstractions.integration.rtg.RtgAdapter;

/** Every adapter this release ships, in a fixed order. A new adapter adds one line here. */
public final class AdapterCatalog {

    private static final List<Adapter> ALL = Collections.unmodifiableList(Arrays.asList(
            RexsAdapter.ADAPTER,
            DungeonsAdapter.ADAPTER,
            AncientWarfareAdapter.ADAPTER,
            CastleAdapter.ADAPTER,
            ChocolateQuestAdapter.ADAPTER,
            DoomlikeAdapter.ADAPTER,
            RecurrentComplexAdapter.ADAPTER,
            IceAndFireAdapter.ADAPTER,
            NaturaAdapter.ADAPTER,
            BetterNetherAdapter.ADAPTER,
            NetherBackportAdapter.ADAPTER,
            EndExpansionAdapter.ADAPTER,
            DungeonAdditionsAdapter.ADAPTER,
            RtgAdapter.ADAPTER,
            BiomesOPlentyAdapter.ADAPTER));

    private AdapterCatalog() {
    }

    public static List<Adapter> all() {
        return ALL;
    }

    @Nullable
    static Adapter byMixinConfig(String config) {
        for (Adapter a : ALL) {
            if (config.equals(a.mixinConfig())) {
                return a;
            }
        }
        return null;
    }
}
