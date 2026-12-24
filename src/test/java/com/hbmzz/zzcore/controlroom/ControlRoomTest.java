package com.hbmzz.zzcore.controlroom;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class ControlRoomTest {

    @Test
    public void registryIsConfigDriven() {
        ControlRoom room = new ControlRoom(Arrays.asList("nodeA", "nodeB"));
        assertEquals(2, room.nodeCount());
        assertTrue(room.hasNode("nodeA"));
        assertFalse(room.hasNode("nodeC"));
    }

    @Test
    public void emptyRegistryIsLegalButNotShippable() {
        ControlRoom room = new ControlRoom(Collections.<String>emptyList());
        assertEquals(0, room.nodeCount());
        // baseline validation catches the "config not delivered" state
        try {
            room.validateAgainstBaseline(1);
            throw new AssertionError("expected IllegalArgumentException");
        } catch (IllegalArgumentException expected) {
            // ok
        }
    }

    @Test
    public void baselineIsCallerSuppliedNotHardcoded() {
        ControlRoom room = new ControlRoom(Arrays.asList("a", "b", "c"));
        // passes at exactly the baseline
        room.validateAgainstBaseline(3);
        // fails below it
        try {
            room.validateAgainstBaseline(4);
            throw new AssertionError("expected IllegalArgumentException");
        } catch (IllegalArgumentException expected) {
            // ok
        }
        // a smaller baseline passes — the number comes from the caller
        room.validateAgainstBaseline(2);
    }

    @Test(expected = IllegalArgumentException.class)
    public void negativeBaselineRejected() {
        new ControlRoom(Collections.<String>emptyList()).validateAgainstBaseline(-1);
    }

    @Test(expected = IllegalArgumentException.class)
    public void nullNodeListRejected() {
        new ControlRoom(null);
    }

    @Test
    public void registryIsImmutable() {
        ControlRoom room = new ControlRoom(Arrays.asList("x"));
        try {
            room.nodeNames().add("y");
            throw new AssertionError("expected UnsupportedOperationException");
        } catch (UnsupportedOperationException expected) {
            // ok
        }
    }
}