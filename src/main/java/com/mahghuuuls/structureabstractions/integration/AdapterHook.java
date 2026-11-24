package com.mahghuuuls.structureabstractions.integration;

import java.util.Collections;
import java.util.List;
import java.util.function.Supplier;

import javax.annotation.Nullable;

import com.mahghuuuls.structureabstractions.geometry.Box;
import com.mahghuuuls.structureabstractions.ledger.ExternalStructureGate;

import net.minecraft.world.World;

/**
 * The steps every adapter hook takes, in one place: act only while the adapter is active, ask
 * the gate once for the external structure, report the decision, and turn the adapter off on
 * any error so its mod goes on unchanged. An adapter's hook supplies only the translation from
 * its mod's data to a {@link Request}.
 */
public final class AdapterHook {

    /** What a hook asks the gate about one external structure. */
    public static final class Request {
        final String key;
        final Box envelope;
        final List<Box> entrances;

        /**
         * @param key       stable for this structure across calls and restarts
         * @param envelope  every block the structure may write
         * @param entrances known entrance approaches to keep free, or an empty list
         */
        public Request(String key, Box envelope, List<Box> entrances) {
            this.key = key;
            this.envelope = envelope;
            this.entrances = Collections.unmodifiableList(entrances);
        }
    }

    /** Builds the request from the external mod's data, or null when there is nothing to decide. */
    @FunctionalInterface
    public interface Translation {
        @Nullable
        Request request();
    }

    /** The gate's decision call; a test can stand in for it. */
    @FunctionalInterface
    interface Decider {
        ExternalStructureGate.Result decide(String adapter, String key, Box envelope, List<Box> entrances);
    }

    private AdapterHook() {
    }

    /**
     * Returns true when the external structure must not generate.
     *
     * @param input what the hook is handling, for the WARN line if it fails, such as the structure and its position
     */
    public static boolean cancel(World world, String adapter, Supplier<String> input, Translation translation) {
        return cancel(() -> world, adapter, input, translation);
    }

    /**
     * The same, for a hook that has to read the world out of its mod's data: reading it is inside
     * the guard, so an error there also turns the adapter off and lets the structure generate.
     */
    public static boolean cancel(Supplier<World> world, String adapter, Supplier<String> input, Translation translation) {
        return cancel(adapter, input, translation, () -> {
            World w = world.get();
            if (w.isRemote) {
                // A client world places nothing for the library to protect.
                return null;
            }
            ExternalStructureGate gate = ExternalStructureGate.of(w);
            return gate == null ? null : gate::decide;
        });
    }

    static boolean cancel(String adapter, Supplier<String> input, Translation translation, Supplier<Decider> gate) {
        if (!AdapterRegistry.active(adapter)) {
            return false;
        }
        try {
            AdapterRegistry.checkDeveloperFailure(adapter);
            Decider decider = gate.get();
            if (decider == null) {
                // A client world, or placement records that cannot be read: the library approves nothing here, so it has nothing to protect.
                return false;
            }
            Request request = translation.request();
            if (request == null) {
                return false;
            }
            ExternalStructureGate.Result result = decider.decide(adapter, request.key, request.envelope, request.entrances);
            AdapterRegistry.decided(adapter, request.key, result);
            return result.decision == ExternalStructureGate.Decision.CANCEL;
        } catch (RuntimeException | LinkageError e) {
            AdapterRegistry.failed(adapter, input.get(), e);
            return false;
        }
    }
}
