package com.mahghuuuls.structureabstractions.integration;

import java.util.Collections;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

import javax.annotation.Nullable;

import com.mahghuuuls.structureabstractions.geometry.Box;
import com.mahghuuuls.structureabstractions.ledger.ExternalStructureGate;

import net.minecraft.util.math.BlockPos;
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
        final boolean checkOnly;

        /**
         * @param key       stable for this structure across calls and restarts
         * @param envelope  every block the structure may write
         * @param entrances known entrance approaches to keep free, or an empty list
         */
        public Request(String key, Box envelope, List<Box> entrances) {
            this(key, envelope, entrances, false);
        }

        private Request(String key, Box envelope, List<Box> entrances, boolean checkOnly) {
            this.key = key;
            this.envelope = envelope;
            this.entrances = Collections.unmodifiableList(entrances);
            this.checkOnly = checkOnly;
        }

        /**
         * A small feature this call only checks: it is cancelled only where it would meet a
         * library placement ({@link ExternalStructureGate#check}) and is never recorded, such as a
         * tree a mod grows in place of vanilla nature.
         */
        public static Request checkOnly(String key, Box envelope) {
            return new Request(key, envelope, Collections.<Box>emptyList(), true);
        }
    }

    /** Builds the request from the external mod's data, or null when there is nothing to decide. */
    @FunctionalInterface
    public interface Translation {
        @Nullable
        Request request();
    }

    /** Which gate call a hook makes. */
    enum Call {
        /** {@link ExternalStructureGate#decide}: cancel or record. */
        DECIDE,
        /** {@link ExternalStructureGate#record}: record, never cancel. */
        RECORD,
        /** {@link ExternalStructureGate#check}: cancel on a clash, never record. */
        CHECK,
        /** {@link ExternalStructureGate#replace}: the built extent of a structure decided proceed. */
        REPLACE
    }

    /** The gate's calls; a test can stand in for them. */
    @FunctionalInterface
    interface Decider {
        ExternalStructureGate.Result decide(Call call, String adapter, String key, Box envelope, List<Box> entrances);
    }

    private AdapterHook() {
    }

    /**
     * True while the adapter's hooks may act. Every hook entry point asks this first, before it
     * reads anything of the supported mod, so a hook that attached to a build whose other hooks
     * did not attach (an adapter that is off) does nothing at all.
     */
    public static boolean active(String adapter) {
        return AdapterRegistry.active(adapter);
    }

    /**
     * Returns true when the external structure must not generate. A check-only request
     * ({@link Request#checkOnly}) is only checked.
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
        return run(adapter, input, translation, Call.DECIDE, gate(world));
    }

    /**
     * Records an external structure its mod builds without asking first, so it cannot be
     * cancelled ({@link ExternalStructureGate#record}). The same steps as {@link #cancel}: only
     * while the adapter is active, the decision reported, and any error turns the adapter off. A
     * check-only request ({@link Request#checkOnly}) is not recorded.
     */
    public static void record(World world, String adapter, Supplier<String> input, Translation translation) {
        run(adapter, input, translation, Call.RECORD, gate(() -> world));
    }

    /**
     * After an external structure decided on its largest possible size is built: replaces its
     * recorded envelope with the one it really wrote ({@link ExternalStructureGate#replace}). The
     * same steps as {@link #cancel}; a structure with no saved proceed is left alone.
     */
    public static void replace(World world, String adapter, Supplier<String> input, Translation translation) {
        run(adapter, input, translation, Call.REPLACE, gate(() -> world));
    }

    /** Whether the library keeps lakes and springs out of a chunk. */
    @FunctionalInterface
    public interface LiquidShield {
        boolean shielded(World world, int chunkX, int chunkZ);
    }

    private static volatile LiquidShield liquidShield = (world, chunkX, chunkZ) -> {
        throw new IllegalStateException("the library has not told its rule for lakes and springs");
    };

    /** Tells the adapters what the library asks for the game's own lakes and springs. */
    public static void keepLiquidOutWhere(LiquidShield shield) {
        liquidShield = shield;
    }

    /**
     * Whether a mod's own lakes or springs must stay away from a chunk: the question the library
     * asks for the game's, inside the guard of {@link #cancel}. Nothing is recorded, counted or
     * logged for each chunk; an error turns the adapter off and lets them generate.
     *
     * @param what what the mod is about to make, for the WARN line if the question fails
     */
    public static boolean keepLiquidOut(World world, String adapter, String what, int chunkX, int chunkZ) {
        return keepOut(adapter, () -> what + " of chunk " + chunkX + " " + chunkZ, () -> liquidShield.shielded(world, chunkX, chunkZ));
    }

    /** Whether one of these blocks is the ground of a placement, which later generation must leave alone. */
    @FunctionalInterface
    public interface GroundShield {
        boolean holds(World world, Box blocks);
    }

    private static volatile GroundShield groundShield = (world, blocks) -> {
        throw new IllegalStateException("the library has not told its rule for the ground of placements");
    };

    /** Tells the adapters which blocks are the ground of a placement. */
    public static void keepGroundWhere(GroundShield shield) {
        groundShield = shield;
    }

    /**
     * Whether a mod that shapes its land must leave a block, and those below it down to a depth, as
     * they are, inside the guard of {@link #cancel}. Nothing is recorded, counted or logged for each
     * column; an error turns the adapter off and lets the mod go on.
     *
     * @param top   the highest of the blocks
     * @param depth how many blocks, 1 for the highest alone
     */
    public static boolean keepGround(World world, String adapter, BlockPos top, int depth) {
        return keepOut(adapter, () -> "ground at " + top.getX() + " " + top.getY() + " " + top.getZ(),
                () -> groundShield.holds(world, Box.between(top.getX(), top.getY() - depth + 1, top.getZ(), top.getX(), top.getY(), top.getZ())));
    }

    static boolean keepOut(String adapter, Supplier<String> input, BooleanSupplier shielded) {
        if (!AdapterRegistry.active(adapter)) {
            return false;
        }
        try {
            AdapterRegistry.checkDeveloperFailure(adapter);
            return shielded.getAsBoolean();
        } catch (RuntimeException | LinkageError e) {
            AdapterRegistry.failed(adapter, input.get(), e);
            return false;
        }
    }

    private static Supplier<Decider> gate(Supplier<World> world) {
        return () -> {
            World w = world.get();
            if (w.isRemote) {
                // A client world places nothing for the library to protect.
                return null;
            }
            ExternalStructureGate gate = ExternalStructureGate.of(w);
            if (gate == null) {
                return null;
            }
            return (call, adapter, key, envelope, entrances) -> {
                switch (call) {
                    case RECORD:
                        return gate.record(adapter, key, envelope, entrances);
                    case CHECK:
                        return gate.check(adapter, key, envelope, entrances);
                    case REPLACE:
                        return gate.replace(adapter, key, envelope, entrances);
                    default:
                        return gate.decide(adapter, key, envelope, entrances);
                }
            };
        };
    }

    /** {@link #cancel} with a stand-in for the gate. */
    static boolean cancel(String adapter, Supplier<String> input, Translation translation, Supplier<Decider> gate) {
        return run(adapter, input, translation, Call.DECIDE, gate);
    }

    static boolean run(String adapter, Supplier<String> input, Translation translation, Call call, Supplier<Decider> gate) {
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
            if (request.checkOnly && call != Call.DECIDE) {
                return false;
            }
            ExternalStructureGate.Result result = decider.decide(request.checkOnly ? Call.CHECK : call, adapter, request.key, request.envelope, request.entrances);
            if (call == Call.REPLACE) {
                if (result.first) {
                    AdapterRegistry.replaced(adapter, request.key);
                }
                return false;
            }
            AdapterRegistry.decided(adapter, request.key, result);
            return result.decision == ExternalStructureGate.Decision.CANCEL;
        } catch (RuntimeException | LinkageError e) {
            AdapterRegistry.failed(adapter, input.get(), e);
            return false;
        }
    }
}
