package com.hbmzz.zzcore.kernel;

/**
 * KernelBridge — session layer's narrow window onto the rbmk-sim kernel.
 *
 * <p>This interface exists so the session state machine is unit-testable
 * WITHOUT the kernel jar (headless tests run on a stub), and so the real
 * kernel adapter can be swapped without touching session code. The session
 * layer must never depend on kernel classes directly — only on this bridge.
 *
 * <p>Backing implementation wraps {@code com.hbmzz.rbmk.sim.Simulator}
 * (rbmk-sim main 1c0b905): setPumpDemand / setAuxPumpDemand / scram /
 * powerMw and friends are the existing hooks.
 */
public interface KernelBridge {

    /**
     * Advance the simulation by one kernel tick.
     */
    void step();

    /**
     * Command the main pumps' demand, 0.0 (stopped) .. 1.0 (full).
     */
    void setPumpDemand(double v);

    /**
     * Command the aux pumps' demand, 0.0 (stopped) .. 1.0 (full).
     */
    void setAuxPumpDemand(double v);

    /**
     * Emergency shutdown.
     */
    void scram();

    /**
     * Reactor thermal power in MW (read-only telemetry).
     */
    double powerMw();

    /**
     * The kernel's clock, as a read-only query seam (zz-core v1, step 8).
     *
     * <p>Returns the clock rather than a bare {@code double} so a test can
     * supply its own and observe how the session uses time, without
     * stubbing a number. Never null: a session with no clock would have to
     * special-case "no time", which is a branch no test would cover.
     */
    KernelClock clock();
}