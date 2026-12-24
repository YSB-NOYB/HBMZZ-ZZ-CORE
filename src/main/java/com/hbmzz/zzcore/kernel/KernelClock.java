package com.hbmzz.zzcore.kernel;

/**
 * KernelClock — the session layer's read-only window onto the kernel's
 * simulated clock (zz-core v1, step 8).
 *
 * <p>Why this exists separately from {@link KernelBridge}: the bridge is
 * the COMMAND surface (step the simulation, drive pumps, scram). The clock
 * is a QUERY surface. Splitting them means a stub used to test commands
 * does not have to invent time, and a clock-only stub can be written
 * without implementing any actuation. Each half can be faked on its own.
 *
 * <p>STRUCTURE ONLY. This interface carries no tick length, no frame rate,
 * no epoch and no default interval — those are numbers, and the numbers
 * are pending the director's ruling. When a ruling lands it enters as a
 * configuration value behind {@code ConfigKeys}, not as a constant here.
 *
 * <p>The real implementation wraps the rbmk-sim kernel's own clock in the
 * adapter that lands with the dependency wiring step. Until then this is
 * an interface and nothing more.
 *
 * <p>SINGLE DRIVER rule: exactly one caller advances a given clock. In v1
 * that is {@code GameSession.tick}, which advances the clock and then
 * forwards the kernel tick. A kernel {@code step()} must NOT also move the
 * clock, or time would advance twice per tick and the session's idea of
 * "now" would drift from the kernel's — the exact bug this seam removed.
 */
public interface KernelClock {

    /**
     * Simulated seconds elapsed since the kernel session started.
     *
     * <p>Read-only telemetry. The session layer may observe this value but
     * must never set it: time belongs to the kernel, not to the state
     * machine that happens to be watching it.
     */
    double elapsedSeconds();

    /**
     * Advance the kernel clock by {@code dt} simulated seconds.
     *
     * <p>This is the seam a headless test drives: a test moves time
     * explicitly instead of waiting on wall-clock time, so tests stay
     * deterministic and fast. The real adapter maps this onto the kernel's
     * own tick accumulation.
     *
     * @param dt simulated seconds to advance; must not be negative
     * @throws IllegalArgumentException if {@code dt} is negative — time
     *         does not run backwards, and silently clamping a negative
     *         would hide a caller bug
     */
    void advance(double dt);
}