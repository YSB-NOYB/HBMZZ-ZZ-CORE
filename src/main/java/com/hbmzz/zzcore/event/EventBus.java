package com.hbmzz.zzcore.event;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * EventBus — publish/subscribe seam between headless game logic and
 * whatever renders it (zz-core v1, no-pending-decisions work).
 *
 * <p>Purpose: the opening script, the control room and the backup-power
 * controller emit named events; the renderer (MCP / GUI / log) subscribes.
 * Keeping the two apart is what lets the session layer stay headless and
 * unit-testable, and it means the renderer binding does NOT have to be
 * decided now — only the event NAMES do.
 *
 * <p>Event names are plain strings on purpose. DFC / NTMCE terminology is
 * a pending ruling from the director: once it lands, names get renamed at
 * the emit sites, and this class does not change. No numeric parameters
 * are carried here either — that is deliberately out of scope.
 *
 * <p>Delivery is synchronous and last-writer-wins per listener: a
 * misbehaving listener may not corrupt the emitter's iteration state.
 */
public final class EventBus {

    /** One subscribed callback. */
    public interface Listener {
        void onEvent(String name, Map<String, String> payload);
    }

    private final Map<String, List<Listener>> listeners =
            new LinkedHashMap<String, List<Listener>>();

    /**
     * Total events dispatched, for telemetry / tests.
     */
    private int dispatched = 0;

    /**
     * Listener exceptions are swallowed so one bad subscriber cannot break
     * game logic. Tests can opt into rethrowing, because there the swallowed
     * exception is a bug that must be seen. Not for production use.
     */
    private boolean rethrowListenerFailures = false;

    /**
     * Subscribe to a single event name. Re-subscribing the same listener
     * to the same name is a no-op (no duplicate delivery).
     */
    public void subscribe(String name, Listener listener) {
        if (name == null || name.isEmpty()) {
            throw new IllegalArgumentException("event name must not be empty");
        }
        if (listener == null) {
            throw new IllegalArgumentException("listener must not be null");
        }
        List<Listener> forName = listeners.get(name);
        if (forName == null) {
            forName = new ArrayList<Listener>();
            listeners.put(name, forName);
        }
        if (!forName.contains(listener)) {
            forName.add(listener);
        }
    }

    public void unsubscribe(String name, Listener listener) {
        List<Listener> forName = listeners.get(name);
        if (forName != null) {
            forName.remove(listener);
        }
    }

    /**
     * Emit an event with no payload. A null payload is treated as empty.
     * Listener exceptions are swallowed per listener so one bad subscriber
     * cannot break the emitter or starve the others.
     */
    public void emit(String name) {
        emit(name, null);
    }

    /**
     * Emit an event. The payload map is copied defensively and exposed
     * read-only to listeners; an immutable snapshot keeps subscribers from
     * mutating shared state mid-dispatch.
     */
    public void emit(String name, Map<String, String> payload) {
        if (name == null || name.isEmpty()) {
            throw new IllegalArgumentException("event name must not be empty");
        }
        dispatched++;
        List<Listener> forName = listeners.get(name);
        if (forName == null || forName.isEmpty()) {
            return;
        }
        final Map<String, String> snapshot = payload == null
                ? Collections.<String, String>emptyMap()
                : Collections.unmodifiableMap(new LinkedHashMap<String, String>(payload));
        // iterate a copy: a listener may unsubscribe during dispatch
        for (Listener l : new ArrayList<Listener>(forName)) {
            try {
                l.onEvent(name, snapshot);
            } catch (RuntimeException e) {
                if (rethrowListenerFailures) {
                    throw e;
                }
                // a broken subscriber must not break game logic
            }
        }
    }

    /**
     * Test hook: when set, a listener exception propagates instead of being
     * swallowed. Production leaves this off.
     */
    public void setRethrowListenerFailures(boolean rethrow) {
        this.rethrowListenerFailures = rethrow;
    }

    public boolean hasListeners(String name) {
        List<Listener> forName = listeners.get(name);
        return forName != null && !forName.isEmpty();
    }

    public int listenerCount(String name) {
        List<Listener> forName = listeners.get(name);
        return forName == null ? 0 : forName.size();
    }

    public int dispatchedCount() {
        return dispatched;
    }

    /** Drop every subscription (used by tests and session teardown). */
    public void clear() {
        listeners.clear();
    }
}