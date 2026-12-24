package com.hbmzz.zzcore.kernel;

/**
 * Test-only kernel clock: an explicit fake clock with no dependence on
 * wall time, so session tests that touch time stay deterministic.
 *
 * <p>Lives in src/test — never in production code.
 */
public final class StubClock implements KernelClock {

    private double elapsed;

    /** How many times {@link #advance} was called (structural assertions). */
    private int advanceCount;

    @Override
    public double elapsedSeconds() {
        return elapsed;
    }

    @Override
    public void advance(double dt) {
        if (dt < 0) {
            throw new IllegalArgumentException("dt must be >= 0");
        }
        advanceCount++;
        elapsed += dt;
    }

    public int advanceCount() {
        return advanceCount;
    }
}