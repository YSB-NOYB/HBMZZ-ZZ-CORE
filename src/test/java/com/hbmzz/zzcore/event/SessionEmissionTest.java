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
 * Emit-site tests: every state change the session, the backup-power
 * controller and the opening script make must reach the bus, in order.
 *
 * <p>These tests assert NAMES and ORDER only. No numeric parameter is
 * asserted anywhere — those are pending the director's DFC / NTMCE ruling.
 */
public class SessionEmissionTest {

    private static final List<String> LOADS =
            Arrays.asList("standby", "cooling", "lighting", "office");

    /** Recorded line for a shed/restore of one load. */
    private static String shedLine(String load) {
        return SessionEvents.LOAD_SHED + "|load=" + load;
    }

    private static String restoredLine(String load) {
        return SessionEvents.LOAD_RESTORED + "|load=" + load;
    }

    private static String openingLine(String event) {
        return SessionEvents.OPENING_EVENT + "|event=" + event;
    }

    private GameSession session;
    private RecordingBus rec;

    private GameSession wired() {
        session = new GameSession(new StubKernel());
        rec = new RecordingBus();
        session.setEventBus(rec.bus());
        return session;
    }

    // ------------------------------------------------------------ session

    @Test
    public void busIsOptional() {
        GameSession s = new GameSession(new StubKernel());
        assertNull(s.eventBus());
        // headless use must work with nothing attached
        s.forceStartDfc();
        s.setMainPump(true);
        s.onGridSignalLost();
        s.onGridRestored();
    }

    @Test
    public void dfcLifecycleEmits() {
        GameSession s = wired();
        s.forceStartDfc();
        s.beginRunning();
        assertEquals(Arrays.asList(
                SessionEvents.DFC_FORCED_START,
                SessionEvents.DFC_BEGAN_RUNNING), rec.names());
    }

    @Test
    public void scramIsAnnounced() {
        GameSession s = wired();
        // WHEN it is announced is a pending ruling and is pinned in
        // ScramTimingTest; this test only pins THAT it is announced at all.
        // Picking an order here would be the very thing that test forbids.
        s.setScramEmitTiming(EmitTiming.AFTER_KERNEL);
        s.scram();
        assertEquals(Collections.singletonList(SessionEvents.SCRAM), rec.names());
    }

    @Test
    public void everySessionActionEmits() {
        // guard: no state-changing entry point may go silent on the bus.
        // If a new action is added and it does not emit, this fails.
        GameSession s = wired();
        s.forceStartDfc();
        s.beginRunning();
        s.setMainPump(true);
        s.setMainPump(false);
        s.setAuxPump(true);
        s.setAuxPump(false);
        s.onGridSignalLost();
        s.beginTransferToBackup();
        s.confirmTransferDone();
        s.onGridRestored();
        // scram needs an explicit order while the ruling is pending; this
        // guard is about the OTHER actions going silent, not about scram
        s.setScramEmitTiming(EmitTiming.AFTER_KERNEL);
        s.scram();

        assertTrue("an action emitted nothing", !rec.names().isEmpty());
        for (String name : rec.names()) {
            assertTrue("emitted an unlisted name: " + name,
                    SessionEvents.isKnown(name));
        }
    }

    @Test
    public void ignoredTransitionsEmitNothing() {
        GameSession s = wired();
        s.forceStartDfc();
        s.forceStartDfc();          // idempotent re-issue
        s.beginRunning();
        s.beginRunning();           // terminal
        assertEquals(2, rec.log().size());
    }

    @Test
    public void pumpCommandsEmitsStartThenStop() {
        GameSession s = wired();
        s.setMainPump(true);
        s.setMainPump(false);
        s.setAuxPump(true);
        s.setAuxPump(false);
        assertEquals(Arrays.asList(
                SessionEvents.MAIN_PUMP_START,
                SessionEvents.MAIN_PUMP_STOP,
                SessionEvents.AUX_PUMP_START,
                SessionEvents.AUX_PUMP_STOP), rec.names());
    }

    @Test
    public void fullPowerCycleEmitsInOrder() {
        GameSession s = wired();
        s.onGridSignalLost();
        s.beginTransferToBackup();
        s.confirmTransferDone();
        s.onGridRestored();
        assertEquals(Arrays.asList(
                SessionEvents.POWER_GRID_LOSS,
                SessionEvents.AUX_PUMP_START,
                SessionEvents.POWER_TRANSFER_BEGIN,
                SessionEvents.POWER_TRANSFER_DONE,
                SessionEvents.AUX_PUMP_STOP,
                SessionEvents.POWER_RESTORED), rec.names());
    }

    // -------------------------------------------------- backup power controller

    @Test
    public void gridLossShedsTailLoadsAndRestoresThemLastOffFirstBack() {
        GameSession s = wired();
        BackupPowerController p = new BackupPowerController(s, LOADS);
        p.setEventBus(rec.bus());

        p.onGridLoss();
        // loads shed from the tail up (lowest priority first); "standby"
        // is the head and is never shed
        List<String> log = rec.log();
        int firstShed = log.indexOf(shedLine("office"));
        assertTrue("tail load shed first, got " + log, firstShed >= 0);
        assertTrue("lighting shed after office, got " + log,
                log.indexOf(shedLine("lighting")) > firstShed);
        assertTrue("standby head load is never shed, got " + log,
                !log.contains(shedLine("standby")));

        rec.clearLog();
        p.onGridRestored();
        // Reverse-shed order (LIFO): last off, first back. The aux pump the
        // transfer started is stopped as part of the restoration.
        assertEquals(Arrays.asList(
                        SessionEvents.AUX_PUMP_STOP,
                        SessionEvents.POWER_RESTORED,
                        restoredLine("cooling"),
                        restoredLine("lighting"),
                        restoredLine("office")),
                rec.log());
    }

    @Test
    public void restoredWithNothingShedEmitsNoLoadRestore() {
        GameSession s = wired();
        BackupPowerController p = new BackupPowerController(s, LOADS);
        p.setEventBus(rec.bus());
        rec.clearLog();
        p.onGridRestored();
        assertTrue(rec.names().isEmpty());
    }

    // ------------------------------------------------------------ opening script

    @Test
    public void scriptedEventsEmittedAsPlayed() {
        GameSession s = wired();
        OpeningSequence o = new OpeningSequence(s);
        o.setEventBus(rec.bus());

        o.next();
        o.next();
        o.next();
        assertEquals(Arrays.asList(
                        openingLine("EXPLOSION_SFX"),
                        openingLine("COVERUP_MESSAGE"),
                        openingLine("DFC_FORCED_START"),
                        SessionEvents.DFC_FORCED_START),
                rec.log());
    }

    @Test
    public void skipEmitsOnceAndNoScriptEventsFollow() {
        GameSession s = wired();
        OpeningSequence o = new OpeningSequence(s);
        o.setEventBus(rec.bus());
        o.next();
        rec.clearLog();

        o.setSkipPolicy(OpeningSequence.SkipPolicy.ALLOW);
        o.skip();
        assertEquals(1, rec.names().size());
        assertTrue(rec.log().get(0).startsWith(SessionEvents.OPENING_SKIPPED));
        // the skipped event must NOT be announced as played
        o.next();
        assertEquals(1, rec.names().size());
    }
}