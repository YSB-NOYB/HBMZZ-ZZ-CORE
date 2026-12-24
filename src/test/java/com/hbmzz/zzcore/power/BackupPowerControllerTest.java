package com.hbmzz.zzcore.power;

import com.hbmzz.zzcore.event.RecordingBus;
import com.hbmzz.zzcore.event.SessionEvents;
import com.hbmzz.zzcore.session.GameSession;
import com.hbmzz.zzcore.session.StubKernel;
import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class BackupPowerControllerTest {

    private static final java.util.List<String> LOADS =
            Arrays.asList("safety", "cooling", "lighting", "comfort");

    @Test
    public void gridLossShedsFromTailAndTransfers() {
        GameSession s = new GameSession(new StubKernel());
        BackupPowerController c = new BackupPowerController(s, LOADS);

        c.onGridLoss();

        // session power machine moved through the transfer
        assertEquals(GameSession.PowerState.TRANSFER, s.powerState());
        // standby feed started during transfer
        assertTrue(s.auxPumpRunning());
        // tail loads shed, head (safety) kept; shed in lowest-priority-first order
        assertEquals(Arrays.asList("comfort", "lighting", "cooling"), c.shedLog());
    }

    @Test
    public void gridRestoredClearsShedLogAndPump() {
        GameSession s = new GameSession(new StubKernel());
        BackupPowerController c = new BackupPowerController(s, LOADS);

        c.onGridLoss();
        c.onGridRestored();

        assertEquals(GameSession.PowerState.NORMAL, s.powerState());
        assertTrue(c.shedLog().isEmpty());
        assertFalse(s.auxPumpRunning());
    }

    @Test
    public void pumpButtonsRouteToSession() {
        StubKernel k = new StubKernel();
        GameSession s = new GameSession(k);
        BackupPowerController c = new BackupPowerController(s, LOADS);

        c.mainPumpButton(true);
        assertTrue(s.mainPumpRunning());
        assertEquals(1.0, k.lastPumpDemand, 1e-9);

        c.auxPumpButton(false);
        assertFalse(s.auxPumpRunning());
    }

    @Test
    public void loadPriorityIsConfigNotHardcoded() {
        // a different config produces a different shed order — no baked names
        java.util.List<String> other = Arrays.asList("A", "B");
        GameSession s = new GameSession(new StubKernel());
        BackupPowerController c = new BackupPowerController(s, other);
        c.onGridLoss();
        assertEquals(Collections.singletonList("B"), c.shedLog());
    }

    // ------------------------------------------------- repeated grid loss
    //
    // CLASSIFICATION: boundary, not a dropped event. The session's power
    // machine ignores a loss that arrives while already off NORMAL (that
    // no-op is deliberate and pinned by GameSessionTest), and shed()
    // dedupes per load against the shedLog — so a second onGridLoss()
    // without an intervening restore re-sheds nothing and emits no
    // LOAD_SHED. That is correct: the loads ARE still shed, so re-announcing
    // them would be noise, and the restore path needs one complete outage
    // cycle. The ruling left for Faggy: should a REPEATED loss signal while
    // already off NORMAL announce anything at all (e.g. a "no-op / already
    // shed" marker)? The silence asserted below is our reading, not a ruling.

    @Test
    public void repeatedGridLossWithoutRestoreIsSilentByDesign() {
        GameSession s = new GameSession(new StubKernel());
        BackupPowerController c = new BackupPowerController(s, LOADS);
        RecordingBus rec = new RecordingBus();
        s.setEventBus(rec.bus());

        c.onGridLoss();
        rec.clearLog();

        // same call again, no restore in between: the state machine is
        // already off NORMAL and every load is already in the shedLog
        c.onGridLoss();

        assertEquals("power machine should not churn on a repeated loss",
                GameSession.PowerState.TRANSFER, s.powerState());
        assertTrue("loads must still be shed after the second call",
                c.shedLog().size() > 0);
        // the boundary under test: NO load.shed, NO power.* — the second
        // loss is a silent no-op end to end, bus included
        assertTrue("repeated loss leaked events to the bus: " + rec.log(),
                rec.names().isEmpty());

        // and the cycle still completes normally after a real restore,
        // proving the silence is the dedupe boundary, not a dead module
        rec.clearLog();
        c.onGridRestored();
        c.onGridLoss();
        assertTrue("restore-then-loss no longer sheds",
                rec.names().contains(SessionEvents.LOAD_SHED));
        assertEquals(GameSession.PowerState.TRANSFER, s.powerState());
    }

    @Test(expected = IllegalArgumentException.class)
    public void nullSessionRejected() {
        new BackupPowerController(null, LOADS);
    }

    @Test(expected = IllegalArgumentException.class)
    public void nullLoadListRejected() {
        new BackupPowerController(new GameSession(new StubKernel()), null);
    }

    @Test
    public void noPersistenceSeamYet() {
        // guard test: pump state lives only in the session; there is no
        // save/load API on the controller yet (persistence is pending).
        // Named-ban list, not substring magic: if a real persistence API
        // is added before the director's ruling, add its name here.
        java.util.Set<String> bannedNames = new java.util.HashSet<>(
                java.util.Arrays.asList(
                        "save", "saveState", "load", "loadState",
                        "persist", "restore", "serialize"));
        for (java.lang.reflect.Method m : BackupPowerController.class.getMethods()) {
            assertFalse("persistence API appeared before director's ruling: " + m,
                    bannedNames.contains(m.getName()));
        }
    }
}