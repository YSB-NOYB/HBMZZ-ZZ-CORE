package com.hbmzz.zzcore.event;

import org.junit.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * Guard tests on the event-name table. The point of this table is that
 * a rename is a one-place edit when the director's DFC / NTMCE ruling
 * lands, so the table must stay self-consistent.
 */
public class SessionEventsTest {

    @Test
    public void everyNameInTableIsKnown() {
        for (String name : SessionEvents.ALL) {
            assertTrue(name + " missing from isKnown", SessionEvents.isKnown(name));
        }
    }

    @Test
    public void tableHasNoDuplicates() {
        Set<String> seen = new HashSet<String>(SessionEvents.ALL);
        assertEquals("duplicate event name in table",
                SessionEvents.ALL.size(), seen.size());
    }

    @Test
    public void tableIsNotEmptyAndImmutable() {
        assertFalse(SessionEvents.ALL.isEmpty());
        try {
            SessionEvents.ALL.add("nope");
            throw new AssertionError("ALL must be unmodifiable");
        } catch (UnsupportedOperationException expected) {
            // good
        }
    }

    @Test
    public void unknownNameIsNotKnown() {
        assertFalse(SessionEvents.isKnown("dfc.forced_start.RENAMED"));
        assertFalse(SessionEvents.isKnown(""));
    }

    @Test
    public void namesCarryNoNumbers() {
        // guard: names are identifiers, not values. A number in a name
        // means a tuned parameter leaked into the naming layer.
        for (String name : (List<String>) SessionEvents.ALL) {
            for (char c : name.toCharArray()) {
                assertFalse("digit in event name: " + name,
                        c >= '0' && c <= '9');
            }
        }
    }

    @Test
    public void everyNameIsLowerCaseDotted() {
        for (String name : SessionEvents.ALL) {
            assertTrue(name + " is not lowercase dotted",
                    name.equals(name.toLowerCase()) && name.indexOf('.') > 0);
        }
    }
}