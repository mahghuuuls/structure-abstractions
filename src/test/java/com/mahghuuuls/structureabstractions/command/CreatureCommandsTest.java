package com.mahghuuuls.structureabstractions.command;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.Collections;

import net.minecraft.command.CommandException;

import org.junit.jupiter.api.Test;

/** What an operator types about creature places, as far as it needs no world. */
class CreatureCommandsTest {

    private final RootCommand command = new RootCommand(null, null, null, null, null, null, null, false, null, null);

    @Test
    void theCommandAndItsWordAreOffered() {
        assertEquals(Collections.singletonList("creatures"), command.getTabCompletions(null, null, new String[] {"cr"}, null));
        assertEquals(Collections.singletonList("stop"), command.getTabCompletions(null, null, new String[] {"creatures", ""}, null));
        assertEquals(Collections.emptyList(), command.getTabCompletions(null, null, new String[] {"creatures", "stop", ""}, null));
    }

    @Test
    void onlyNamesThatTheFileCanHoldAreTaken() throws CommandException {
        for (String good : Arrays.asList("guard", "guard_2", "a.b-c", "0")) {
            assertEquals(good, AuthoringCommands.word("A creature place is", good));
        }
        for (String bad : Arrays.asList("Guard", "boss!", "", "two words", String.join("", Collections.nCopies(65, "a")))) {
            CommandException e = assertThrows(CommandException.class, () -> AuthoringCommands.word("A creature place is", bad), bad);
            assertTrue(e.getMessage().startsWith("A creature place is named with lower-case letters"), e.getMessage());
        }
    }
}
