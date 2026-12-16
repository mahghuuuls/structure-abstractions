package com.mahghuuuls.structureabstractions.generation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Collections;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.mahghuuuls.structureabstractions.api.MarkerPosition;
import com.mahghuuuls.structureabstractions.api.PlacementAnswer;
import com.mahghuuuls.structureabstractions.api.PlacementAnswer.Status;
import com.mahghuuuls.structureabstractions.definition.Marker;
import com.mahghuuuls.structureabstractions.geometry.Box;
import com.mahghuuuls.structureabstractions.geometry.Rotation;
import com.mahghuuuls.structureabstractions.geometry.VolumeSet;
import com.mahghuuuls.structureabstractions.ledger.Candidate;
import com.mahghuuuls.structureabstractions.ledger.LedgerTestAccess;
import com.mahghuuuls.structureabstractions.ledger.OccurrenceLimit;
import com.mahghuuuls.structureabstractions.ledger.Placement;
import com.mahghuuuls.structureabstractions.ledger.PlacementLedger;
import com.mahghuuuls.structureabstractions.ledger.PlacementState;
import com.mahghuuuls.structureabstractions.ledger.SpacingRule;

import net.minecraft.util.EnumFacing;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.BlockPos;

/** What a saved record of a request is answered with, and which keys are allowed. */
class RequestServiceTest {

    private static final ResourceLocation HOUSE = new ResourceLocation("test:house");

    private final PlacementLedger ledger = LedgerTestAccess.ledgerForRequests(0);

    private Placement requested() {
        List<Marker> markers = Collections.singletonList(new Marker("spawn", 4, 61, 5, Marker.facingIndexOf("east")));
        return ledger.reserve(new Candidate(HOUSE, HOUSE, 0, 2, 60, 3, Rotation.CLOCKWISE_90, VolumeSet.of(Box.ofSize(2, 60, 3, 9, 8, 9)),
                VolumeSet.empty(), Collections.<Box>emptyList(), VolumeSet.empty(), SpacingRule.of(0, null, Collections.<String>emptySet()), false,
                OccurrenceLimit.UNLIMITED).requested("a", markers, new BlockPos(10, 69, 12))).placement();
    }

    @Test
    void aFinishedBuildIsCompletedWithItsMarkers() {
        Placement p = requested();
        ledger.setState(p, PlacementState.COMPLETED, "");
        PlacementAnswer answer = RequestService.answer(p);
        assertEquals(Status.COMPLETED, answer.status());
        assertEquals(new BlockPos(2, 60, 3), answer.placement().anchor());
        assertEquals(new BlockPos(10, 69, 12), answer.placement().highestCorner());
        assertEquals(net.minecraft.util.Rotation.CLOCKWISE_90, answer.placement().rotation());
        assertTrue(answer.placement().completed());
        MarkerPosition marker = answer.markers().get(0);
        assertEquals("spawn", marker.name());
        assertEquals(new BlockPos(4, 61, 5), marker.pos());
        assertEquals(EnumFacing.EAST, marker.facing());
    }

    @Test
    void theAnswerDoesNotChangeWithThePlacementLater() {
        Placement p = requested();
        PlacementAnswer before = RequestService.answer(p);
        ledger.setState(p, PlacementState.COMPLETED, "");
        assertEquals(Status.UNRESOLVED, before.status());
        assertFalse(before.placement().completed());
        assertEquals(0, before.placement().partsBuilt());
    }

    @Test
    void anUnfinishedOrSuspendedBuildIsNeverCompleted() {
        Placement p = requested();
        assertEquals(Status.UNRESOLVED, RequestService.answer(p).status());
        ledger.setState(p, PlacementState.UNDER_CONSTRUCTION, "");
        assertEquals(Status.UNRESOLVED, RequestService.answer(p).status());
        ledger.setState(p, PlacementState.SUSPENDED, "access obstructed");
        PlacementAnswer suspended = RequestService.answer(p);
        assertEquals(Status.SUSPENDED, suspended.status());
        assertTrue(suspended.text().contains("access obstructed"), suspended.text());
        assertTrue(suspended.markers().isEmpty());
        ledger.release(p);
        PlacementAnswer released = RequestService.answer(p);
        assertEquals(Status.SUSPENDED, released.status(), "a release does not change what became of the key");
        assertTrue(released.text().contains("access obstructed") && released.text().contains("released"), released.text());
    }

    @Test
    void aRecordNobodyVouchesForStaysUnresolvedUntilItsBuildFinishes() {
        Placement p = requested();
        LedgerTestAccess.openAgain(ledger, false);
        assertEquals(PlacementState.SUSPENDED, p.state());
        assertEquals(Status.UNRESOLVED, RequestService.answer(p).status());
        ledger.setState(p, PlacementState.SUSPENDED, "interrupted");
        assertEquals(Status.UNRESOLVED, RequestService.answer(p).status(), "a retry that was refused says nothing new");
        ledger.setState(p, PlacementState.COMPLETED, "");
        assertEquals(Status.COMPLETED, RequestService.answer(p).status(), "an operator's retry finished it");
    }

    @Test
    void aPausedBuildIsUnresolvedAndSaysThatItIsPaused() {
        Placement p = requested();
        ledger.setState(p, PlacementState.UNDER_CONSTRUCTION, "");
        assertFalse(RequestService.answer(p).text().contains("paused"), RequestService.answer(p).text());
        ledger.setProgress(p, "HALFWAY", 1);
        assertEquals(Status.UNRESOLVED, RequestService.answer(p).status());
        assertTrue(RequestService.answer(p).text().contains("paused"), RequestService.answer(p).text());
    }

    @Test
    void anUnresolvedPlacementStaysUnresolvedAfterItsRelease() {
        Placement p = requested();
        LedgerTestAccess.openAgain(ledger, false);
        ledger.release(p);
        assertEquals(Status.UNRESOLVED, RequestService.answer(p).status());
    }

    @Test
    void keysHaveOneToTwoHundredCharactersAndNoControlCharacter() {
        assertNull(RequestService.wrongKey("originhouse:first house é"));
        assertNull(RequestService.wrongKey(repeat('k', 200)));
        assertNotNull(RequestService.wrongKey(repeat('k', 201)));
        assertNotNull(RequestService.wrongKey(""));
        assertNotNull(RequestService.wrongKey(null));
        assertNotNull(RequestService.wrongKey("a\nb"));
        assertNotNull(RequestService.wrongKey("a\u007f"));
    }

    private static String repeat(char c, int times) {
        char[] all = new char[times];
        java.util.Arrays.fill(all, c);
        return new String(all);
    }

    @Test
    void onlyTheStatusesOfAStartedBuildUseUpTheKey() {
        for (Status s : Status.values()) {
            assertEquals(s == Status.COMPLETED || s == Status.SUSPENDED || s == Status.UNRESOLVED, s.keyUsed(), s.name());
        }
    }
}
