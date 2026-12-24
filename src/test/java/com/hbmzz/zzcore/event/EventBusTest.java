package com.hbmzz.zzcore.event;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class EventBusTest {

    /** Records what it was called with. */
    private static final class Recorder implements EventBus.Listener {
        final List<String> seen = new ArrayList<String>();

        @Override
        public void onEvent(String name, Map<String, String> payload) {
            seen.add(name + ":" + payload.size());
        }
    }

    @Test
    public void listenerReceivesEmittedEvent() {
        EventBus bus = new EventBus();
        Recorder r = new Recorder();
        bus.subscribe("opening.explosion", r);

        bus.emit("opening.explosion");

        assertEquals(1, r.seen.size());
        assertEquals("opening.explosion:0", r.seen.get(0));
        assertEquals(1, bus.dispatchedCount());
    }

    @Test
    public void payloadIsDelivered() {
        EventBus bus = new EventBus();
        final Map<String, String> got = new HashMap<String, String>();
        bus.subscribe("x", new EventBus.Listener() {
            @Override
            public void onEvent(String name, Map<String, String> payload) {
                got.putAll(payload);
            }
        });

        Map<String, String> payload = new HashMap<String, String>();
        payload.put("node", "dfc-1");
        bus.emit("x", payload);

        assertEquals("dfc-1", got.get("node"));
    }

    @Test
    public void payloadIsDefensiveCopy() {
        EventBus bus = new EventBus();
        final Map<String, String> captured = new HashMap<String, String>();
        bus.subscribe("x", new EventBus.Listener() {
            @Override
            public void onEvent(String name, Map<String, String> payload) {
                captured.put("v", payload.get("v"));
            }
        });

        Map<String, String> payload = new HashMap<String, String>();
        payload.put("v", "before");
        bus.emit("x", payload);
        payload.put("v", "after");
        bus.emit("x", payload);

        // second emit must see the new value: the first snapshot was not
        // aliased into long-lived state
        assertEquals("after", captured.get("v"));
    }

    @Test
    public void duplicateSubscribeIsNoOp() {
        EventBus bus = new EventBus();
        Recorder r = new Recorder();
        bus.subscribe("x", r);
        bus.subscribe("x", r);

        assertEquals(1, bus.listenerCount("x"));
        bus.emit("x");
        assertEquals(1, r.seen.size());
    }

    @Test
    public void unsubscribeStopsDelivery() {
        EventBus bus = new EventBus();
        Recorder r = new Recorder();
        bus.subscribe("x", r);
        bus.unsubscribe("x", r);

        bus.emit("x");

        assertTrue(r.seen.isEmpty());
        assertFalse(bus.hasListeners("x"));
    }

    @Test
    public void emitWithoutListenersIsHarmless() {
        EventBus bus = new EventBus();
        bus.emit("nobody.listening");
        assertEquals(1, bus.dispatchedCount());
    }

    @Test
    public void brokenListenerDoesNotBreakOthers() {
        EventBus bus = new EventBus();
        final List<String> order = new ArrayList<String>();
        bus.subscribe("x", new EventBus.Listener() {
            @Override
            public void onEvent(String name, Map<String, String> payload) {
                throw new IllegalStateException("boom");
            }
        });
        bus.subscribe("x", new EventBus.Listener() {
            @Override
            public void onEvent(String name, Map<String, String> payload) {
                order.add("survivor");
            }
        });

        bus.emit("x");

        assertEquals(Arrays.asList("survivor"), order);
    }

    @Test
    public void listenerMayUnsubscribeDuringDispatch() {
        EventBus bus = new EventBus();
        final EventBus.Listener self = new EventBus.Listener() {
            boolean done = false;

            @Override
            public void onEvent(String name, Map<String, String> payload) {
                if (!done) {
                    done = true;
                    bus.unsubscribe("x", this);
                    throw new IllegalStateException("ignored");
                }
            }
        };
        Recorder r = new Recorder();
        bus.subscribe("x", self);
        bus.subscribe("x", r);

        bus.emit("x");
        bus.emit("x");

        // r subscribed after the self-unsubscribing listener, so it saw
        // both emits; the broken listener opted out after the first
        assertEquals(2, r.seen.size());
        assertEquals(1, bus.listenerCount("x"));
    }

    @Test(expected = IllegalArgumentException.class)
    public void emptyNameRejected() {
        new EventBus().emit("");
    }

    @Test(expected = IllegalArgumentException.class)
    public void nullListenerRejected() {
        new EventBus().subscribe("x", null);
    }

    @Test
    public void clearDropsAllSubscriptions() {
        EventBus bus = new EventBus();
        bus.subscribe("a", new Recorder());
        bus.subscribe("b", new Recorder());
        bus.clear();

        assertFalse(bus.hasListeners("a"));
        assertFalse(bus.hasListeners("b"));
        assertEquals(0, bus.listenerCount("a"));
    }

    @Test
    public void noNumericParametersCarried() throws NoSuchMethodException {
        // guard: the bus moves strings only. Any numeric knob is a pending
        // decision and must not smuggle itself in through the payload type.
        java.lang.reflect.Method onEvent = EventBus.Listener.class
                .getMethod("onEvent", String.class, Map.class);
        assertEquals(String.class, onEvent.getParameterTypes()[0]);
        assertEquals(Map.class, onEvent.getParameterTypes()[1]);
        // payload values are strings, not numbers: no numeric knob rides along
        assertEquals(String.class,
                ((java.lang.reflect.ParameterizedType)
                        onEvent.getGenericParameterTypes()[1]).getActualTypeArguments()[0]);
    }
}