package com.hbmzz.zzcore.kernel;

import com.hbmzz.zzcore.session.GameSession;
import com.hbmzz.zzcore.session.StubKernel;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

/**
 * Tests for the kernel clock seam (zz-core v1, step 8).
 *
 * <p>The claim under test: the session's idea of "now" IS the kernel's
 * clock. Not a copy of it, not an approximation — the same object. And
 * time has exactly one driver.
 *
 * <p>No test asserts a tick length, a frame rate or an epoch: those are
 * pending numbers. What is asserted here is structure only.
 */
public class KernelClockTest {

    // ------------------------------------------------- clock is the kernel's

    @Test
    public void sessionReadsTimeFromKernelClock() {
        StubKernel k = new StubKernel();
        GameSession s = new GameSession(k);

        // the session's clock is literally the kernel's clock object
        assertSame(k.clock(), s.clock());
    }

    @Test
    public void sessionHasNoPrivateClockCopy() {
        StubKernel k = new StubKernel();
        GameSession s = new GameSession(k);

        s.tick(3.0);
        assertEquals(3.0, s.worldSeconds(), 1e-9);
        // same object, same reading — not a session-local accumulator
        assertEquals(k.clock().elapsedSeconds(), s.worldSeconds(), 1e-9);
    }

    @Test
    public void externalAdvanceIsVisibleToSession() {
        StubKernel k = new StubKernel();
        GameSession s = new GameSession(k);

        // whoever holds the clock can move it, and the session sees it
        k.clock().advance(7.5);
        assertEquals(7.5, s.worldSeconds(), 1e-9);
    }

    // ------------------------------------------------------- single driver

    @Test
    public void tickAdvancesTimeExactlyOnce() {
        StubKernel k = new StubKernel();
        GameSession s = new GameSession(k);

        s.tick(2.0);
        // one advance from tick(); the kernel step() must NOT add more
        assertEquals(1, k.stubClock().advanceCount());
        assertEquals(2.0, s.worldSeconds(), 1e-9);
    }

    @Test
    public void kernelStepAloneDoesNotMoveTheClock() {
        StubClock c = new StubClock();
        // a kernel that steps without advancing: time must stay put
        KernelBridge k = new KernelBridge() {
            @Override public void step() { /* no time change */ }
            @Override public void setPumpDemand(double v) { }
            @Override public void setAuxPumpDemand(double v) { }
            @Override public void scram() { }
            @Override public double powerMw() { return 0.0; }
            @Override public KernelClock clock() { return c; }
        };

        k.step();
        k.step();
        assertEquals(0.0, c.elapsedSeconds(), 1e-9);
        assertEquals(0, c.advanceCount());
    }

    @Test
    public void repeatedTicksAccumulateOnTheKernelClock() {
        StubKernel k = new StubKernel();
        GameSession s = new GameSession(k);

        s.tick(0.5);
        s.tick(1.5);
        assertEquals(2.0, s.worldSeconds(), 1e-9);
        assertEquals(2, k.stubClock().advanceCount());
    }

    // -------------------------------------------------------- clock guards

    @Test(expected = IllegalArgumentException.class)
    public void negativeAdvanceRejected() {
        new StubClock().advance(-1.0);
    }

    @Test(expected = IllegalArgumentException.class)
    public void negativeTickRejected() {
        new GameSession(new StubKernel()).tick(-1.0);
    }

    @Test
    public void zeroTickIsLegalAndMovesNothing() {
        StubKernel k = new StubKernel();
        GameSession s = new GameSession(k);
        s.tick(0.0);
        assertEquals(0.0, s.worldSeconds(), 1e-9);
        // the tick still reached the kernel: a zero-length tick is a real
        // instruction, not a no-op the caller sent by mistake
        assertEquals(1, k.stepCount());
    }

    // ------------------------------------------- timestamps read the clock

    @Test
    public void powerTransitionTimestampComesFromKernelClock() {
        StubKernel k = new StubKernel();
        GameSession s = new GameSession(k);

        k.clock().advance(12.0);
        s.onGridSignalLost();
        // stamped from the kernel's clock, not from a session-local sum
        assertEquals(12.0, s.lastPowerTransitionAt(), 1e-9);
    }

    @Test
    public void noTickLengthIsBakedIntoTheSeam() {
        // guard: the seam is structure. If a default tick length or frame
        // rate ever appears on this interface, it is a pending number
        // leaking into the naming layer.
        for (java.lang.reflect.Method m : KernelClock.class.getMethods()) {
            String n = m.getName();
            assertTrue("suspicious numeric seam method: " + n,
                    !n.contains("TickLength") && !n.contains("FrameRate")
                            && !n.contains("Interval") && !n.contains("Epoch"));
        }
        assertEquals("clock seam surface changed", 2,
                KernelClock.class.getMethods().length);
    }
}