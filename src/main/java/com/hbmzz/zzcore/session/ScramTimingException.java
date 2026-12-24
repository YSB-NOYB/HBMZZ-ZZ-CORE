package com.hbmzz.zzcore.session;

/**
 * ScramTimingException — thrown when the session is asked to scram while
 * the emit ordering is still {@link com.hbmzz.zzcore.event.EmitTiming#UNDECIDED}.
 *
 * <p>Why refuse rather than fall back to the code's historical order: a
 * silent fallback reproduces exactly the failure mode this is meant to
 * prevent. The old code emitted after the kernel call and said nothing
 * about it being a choice; anyone reading the tree would take the line
 * order for a decision. Throwing keeps the question visibly open — the
 * plant does not respond, and whoever picks it up learns that a ruling is
 * owed rather than that scram is broken.
 *
 * <p>Scope is deliberately narrow: only scram is gated. The other session
 * actions have no kernel-call/emit ordering question — they emit and are
 * done. Widening this to every action would be theatre.
 */
public class ScramTimingException extends IllegalStateException {

    private static final long serialVersionUID = 1L;

    public ScramTimingException(String message) {
        super(message);
    }
}