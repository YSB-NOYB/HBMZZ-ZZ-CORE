package com.hbmzz.zzcore.event;

import com.hbmzz.zzcore.opening.OpeningSequence;
import com.hbmzz.zzcore.power.BackupPowerController;
import com.hbmzz.zzcore.session.GameSession;
import com.hbmzz.zzcore.session.StubKernel;
import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * Bus inheritance: attaching ONE bus to the session must reach every module
 * built on it, in either construction order.
 *
 * <p>Before this seam the caller had to call {@code setEventBus} on the
 * session AND the opening script AND the backup-power controller. Forgetting
 * one did not throw — that module just went silent. These tests are what
 * turns "remember to wire three things" into "wire one thing".
 */
public class BusInheritanceTest {

    private static final List<String> LOADS =
            Arrays.asList("safety", "cooling", "lighting");

    private GameSession session;

    private GameSession fresh() {
        session = new GameSession(new StubKernel());
        return session;
    }

    // ------------------------------------------------- module built BEFORE attach

    @Test
    public void openingAttachedAfterConstructionStillGetsTheBus() {
        // the exact order that used to drop events silently
        fresh();
        OpeningSequence o = new OpeningSequence(session);
        RecordingBus rec = new RecordingBus();
        session.setEventBus(rec.bus());

        o.next();
        assertEquals("opening played but announced nothing",
                Collections.singletonList(SessionEvents.OPENING_EVENT),
                rec.names());
    }

    @Test
    public void backupPowerAttachedAfterConstructionStillGetsTheBus() {
        fresh();
        BackupPowerController p = new BackupPowerController(session, LOADS);
        RecordingBus rec = new RecordingBus();
        session.setEventBus(rec.bus());

        p.onGridLoss();
        assertTrue("shed happened but announced nothing: " + rec.log(),
                !rec.log().isEmpty());
    }

    @Test
    public void oneAttachReachesSessionAndBothModules() {
        fresh();
        OpeningSequence o = new OpeningSequence(session);
        BackupPowerController p = new BackupPowerController(session, LOADS);
        RecordingBus rec = new RecordingBus();

        session.setEventBus(rec.bus());
        o.next();
        p.onGridLoss();

        // session, opening, session, backup-power all share ONE bus
        assertTrue("session emitted nothing", rec.names().contains(SessionEvents.POWER_GRID_LOSS));
        assertTrue("opening emitted nothing", rec.names().contains(SessionEvents.OPENING_EVENT));
        assertTrue("shed emitted nothing", rec.names().contains(SessionEvents.LOAD_SHED));
        assertEquals("modules did not register", 2, session.busInheritorCount());
    }

    // ------------------------------------------------- module built AFTER attach

    @Test
    public void moduleBuiltAfterAttachInheritsImmediately() {
        fresh();
        RecordingBus rec = new RecordingBus();
        session.setEventBus(rec.bus());

        // constructed AFTER the attach: it must pick the bus up on the spot,
        // not wait for a second push that will never come
        OpeningSequence o = new OpeningSequence(session);
        o.next();
        assertEquals("module built after attach was never given the bus",
                Collections.singletonList(SessionEvents.OPENING_EVENT), rec.names());
    }

    // ------------------------------------------------- explicit override wins

    @Test
    public void explicitBusOnAModuleOverridesInheritanceAndSticks() {
        GameSession s = fresh();
        OpeningSequence o = new OpeningSequence(s);
        RecordingBus own = new RecordingBus();
        RecordingBus other = new RecordingBus();

        // explicit choice, made BEFORE the session gets a bus
        o.setEventBus(own.bus());
        s.setEventBus(other.bus());

        o.next();
        assertEquals("explicit bus was overwritten by inheritance",
                Collections.singletonList(SessionEvents.OPENING_EVENT), own.names());
        assertTrue("override leaked to the session's bus", other.names().isEmpty());
        assertEquals("override should withdraw the registration",
                0, s.busInheritorCount());
    }

    @Test
    public void detachingTheSessionDoesNotSilenceAnInheritedModule() {
        GameSession s = fresh();
        RecordingBus rec = new RecordingBus();
        s.setEventBus(rec.bus());
        OpeningSequence o = new OpeningSequence(s);
        o.next();
        rec.clearLog();

        s.setEventBus(null);   // detach the session only
        assertNull("session should have detached", s.eventBus());
        // The module still emits through the bus it already holds. Detaching
        // is a statement about the session, not a recall of every module.
        o.next();
        assertEquals("detaching the session silenced a module",
                Collections.singletonList(SessionEvents.OPENING_EVENT), rec.names());
    }

    // ------------------------------------------------- detach, then re-attach
    //
    // Probe-verified combination that had no test of its own, now pinned.
    // The semantics asserted below are OURS, not ruled: detach does not
    // clear registrations, so a module inherited onto an old bus follows a
    // freshly attached bus. Flagged to Faggy as a pending ruling — if the
    // call goes the other way, these tests turn red by design and the
    // registrations must be cleared (or marked dormant) on detach.

    @Test
    public void reattachAfterDetachPushesModulesOntoTheNewBus() {
        GameSession s = fresh();
        OpeningSequence o = new OpeningSequence(s);
        RecordingBus first = new RecordingBus();
        RecordingBus second = new RecordingBus();

        s.setEventBus(first.bus());
        o.next();
        first.clearLog();

        s.setEventBus(null);      // detach: modules are NOT recalled
        assertEquals("detach should drop the registration",
                1, s.busInheritorCount());

        s.setEventBus(second.bus());   // fresh attach pushes EVERY registered module
        o.next();

        assertEquals("module followed the new bus",
                Collections.singletonList(SessionEvents.OPENING_EVENT), second.names());
        assertTrue("old bus should receive nothing more", first.names().isEmpty());
    }

    @Test
    public void reattachPushesEveryInheritingModule() {
        GameSession s = fresh();
        OpeningSequence o = new OpeningSequence(s);
        BackupPowerController p = new BackupPowerController(s, LOADS);
        RecordingBus first = new RecordingBus();
        RecordingBus second = new RecordingBus();

        s.setEventBus(first.bus());
        o.next();
        p.onGridLoss();
        first.clearLog();

        s.setEventBus(null);
        s.setEventBus(second.bus());
        o.next();
        // a SECOND shed needs a fresh loss cycle: shed() dedupes per load
        // (shedLog guard), so driving the module back out and in again is
        // what makes it emit again. This silence is classified as a
        // boundary (idempotent dedupe), NOT a dropped event — the formal
        // pin lives in BackupPowerControllerTest.
        // repeatedGridLossWithoutRestoreIsSilentByDesign.
        p.onGridRestored();
        p.onGridLoss();

        assertTrue("opening did not follow the re-attach",
                second.names().contains(SessionEvents.OPENING_EVENT));
        assertTrue("backup power did not follow the re-attach: " + second.log(),
                second.names().contains(SessionEvents.LOAD_SHED));
        assertTrue("old bus should be quiet after re-attach", first.names().isEmpty());
    }

    @Test
    public void reattachAfterDetachDoesNotStompAnExplicitBus() {
        // the withdrawal made by an explicit setEventBus must survive the
        // detach/attach cycle — detach cleared nothing, but neither did it
        // resurrect a registration the module itself withdrew
        GameSession s = fresh();
        OpeningSequence o = new OpeningSequence(s);
        RecordingBus own = new RecordingBus();
        RecordingBus first = new RecordingBus();
        RecordingBus second = new RecordingBus();

        o.setEventBus(own.bus());   // explicit: withdraws the registration
        s.setEventBus(first.bus());
        s.setEventBus(null);
        s.setEventBus(second.bus());

        o.next();

        assertEquals("module's explicit bus should still be the only one used",
                Collections.singletonList(SessionEvents.OPENING_EVENT), own.names());
        assertTrue("re-attach stomped a withdrawn registration",
                !second.names().contains(SessionEvents.OPENING_EVENT));
        assertEquals("withdrawal must survive detach/attach",
                0, s.busInheritorCount());
    }

    // ------------------------------------------------- no hidden state

    @Test
    public void registeringTwiceDoesNotDoubleDeliver() {
        GameSession s = fresh();
        CountingInheritor m = new CountingInheritor();
        // two independent registrations of the SAME instance
        s.registerBusInheritor(m);
        s.registerBusInheritor(m);
        assertEquals("duplicate registration was kept twice", 1, s.busInheritorCount());

        s.setEventBus(new EventBus());
        assertEquals("a duplicate registration pushed the bus twice", 1, m.pushes);
    }

    /** Counts how many times the session handed it a bus. */
    private static final class CountingInheritor implements BusInheritor {
        int pushes = 0;

        @Override
        public void adoptBus(EventBus bus) {
            pushes++;
        }
    }
}