package com.mahghuuuls.structureabstractions.command;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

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

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.BlockPos;

import org.junit.jupiter.api.Test;

/** The operator's list of the keys mods used. */
class RequestListTest {

    private static final ResourceLocation HOUSE = new ResourceLocation("test:house");

    private final PlacementLedger ledger = LedgerTestAccess.ledgerForRequests(0);

    private Placement requested(String key, int x) {
        return ledger.reserve(new Candidate(HOUSE, HOUSE, 0, x, 60, 3, Rotation.CLOCKWISE_90, VolumeSet.of(Box.ofSize(x, 60, 3, 9, 8, 9)),
                VolumeSet.empty(), Collections.<Box>emptyList(), VolumeSet.empty(), SpacingRule.of(0, null, Collections.<String>emptySet()), false,
                OccurrenceLimit.UNLIMITED).requested(key, Collections.<Marker>emptyList(), new BlockPos(x + 8, 67, 11))).placement();
    }

    @Test
    void eachKeyIsShownWithItsAnswer() {
        Placement finished = requested("mymod:a house", 0);
        ledger.setState(finished, PlacementState.COMPLETED, "");
        Placement lost = requested("mymod:b", 100);
        LedgerTestAccess.openAgain(ledger, false);
        ledger.setState(finished, PlacementState.COMPLETED, "");
        List<String> lines = RootCommand.requestLines(0, Arrays.asList(finished, lost), 1);
        assertEquals("2 key(s) used in dimension 0, oldest first:", lines.get(0));
        assertEquals("key mymod:a house: completed: placement #" + finished.id() + " | test:house at anchor 0 60 3 rotation 90 (east)", lines.get(1));
        assertTrue(lines.get(2).startsWith("key mymod:b: unresolved: placement #" + lost.id()), lines.get(2));
        assertEquals(3, lines.size());
    }

    @Test
    void everyKeyIsOnOnePage() {
        List<Placement> many = new ArrayList<>();
        for (int i = 0; i < 120; i++) {
            many.add(requested("k" + i, i * 10));
        }
        List<String> seen = new ArrayList<>();
        for (int page = 1; page <= 3; page++) {
            List<String> lines = RootCommand.requestLines(0, many, page);
            assertEquals("120 key(s) used in dimension 0, oldest first, page " + page + " of 3:", lines.get(0));
            seen.addAll(lines.subList(1, lines.size()));
        }
        assertEquals(120, seen.size());
        for (int i = 0; i < 120; i++) {
            assertTrue(seen.get(i).startsWith("key k" + i + ": "), seen.get(i));
        }
        assertEquals(RootCommand.requestLines(0, many, 3), RootCommand.requestLines(0, many, 99), "a page after the last is the last");
        assertEquals(Collections.singletonList("0 key(s) used in dimension 0, oldest first:"), RootCommand.requestLines(0, Collections.<Placement>emptyList(), 1));
    }
}
