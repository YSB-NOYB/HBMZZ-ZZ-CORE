package com.hbmzz.zzcore.opening;

import com.hbmzz.zzcore.session.GameSession;
import com.hbmzz.zzcore.session.StubKernel;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class OpeningSequenceTest {

    private GameSession newSession() {
        return new GameSession(new StubKernel());
    }

    @Test
    public void skipPolicyStartsUndecided() {
        OpeningSequence o = new OpeningSequence(newSession());
        assertEquals(OpeningSequence.SkipPolicy.UNDECIDED, o.skipPolicy());
    }

    @Test(expected = IllegalStateException.class)
    public void skipFailsLoudlyWhileUndecided() {
        // pending decision must never be silently resolved
        new OpeningSequence(newSession()).skip();
    }

    @Test(expected = IllegalArgumentException.class)
    public void undecidedIsNotAcceptableAsPolicy() {
        new OpeningSequence(newSession())
                .setSkipPolicy(OpeningSequence.SkipPolicy.UNDECIDED);
    }

    @Test
    public void skipAllowedAfterRuling() {
        GameSession s = newSession();
        OpeningSequence o = new OpeningSequence(s);
        o.setSkipPolicy(OpeningSequence.SkipPolicy.ALLOW);
        o.skip();
        assertTrue(o.skipped());
        assertFalse(o.finished());
        // skipped opening must not touch game state
        assertEquals(GameSession.DfcPhase.IDLE, s.dfcPhase());
    }

    @Test(expected = IllegalStateException.class)
    public void skipDeniedAfterRuling() {
        OpeningSequence o = new OpeningSequence(newSession());
        o.setSkipPolicy(OpeningSequence.SkipPolicy.DENY);
        o.skip();
    }

    @Test
    public void fullScriptRunsInOrderAndForcesDfc() {
        GameSession s = newSession();
        OpeningSequence o = new OpeningSequence(s);
        int played = 0;
        while (o.next()) {
            played++;
        }
        assertEquals(3, played);
        assertTrue(o.finished());
        // only side effect on game state: DFC forced start
        assertEquals(GameSession.DfcPhase.FORCED, s.dfcPhase());
        assertEquals(OpeningSequence.Event.DFC_FORCED_START,
                o.playedEvents().get(o.playedEvents().size() - 1));
    }

    @Test
    public void nextAfterFinishIsFalse() {
        OpeningSequence o = new OpeningSequence(newSession());
        while (o.next()) { /* drain */ }
        assertFalse(o.next());
    }

    @Test
    public void nextAfterSkipIsFalse() {
        OpeningSequence o = new OpeningSequence(newSession());
        o.setSkipPolicy(OpeningSequence.SkipPolicy.ALLOW);
        o.skip();
        assertFalse(o.next());
        assertTrue(o.playedEvents().isEmpty());
    }
}