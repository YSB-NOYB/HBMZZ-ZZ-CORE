package com.hbmzz.zzcore.session;

import com.hbmzz.zzcore.event.EmitTiming;
import com.hbmzz.zzcore.event.EventBus;
import com.hbmzz.zzcore.event.RecordingBus;
import com.hbmzz.zzcore.event.SessionEvents;
import org.junit.Test;

import java.util.Arrays;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

/**
 * Tests for the scram emit-timing decision point (zz-core v1, pending ruling).
 *
 * <p>The question under test is NOT "does scram work". It is "does the code
 * pretend the question was answered". The ruling on whether the event goes
 * out before or after {@code kernel.scram()} is owed by Faggy, and these
 * tests pin the behaviour the code must have while that ruling is outstanding:
 * refuse to guess.
 *
 * <p>They also pin what each candidate order would MEAN, so that when the
 * ruling lands the difference is already written down and only the chosen
 * branch has to stop refusing.
 */
public class ScramTimingTest {

    /** A session whose scram is visible to the bus and to the kernel stub. */
    private static GameSession session(StubKernel k, RecordingBus rec) {
        GameSession s = new GameSession(k);
        s.setEventBus(rec.bus());
        return s;
    }

    // ------------------------------------------------- undecided is the default

    @Test
    public void timingStartsUndecided() {
        assertEquals(EmitTiming.UNDECIDED,
                new GameSession(new StubKernel()).scramEmitTiming());
    }

    @Test(expected = ScramTimingException.class)
    public void scramRefusesWhileUndecided() {
        // the point of this test: an unanswered question must not be answered
        // by the line order in the source
        new GameSession(new StubKernel()).scram();
    }

    @Test
    public void undecidedRefusalReachesNeitherKernelNorBus() {
        // a refused scram must leave no trace on either side — no half-done
        // command, and no event announcing something that did not happen
        StubKernel k = new StubKernel();
        RecordingBus rec = new RecordingBus();
        GameSession s = session(k, rec);

        try {
            s.scram();
            fail("expected the undecided refusal");
        } catch (ScramTimingException expected) {
            // good
        }
        assertEquals(0, k.scramCount());
        assertTrue("refused scram still announced: " + rec.log(),
                rec.names().isEmpty());
    }

    @Test
    public void undecidedRefusalMentionsTheRuling() {
        StubKernel k = new StubKernel();
        GameSession s = new GameSession(k);
        try {
            s.scram();
            fail("expected the undecided refusal");
        } catch (ScramTimingException e) {
            String m = String.valueOf(e.getMessage());
            assertTrue("message must name the pending decision, got: " + m,
                    m.contains("undecided"));
            assertTrue("message must say how to resolve it, got: " + m,
                    m.contains("setScramEmitTiming"));
        }
    }

    // -------------------------------------------------- the two candidate orders
    //
    // Both orders are probed the same way: a listener records the moment it
    // is called, and the kernel records whether the listener had already
    // heard the event by the time the command was entered. One shared probe
    // for both branches, so the comparison cannot drift.

    /**
     * Probe result. {@code announcedBeforeCommand} is the whole question in
     * one boolean: had the listener already heard the event when the kernel
     * call was entered?
     */
    private static final class Probe {
        boolean announcedBeforeCommand;
        int scramCount;
        int listenerCalls;
    }

    private static Probe probe(EmitTiming timing) {
        final StubKernel k = new StubKernel();
        final EventBus bus = new EventBus();
        GameSession s = new GameSession(k);
        s.setEventBus(bus);
        s.setScramEmitTiming(timing);

        final Probe p = new Probe();
        bus.subscribe(SessionEvents.SCRAM, new EventBus.Listener() {
            @Override
            public void onEvent(String name, Map<String, String> payload) {
                p.listenerCalls++;
                // ask the kernel directly: had the command taken effect yet?
                p.announcedBeforeCommand = !k.heardScramAtEntry();
            }
        });

        s.scram();
        p.scramCount = k.scramCount();
        return p;
    }

    @Test
    public void beforeKernelAnnouncesBeforeTheCommandTakesEffect() {
        Probe p = probe(EmitTiming.BEFORE_KERNEL);
        assertTrue("BEFORE_KERNEL must have announced before the kernel call, "
                        + "listener ran " + p.listenerCalls + " time(s)",
                p.announcedBeforeCommand);
        assertEquals(1, p.listenerCalls);
        assertEquals(1, p.scramCount);
    }

    @Test
    public void afterKernelAnnouncesOnlyOnceTheCommandIsIn() {
        Probe p = probe(EmitTiming.AFTER_KERNEL);
        assertTrue("AFTER_KERNEL must not announce before the kernel call",
                !p.announcedBeforeCommand);
        // the event still goes out — exactly once, just later
        assertEquals("the event must still be announced", 1, p.listenerCalls);
        assertEquals(1, p.scramCount);
    }

    @Test
    public void theTwoOrdersAreActuallyDistinguishable() {
        // guard on the guard: if both orders looked the same to a listener,
        // the two tests above would prove nothing and the ruling would be
        // cosmetic. The listener-visible world must differ.
        assertTrue("BEFORE_KERNEL listener heard it early",
                probe(EmitTiming.BEFORE_KERNEL).announcedBeforeCommand);
        assertTrue("AFTER_KERNEL listener did not",
                !probe(EmitTiming.AFTER_KERNEL).announcedBeforeCommand);
    }

    // ------------------------------------------------------------ setter guards

    @Test(expected = IllegalArgumentException.class)
    public void nullTimingRejected() {
        new GameSession(new StubKernel()).setScramEmitTiming(null);
    }

    @Test
    public void timingCanBePutBackToUndecided() {
        GameSession s = new GameSession(new StubKernel());
        s.setScramEmitTiming(EmitTiming.BEFORE_KERNEL);
        s.setScramEmitTiming(EmitTiming.UNDECIDED);
        // putting the question back must really un-answer it
        try {
            s.scram();
            fail("expected the undecided refusal again");
        } catch (ScramTimingException expected) {
            // good
        }
    }

    // ---------------------------------------------------- scope: scram only

    @Test
    public void otherActionsAreNotGatedByThePendingRuling() {
        // only scram has a kernel-command/emit ordering question. The rest of
        // the state machine must keep working with the timing undecided, or
        // the refusal would be a wrecking ball rather than a decision point.
        StubKernel k = new StubKernel();
        RecordingBus rec = new RecordingBus();
        GameSession s = session(k, rec);

        s.forceStartDfc();
        s.beginRunning();
        s.setMainPump(true);
        s.onGridSignalLost();

        assertEquals(EmitTiming.UNDECIDED, s.scramEmitTiming());
        assertEquals(Arrays.asList(
                SessionEvents.DFC_FORCED_START,
                SessionEvents.DFC_BEGAN_RUNNING,
                SessionEvents.MAIN_PUMP_START,
                SessionEvents.POWER_GRID_LOSS), rec.names());
    }
}