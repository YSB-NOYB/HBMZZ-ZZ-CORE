package com.hbmzz.zzcore.opening;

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

    public OpeningSequence(GameSession session) {
        if (session == null) {
            throw new IllegalArgumentException("session must not be null");
        }
        this.session = session;
        this.script = Collections.unmodifiableList(java.util.Arrays.asList(Event.values()));
        this.skipPolicy = SkipPolicy.UNDECIDED;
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