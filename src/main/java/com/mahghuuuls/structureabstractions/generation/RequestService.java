package com.mahghuuuls.structureabstractions.generation;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import javax.annotation.Nullable;

import com.mahghuuuls.structureabstractions.api.MarkerPosition;
import com.mahghuuuls.structureabstractions.api.PlacementAnswer;
import com.mahghuuuls.structureabstractions.api.PlacementAnswer.Status;
import com.mahghuuuls.structureabstractions.api.PlacementView;
import com.mahghuuuls.structureabstractions.api.RequiredChunks;
import com.mahghuuuls.structureabstractions.api.StructureAbstractionsApi;
import com.mahghuuuls.structureabstractions.api.TypeStatus;
import com.mahghuuuls.structureabstractions.definition.Assembly;
import com.mahghuuuls.structureabstractions.definition.DefinitionRegistry;
import com.mahghuuuls.structureabstractions.definition.Marker;
import com.mahghuuuls.structureabstractions.definition.Rotations;
import com.mahghuuuls.structureabstractions.definition.StructureType;
import com.mahghuuuls.structureabstractions.definition.Template;
import com.mahghuuuls.structureabstractions.diagnostics.DiagnosticLog;
import com.mahghuuuls.structureabstractions.diagnostics.GenerationStats;
import com.mahghuuuls.structureabstractions.ledger.Ledgers;
import com.mahghuuuls.structureabstractions.ledger.Placement;
import com.mahghuuuls.structureabstractions.ledger.PlacementLedger;
import com.mahghuuuls.structureabstractions.ledger.PlacementState;
import com.mahghuuuls.structureabstractions.ledger.RequestRecord;
import com.mahghuuuls.structureabstractions.ledger.RequestStore;

import net.minecraft.server.MinecraftServer;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.Rotation;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

/**
 * Answers the placement requests of other mods. It owns the order of one request and the only
 * translation of a saved record into an answer. The order:
 * <ol>
 * <li>the key's text is allowed;</li>
 * <li>the key is free, or the answer is that of a lookup, whatever else is asked;</li>
 * <li>the type is enabled, the rotation is allowed and the dimension's records can be read;</li>
 * <li>the template is not too big for a request at every spot;</li>
 * <li>every needed chunk is loaded and decorated, and the game decorates no chunk now;</li>
 * <li>the placement rules, the size with what this spot needs beside it, then the ledger, which saves the record before it reserves
 * ({@link CandidatePlanner});</li>
 * <li>the build.</li>
 * </ol>
 * Server thread only.
 */
public final class RequestService implements StructureAbstractionsApi.Provider {

    static final int LONGEST_KEY = 200;

    /** The reason of a placement whose build ended in an error of the game or of another mod's block. */
    static final String BUILD_FAILED = "error while building";

    private final DefinitionRegistry definitions;
    private final CandidatePlanner planner;
    private final ServerRunRules rules;
    private final GenerationStats stats;
    private final DiagnosticLog log;

    public RequestService(DefinitionRegistry definitions, CandidatePlanner planner, ServerRunRules rules, GenerationStats stats, DiagnosticLog log) {
        this.rules = rules;
        this.definitions = definitions;
        this.planner = planner;
        this.stats = stats;
        this.log = log;
    }

    @Override
    public TypeStatus typeStatus(ResourceLocation type) {
        StructureType known = type == null ? null : definitions.get(type);
        if (known == null) {
            return TypeStatus.notRegistered();
        }
        List<String> against = rules.against(known);
        return TypeStatus.registered(against, known.spec().placementMode(), known.tooBigForRequest(), against.isEmpty() ? known.largestSide() : 0);
    }

    @Override
    public Map<ResourceLocation, List<MarkerPosition>> templateMarkers(ResourceLocation type) {
        StructureType known = type == null ? null : definitions.get(type);
        Map<ResourceLocation, List<MarkerPosition>> out = new LinkedHashMap<>();
        for (Template template : known == null || !rules.mayPlace(known) ? Collections.<Template>emptyList() : known.files()) {
            // One name can stand for a file in a jar and one of a pack maker.
            List<MarkerPosition> markers = out.containsKey(template.id()) ? new ArrayList<>(out.get(template.id())) : new ArrayList<>();
            for (Marker m : template.declarations().markers()) {
                markers.add(new MarkerPosition(m.name(), new BlockPos(m.x(), m.y(), m.z()), EnumFacing.byHorizontalIndex(m.facingIndex()), template.id(), 0));
            }
            out.put(template.id(), Collections.unmodifiableList(markers));
        }
        return Collections.unmodifiableMap(out);
    }

    @Nullable
    @Override
    public RequiredChunks requiredChunks(ResourceLocation type, int anchorX, int anchorZ, Rotation rotation) {
        StructureType known = type == null ? null : definitions.get(type);
        if (known == null || rotation == null || CandidatePlanner.notPlaceable(known, rules.against(known), Rotations.fromMinecraft(rotation)) != null) {
            return null;
        }
        return NeededChunks.of(known, anchorX, anchorZ, Rotations.fromMinecraft(rotation));
    }

    @Override
    public PlacementAnswer lookup(World world, String key) {
        checkCaller(world);
        String wrong = wrongKey(key);
        if (wrong != null) {
            return PlacementAnswer.of(Status.ERROR, wrong);
        }
        PlacementAnswer known = known(Ledgers.requests(world), world.provider.getDimension(), key);
        return known != null ? known : PlacementAnswer.of(Status.NOT_FOUND, "no build ever started under this key in dimension "
                + world.provider.getDimension());
    }

    @Override
    public PlacementAnswer request(World world, ResourceLocation type, int anchorX, int anchorZ, Rotation rotation, String key) {
        checkCaller(world);
        String wrong = wrongKey(key);
        PlacementAnswer answer = wrong != null ? PlacementAnswer.of(Status.ERROR, wrong)
                : answer(world, type, anchorX, anchorZ, rotation, key);
        log.request(wrong != null ? "(not allowed)" : key, String.valueOf(type), world.provider.getDimension(), anchorX, anchorZ,
                rotation == null ? "none given" : Rotations.fromMinecraft(rotation).label(), answer);
        return answer;
    }

    private PlacementAnswer answer(World world, @Nullable ResourceLocation typeId, int anchorX, int anchorZ, @Nullable Rotation rotation, String key) {
        RequestStore requests = Ledgers.requests(world);
        PlacementAnswer known = known(requests, world.provider.getDimension(), key);
        if (known != null) {
            return known;
        }
        StructureType type = typeId == null ? null : definitions.get(typeId);
        if (type == null) {
            return PlacementAnswer.of(Status.ERROR, "structure type " + typeId + " is not registered");
        }
        if (rotation == null) {
            return PlacementAnswer.of(Status.ERROR, "no rotation was given");
        }
        String notPlaceable = CandidatePlanner.notPlaceable(type, rules.against(world, type), Rotations.fromMinecraft(rotation));
        if (notPlaceable != null) {
            return PlacementAnswer.of(Status.ERROR, notPlaceable);
        }
        PlacementLedger ledger = Ledgers.of(world);
        if (ledger == null) {
            return PlacementAnswer.of(Status.ERROR, "the saved placement data cannot be read: " + Ledgers.unreadableReason(world));
        }
        CandidatePlanner.Outcome outcome;
        try {
            outcome = planner.decideRequest(world, ledger, type, anchorX, anchorZ, Rotations.fromMinecraft(rotation), key);
        } catch (RuntimeException | LinkageError e) {
            // Nothing was reserved: the reservation is the last step, and what follows it cannot fail.
            log.requestFailed(key, type.id(), "its checks failed; nothing was built", e);
            return PlacementAnswer.of(Status.ERROR, "the checks of the spot failed: " + e);
        }
        if (outcome.needed != null) {
            return PlacementAnswer.notReady(outcome.needed, outcome.notAttempted);
        }
        if (outcome.notAttempted != null) {
            return PlacementAnswer.of(Status.ERROR, outcome.notAttempted);
        }
        if (outcome.reason != null) {
            return PlacementAnswer.rejected(outcome.reason, outcome.reason.displayName() + (outcome.detail == null ? "" : " (" + outcome.detail + ")"));
        }
        build(world, ledger, type, outcome, key);
        return answer(outcome.placement);
    }

    /** Builds the reserved placement. An error of a block or of the game suspends it; a finished build stays finished. */
    private void build(World world, PlacementLedger ledger, StructureType type, CandidatePlanner.Outcome outcome, String key) {
        Placement p = outcome.placement;
        try {
            planner.buildNow(world, ledger, type, outcome);
        } catch (RuntimeException | LinkageError e) {
            if (underConstruction(p)) {
                ledger.setState(p, PlacementState.SUSPENDED, BUILD_FAILED);
                stats.suspended(p.dimension(), p.id());
            }
            log.requestFailed(key, type.id(), "placement #" + p.id() + " is " + (p.completed() ? "complete, but a later step failed"
                    : "suspended (" + p.stateReason() + ")"), e);
        }
    }

    /** The answer the save gives for the key, or null when the key is free. */
    @Nullable
    private static PlacementAnswer known(RequestStore requests, int dimension, String key) {
        if (requests.unreadableReason() != null) {
            return PlacementAnswer.of(Status.UNRESOLVED, "the saved keys cannot be read, so nothing is built: " + requests.unreadableReason());
        }
        Placement p = requests.get(dimension, key);
        return p == null ? null : answer(p);
    }

    /** What a lookup says about a placement that was requested. */
    public static PlacementAnswer answer(Placement p) {
        RequestRecord record = p.request();
        PlacementView facts = new Facts(p);
        String name = "placement #" + p.id();
        if (p.completed() && record.sure()) {
            List<MarkerPosition> markers = new ArrayList<>();
            for (Marker m : record.markers()) {
                Assembly.MarkerName marker = p.markerName(m.name());
                markers.add(new MarkerPosition(marker.name, new BlockPos(m.x(), m.y(), m.z()), EnumFacing.byHorizontalIndex(m.facingIndex()), marker.piece, marker.copy));
            }
            return PlacementAnswer.about(Status.COMPLETED, name, facts, markers);
        }
        boolean released = p.state() == PlacementState.RELEASED;
        String end = released ? "; an operator released it since" : "";
        if (record.unresolved() || !released && p.state() != PlacementState.SUSPENDED) {
            return PlacementAnswer.about(Status.UNRESOLVED, name + (underConstruction(p) ? PlacementBuilder.paused(p)
                    ? " is not finished: its build is paused by the developer pause points" : " is not finished"
                    : " was started and nothing shows that its build finished") + end, facts, Collections.<MarkerPosition>emptyList());
        }
        return PlacementAnswer.about(Status.SUSPENDED, name + " was suspended: " + (released ? record.reasonBeforeRelease() : p.stateReason()) + end,
                facts, Collections.<MarkerPosition>emptyList());
    }

    private static boolean underConstruction(Placement p) {
        return p.state() == PlacementState.APPROVED || p.state() == PlacementState.UNDER_CONSTRUCTION;
    }

    /** Why the key's text is not allowed, or null. */
    @Nullable
    static String wrongKey(@Nullable String key) {
        if (key == null || key.isEmpty()) {
            return "the key is empty";
        }
        if (key.length() > LONGEST_KEY) {
            return "the key has " + key.length() + " characters; the most is " + LONGEST_KEY;
        }
        for (int i = 0; i < key.length(); i++) {
            if (Character.isISOControl(key.charAt(i))) {
                return "the key has a control character at position " + (i + 1);
            }
        }
        return null;
    }

    private static void checkCaller(World world) {
        MinecraftServer server = world == null || world.isRemote ? null : world.getMinecraftServer();
        if (server == null) {
            throw new IllegalStateException("a placement request needs a server world");
        }
        if (!server.isCallingFromMinecraftThread()) {
            throw new IllegalStateException("placement requests and lookups belong on the server thread, not on " + Thread.currentThread().getName());
        }
    }

    /** A placement's facts at the time of an answer. */
    private static final class Facts implements PlacementView {
        private final long id;
        private final ResourceLocation type;
        private final ResourceLocation template;
        private final int dimension;
        private final BlockPos anchor;
        private final BlockPos highestCorner;
        private final Rotation rotation;
        private final boolean completed;
        private final int partsBuilt;
        private final int partsPending;

        Facts(Placement p) {
            id = p.id();
            type = p.structureType();
            template = p.template();
            dimension = p.dimension();
            anchor = p.anchor();
            highestCorner = p.request().highestCorner();
            rotation = p.rotation();
            completed = p.completed();
            partsBuilt = p.partsBuilt();
            partsPending = p.partsPending();
        }

        @Override
        public long id() {
            return id;
        }

        @Override
        public ResourceLocation structureType() {
            return type;
        }

        @Override
        public ResourceLocation template() {
            return template;
        }

        @Override
        public int dimension() {
            return dimension;
        }

        @Override
        public BlockPos anchor() {
            return anchor;
        }

        @Override
        public BlockPos highestCorner() {
            return highestCorner;
        }

        @Override
        public Rotation rotation() {
            return rotation;
        }

        @Override
        public boolean completed() {
            return completed;
        }

        @Override
        public int partsBuilt() {
            return partsBuilt;
        }

        @Override
        public int partsPending() {
            return partsPending;
        }
    }
}
