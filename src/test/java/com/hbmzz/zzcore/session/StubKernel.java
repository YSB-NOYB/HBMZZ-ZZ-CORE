package com.hbmzz.zzcore.session;

import com.hbmzz.zzcore.kernel.KernelBridge;
import com.hbmzz.zzcore.kernel.KernelClock;
import com.hbmzz.zzcore.kernel.StubClock;

/**
 * Recording stub kernel for headless tests: remembers every command the
 * session issued and advances a fake clock. No physics, no rbmk-sim
 * dependency — session tests must pass without the kernel jar.
 */
public final class StubKernel implements KernelBridge {

    public double lastPumpDemand = Double.NaN;
    public double lastAuxDemand = Double.NaN;
    private int scramCount = 0;
    private int stepCount = 0;

    @Override
    public void step() {
        stepCount++;
        // No time change here on purpose. The clock seam has exactly ONE
        // driver: whoever calls KernelClock.advance. A bare step advances
        // the simulation state, not the clock — otherwise a caller that
        // advances time and then steps would move time twice, and the two
        // would silently disagree about how long "now" is.
    }

    @Override
    public void setPumpDemand(double v) {
        lastPumpDemand = v;
    }

    @Override
    public void setAuxPumpDemand(double v) {
        lastAuxDemand = v;
    }

    @Override
    public void scram() {
        scramCount++;
    }

    @Override
    public double powerMw() {
        return 0.0;
    }

    /**
     * The stub's clock. Backed by a real {@link StubClock} so tests can
     * assert the session drove the KERNEL's time rather than keeping a
     * private copy.
     */
    private final StubClock clock = new StubClock();

    @Override
    public KernelClock clock() {
        return clock;
    }

    /** The stub clock, for tests that need to count advances. */
    public StubClock stubClock() {
        return clock;
    }

    public int stepCount() {
        return stepCount;
    }

    public int scramCount() {
        return scramCount;
    }
}