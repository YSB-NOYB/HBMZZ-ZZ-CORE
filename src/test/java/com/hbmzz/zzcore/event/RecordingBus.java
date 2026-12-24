package com.hbmzz.zzcore.event;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * Test helper: wraps a real {@link EventBus} and records every event as
 * "name|k=v,k=v" lines, so a test can assert on emission ORDER and payload.
 *
 * <p>Listener failures are set to rethrow: in a test a broken listener is a
 * bug that must surface, not something to swallow.
 *
 * <p>Lives in src/test — never in production code.
 */
public final class RecordingBus {

    private final EventBus bus = new EventBus();
    private final List<String> log = new ArrayList<String>();

    public RecordingBus() {
        bus.setRethrowListenerFailures(true);
        // subscribe to every known name up front
        for (String name : SessionEvents.ALL) {
            bus.subscribe(name, recorder());
        }
    }

    private EventBus.Listener recorder() {
        return new EventBus.Listener() {
            @Override
            public void onEvent(String name, Map<String, String> payload) {
                StringBuilder sb = new StringBuilder(name);
                for (Map.Entry<String, String> e : payload.entrySet()) {
                    sb.append('|').append(e.getKey()).append('=').append(e.getValue());
                }
                log.add(sb.toString());
            }
        };
    }

    /** The wrapped bus, for attaching to a session. */
    public EventBus bus() {
        return bus;
    }

    /** Every recorded event, in order. */
    public List<String> log() {
        return Collections.unmodifiableList(new ArrayList<String>(log));
    }

    /** Only the event names, in order. */
    public List<String> names() {
        List<String> out = new ArrayList<String>();
        for (String line : log) {
            out.add(line.substring(0, line.indexOf('|') < 0
                    ? line.length() : line.indexOf('|')));
        }
        return Collections.unmodifiableList(out);
    }

    public void clearLog() {
        log.clear();
    }
}