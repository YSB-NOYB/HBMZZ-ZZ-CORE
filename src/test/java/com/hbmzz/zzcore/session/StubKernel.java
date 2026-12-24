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

    /**
     * Optional callback fired the instant scram() is entered. Tests use it
     * to see the world from INSIDE the kernel call, which is the only way
     * to tell an emit that happened before the command from one that
     * happened after. Null by default.
     */
    private Runnable onScram;

    /**
     * Latched true once scram() has been entered, so a listener can ask
     * "had the command taken effect yet?" without racing the callback.
     */
    private boolean scramEntered = false;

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
        scramEntered = true;
        if (onScram != null) {
            onScram.run();
        }
    }

    /** True once scram() has been entered at least once. */
    public boolean heardScramAtEntry() {
        return scramEntered;
    }

    /**
     * Install a callback invoked on entering scram(). Passing null clears
     * it.
     */
    public void setOnScram(Runnable r) {
        onScram = r;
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