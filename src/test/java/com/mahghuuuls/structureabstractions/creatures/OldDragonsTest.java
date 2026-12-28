package com.mahghuuuls.structureabstractions.creatures;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

public class OldDragonsTest {

    public static class Known {
        public int getAgeInTicks() {
            return 0;
        }

        public void setAgeInTicks(int age) {
        }
    }

    public static class OtherAge {
        public long getAgeInTicks() {
            return 0;
        }

        public void setAgeInTicks(int age) {
        }
    }

    private static List<String> warnings(String dragonClass, boolean on) {
        List<String> out = new ArrayList<>();
        assertEquals(on, new OldDragons(dragonClass, out::add).isOn());
        return out;
    }

    @Test
    void saysNothingWithoutTheModAndWithAKnownOne() {
        assertEquals(new ArrayList<>(), warnings(null, false));
        assertEquals(new ArrayList<>(), warnings(Known.class.getName(), true));
    }

    @Test
    void anUnknownVersionTurnsTheRuleOffWithOneLine() {
        for (String c : new String[] { OtherAge.class.getName(), Object.class.getName(), "not.there.Dragon" }) {
            List<String> w = warnings(c, false);
            assertEquals(1, w.size());
            assertTrue(w.get(0).contains("Ice and Fire"));
        }
    }
}
