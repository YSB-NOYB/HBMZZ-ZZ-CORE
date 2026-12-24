package com.hbmzz.zzcore.session;

import com.hbmzz.zzcore.event.EmitTiming;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * Headless tests for the step-1 state machine. Runs on StubKernel only.
 */
public class GameSessionTest {

    // ------------------------------------------------------------- world clock

    @Test
    public void worldClockAdvancesWithTicks() {
        StubKernel k = new StubKernel();
        GameSession s = new GameSession(k);
        s.tick(0.5);
        s.tick(1.5);
        assertEquals(2.0, s.worldSeconds(), 1e-9);
        assertEquals(2, k.stepCount());
    }

    @Test(expected = IllegalArgumentException.class)
    public void negativeTickRejected() {
        new GameSession(new StubKernel()).tick(-1.0);
    }

    @Test(expected = IllegalArgumentException.class)
    public void nullKernelRejected() {
        new GameSession(null);
    }

    // -------------------------------------------------------- DFC forced start

    @Test
    public void dfcForcedStartFlow() {
        GameSession s = new GameSession(new StubKernel());
        assertEquals(GameSession.DfcPhase.IDLE, s.dfcPhase());

        s.forceStartDfc();
        assertEquals(GameSession.DfcPhase.FORCED, s.dfcPhase());

        // re-issue is idempotent, no state churn
        s.forceStartDfc();
        assertEquals(GameSession.DfcPhase.FORCED, s.dfcPhase());

        assertTrue(s.beginRunning());
        assertEquals(GameSession.DfcPhase.RUNNING, s.dfcPhase());

        // RUNNING is terminal for v1
        assertFalse(s.beginRunning());
        assertEquals(GameSession.DfcPhase.RUNNING, s.dfcPhase());
    }

    @Test
    public void beginRunningWithoutForcedStartFails() {
        GameSession s = new GameSession(new StubKernel());
        assertFalse(s.beginRunning());
        assertEquals(GameSession.DfcPhase.IDLE, s.dfcPhase());
    }

    // ------------------------------------------------------------------- pumps

    @Test
    public void mainPumpCommandReachesKernel() {
        StubKernel k = new StubKernel();
        GameSession s = new GameSession(k);

        s.setMainPump(true);
        assertTrue(s.mainPumpRunning());
        assertEquals(1.0, k.lastPumpDemand, 1e-9);

        s.setMainPump(false);
        assertFalse(s.mainPumpRunning());
        assertEquals(0.0, k.lastPumpDemand, 1e-9);
    }

    @Test
    public void auxPumpCommandReachesKernel() {
        StubKernel k = new StubKernel();
        GameSession s = new GameSession(k);

        s.setAuxPump(true);
        assertTrue(s.auxPumpRunning());
        assertEquals(1.0, k.lastAuxDemand, 1e-9);

        s.setAuxPump(false);
        assertFalse(s.auxPumpRunning());
        assertEquals(0.0, k.lastAuxDemand, 1e-9);
    }

    // ---------------------------------------------------------- standby power

    @Test
    public void fullGridLossToBackupCycle() {
        StubKernel k = new StubKernel();
        GameSession s = new GameSession(k);
        assertEquals(GameSession.PowerState.NORMAL, s.powerState());

        s.onGridSignalLost();
        assertEquals(GameSession.PowerState.GRID_LOSS, s.powerState());

        s.beginTransferToBackup();
        assertEquals(GameSession.PowerState.TRANSFER, s.powerState());
        // transfer starts the aux pump (standby feed)
        assertTrue(s.auxPumpRunning());
        assertEquals(1.0, k.lastAuxDemand, 1e-9);

        s.confirmTransferDone();
        assertEquals(GameSession.PowerState.BACKUP, s.powerState());

        s.onGridRestored();
        assertEquals(GameSession.PowerState.NORMAL, s.powerState());
        assertFalse(s.auxPumpRunning());
        assertEquals(0.0, k.lastAuxDemand, 1e-9);
    }

    @Test
    public void gridSignalLostIsNoOpOnBackup() {
        GameSession s = new GameSession(new StubKernel());
        s.onGridSignalLost();
        s.beginTransferToBackup();
        s.confirmTransferDone();

        double t = s.lastPowerTransitionAt();
        s.onGridSignalLost();
        assertEquals(GameSession.PowerState.BACKUP, s.powerState());
        assertEquals(t, s.lastPowerTransitionAt(), 1e-9);
    }

    @Test
    public void gridRestoredWithoutTransfer() {
        GameSession s = new GameSession(new StubKernel());
        s.onGridSignalLost();
        assertEquals(GameSession.PowerState.GRID_LOSS, s.powerState());

        s.onGridRestored();
        assertEquals(GameSession.PowerState.NORMAL, s.powerState());
    }

    @Test
    public void gridRestoredMidTransfer() {
        StubKernel k = new StubKernel();
        GameSession s = new GameSession(k);
        s.onGridSignalLost();
        s.beginTransferToBackup();
        // restore before confirming transfer
        s.onGridRestored();
        assertEquals(GameSession.PowerState.NORMAL, s.powerState());
        // standby feed that was started during transfer is stopped
        assertFalse(s.auxPumpRunning());
    }

    @Test
    public void transitionsAreTimestamped() {
        StubKernel k = new StubKernel();
        GameSession s = new GameSession(k);
        s.tick(10.0);
        s.onGridSignalLost();
        assertEquals(10.0, s.lastPowerTransitionAt(), 1e-9);
    }

    // -------------------------------------------------------------- telemetry

    @Test
    public void scramPassthrough() {
        StubKernel k = new StubKernel();
        GameSession s = new GameSession(k);
        // the ordering ruling is still owed; a test that only cares that the
        // command reaches the kernel picks an order explicitly rather than
        // leaning on whatever the default happens to be
        s.setScramEmitTiming(EmitTiming.AFTER_KERNEL);
        s.scram();
        assertEquals(1, k.scramCount());
    }
}