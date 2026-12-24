package com.hbmzz.zzcore.opening;

import com.hbmzz.zzcore.event.BusInheritor;
import com.hbmzz.zzcore.event.EventBus;
import com.hbmzz.zzcore.event.SessionEvents;
import com.hbmzz.zzcore.session.GameSession;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * OpeningSequence — scripted opening (zz-core v1, step 2 skeleton).
 *
 * <p>Scope per requirements: explosion sound + cover-up剧情 + forced DFC
 * start. Scripted events run in order against the session; no rendering
 * here (event names are the seam the renderer will bind to later).
 *
 * <p>SKIP POLICY IS A PENDING DECISION. It is NOT encoded as a default:
 * {@link SkipPolicy#UNDECIDED} is the initial state, and any skip attempt
 * while UNDECIDED fails loudly instead of silently allowing or denying.
 * The policy is only meaningful once the director rules on it.
 */
public final class OpeningSequence {

    /** Scripted events, in play order. */
    public enum Event {
        EXPLOSION_SFX,
        COVERUP_MESSAGE,
        DFC_FORCED_START
    }

    /** Whether the opening may be skipped. UNDECIDED = awaiting director. */
    public enum SkipPolicy {
        ALLOW, DENY,
        /** Not a decision. Placeholder state; skip() must fail here. */
        UNDECIDED
    }

    private final GameSession session;
    private final List<Event> script;
    private SkipPolicy skipPolicy;
    private int cursor = 0;
    private boolean finished = false;
    private boolean skipped = false;

    /**
     * Parse a script order from config-supplied event names.
     *
     * <p>This is the read path for {@code opening.script}. It accepts NAMES
     * only — a name that is not a known {@link Event} is rejected rather
     * than ignored, so a typo in the config file cannot silently drop a
     * beat from the opening.
     *
     * @throws IllegalArgumentException on an unknown name or a duplicate
     */
    public static List<Event> parseScript(List<String> names) {
        if (names == null) {
            throw new IllegalArgumentException("script names must not be null");
        }
        List<Event> out = new ArrayList<Event>();
        for (String raw : names) {
            String name = raw == null ? "" : raw.trim();
            Event e;
            try {
                e = Event.valueOf(name);
            } catch (IllegalArgumentException unknown) {
                throw new IllegalArgumentException(
                        "unknown opening event in script: '" + raw
                                + "' (known: " + java.util.Arrays.asList(Event.values()) + ")");
            }
            if (out.contains(e)) {
                throw new IllegalArgumentException(
                        "duplicate opening event in script: " + name);
            }
            out.add(e);
        }
        return Collections.unmodifiableList(out);
    }

    /**
     * Inherited from the session so one bus serves the whole script. This
     * used to be a plain field the caller had to fill in by hand; a caller
     * who forgot would see the opening play with nothing announced. It now
     * arrives by registration (see {@link #inheritance}).
     */
    private EventBus bus;

    /**
     * Stable handle for this module's inheritance. Held in a field so an
     * explicit {@link #setEventBus} can withdraw exactly this registration.
     */
    private final BusInheritor inheritance =
            new BusInheritor() {
                @Override
                public void adoptBus(EventBus bus) {
                    OpeningSequence.this.bus = bus;
                }
            };

    /**
     * Build a script over every known event, in declaration order.
     */
    public OpeningSequence(GameSession session) {
        this(session, java.util.Arrays.asList(Event.values()));
    }

    /**
     * Build a script in a supplied order. The order is data (config-driven);
     * the set of beats it may contain is not — {@link #parseScript} rejects
     * anything outside {@link Event}.
     *
     * @param script event order, already parsed
     */
    public OpeningSequence(GameSession session, List<Event> script) {
        if (session == null) {
            throw new IllegalArgumentException("session must not be null");
        }
        if (script == null || script.isEmpty()) {
            throw new IllegalArgumentException("script must not be empty");
        }
        this.session = session;
        this.script = Collections.unmodifiableList(new ArrayList<Event>(script));
        this.skipPolicy = SkipPolicy.UNDECIDED;
        // register first: the session pushes its bus now if it has one
        session.registerBusInheritor(inheritance);
    }

    /** The script this sequence will play, in order. */
    public List<Event> script() {
        return script;
    }

    /**
     * Set the skip policy explicitly. Only ALLOW / DENY are real decisions;
     * passing UNDECIDED here is a programming error.
     */
    public void setSkipPolicy(SkipPolicy policy) {
        if (policy == SkipPolicy.UNDECIDED) {
            throw new IllegalArgumentException("UNDECIDED is not a policy decision");
        }
        this.skipPolicy = policy;
    }

    public SkipPolicy skipPolicy() {
        return skipPolicy;
    }

    /**
     * Override the inherited bus — normally you do NOT call this, the script
     * takes the session's bus on its own. Passing null detaches and stops
     * inheritance, so an explicit choice is not overwritten by the next
     * {@code session.setEventBus}.
     */
    public void setEventBus(EventBus bus) {
        this.bus = bus;
        session.unregisterBusInheritor(inheritance);
    }

    /** Payload carrying one string-valued fact — never a number. */
    private void emit(String name, String value) {
        if (bus != null) {
            bus.emit(name, Collections.singletonMap("event", value));
        }
    }

    /**
     * Advance the script by one event. Returns false when the script is
     * exhausted. The DFC_FORCED_START event drives the session state
     * machine (step 1) — the opening's only side effect on game state.
     */
    public boolean next() {
        if (finished || skipped) {
            return false;
        }
        if (cursor >= script.size()) {
            finished = true;
            return false;
        }
        Event e = script.get(cursor++);
        emit(SessionEvents.OPENING_EVENT, e.name());
        if (e == Event.DFC_FORCED_START) {
            session.forceStartDfc();
        }
        return true;
    }

    /**
     * Skip the remainder of the opening. Fails loudly while the policy is
     * UNDECIDED — the pending decision must never be silently resolved.
     */
    public void skip() {
        if (skipPolicy == SkipPolicy.UNDECIDED) {
            throw new IllegalStateException(
                    "skip policy undecided — awaiting director's ruling; refusing to guess");
        }
        if (skipPolicy == SkipPolicy.DENY) {
            throw new IllegalStateException("skip denied by policy");
        }
        // Skipped events are NOT played: cursor stays put, next() is
        // gated by `skipped` from here on.
        skipped = true;
        emit(SessionEvents.OPENING_SKIPPED, "remaining=" + (script.size() - cursor));
    }

    public boolean finished() {
        return finished;
    }

    public boolean skipped() {
        return skipped;
    }

    /** Events played so far (telemetry / renderer binding). */
    public List<Event> playedEvents() {
        return Collections.unmodifiableList(new ArrayList<>(script.subList(0, cursor)));
    }
}