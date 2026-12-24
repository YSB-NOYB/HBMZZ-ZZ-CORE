package com.hbmzz.zzcore.session;

import com.hbmzz.zzcore.event.BusInheritor;
import com.hbmzz.zzcore.event.EmitTiming;
import com.hbmzz.zzcore.event.EventBus;
import com.hbmzz.zzcore.event.SessionEvents;
import com.hbmzz.zzcore.kernel.KernelBridge;
import com.hbmzz.zzcore.kernel.KernelClock;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * GameSession — headless "one game" state machine (zz-core v1, step 1).
 *
 * <p>No rendering, no I/O: pure state transitions + kernel calls, fully
 * unit-testable against a stub KernelBridge. Holds:
 *
 * <ul>
 *   <li>world clock — read through the {@link KernelClock} seam, never
 *       held as a private copy;</li>
 *   <li>DFC forced-start flow (idle → forced → running);</li>
 *   <li>main / aux pump start-stop commands routed to the kernel;</li>
 *   <li>standby power state machine
 *       NORMAL → GRID_LOSS → TRANSFER → BACKUP, plus restoration.</li>
 * </ul>
 *
 * <p>Design rule: the four pending decisions (opening skip, node list,
 * pump-position persistence, performance floor) are NOT encoded here.
 * Pump position is session state only; persistence would be an explicit
 * save/load seam added after the director confirms it.
 */
public final class GameSession {

    /** Where the DFC forced-start flow is. */
    public enum DfcPhase { IDLE, FORCED, RUNNING }

    /** Standby-power state machine state. */
    public enum PowerState { NORMAL, GRID_LOSS, TRANSFER, BACKUP }

    private final KernelBridge kernel;

    /**
     * Where the session reads world time from. The kernel owns time; the
     * session only observes it. Before this seam the session summed its own
     * {@code dt} into a private field, so its idea of "now" could drift from
     * the kernel's. There is no private copy left.
     */
    private final KernelClock clock;

    /**
     * Optional publish/subscribe seam. Null means "nothing is listening"
     * and every emit site short-circuits; the session stays usable headless
     * without a bus attached.
     */
    private EventBus bus;

    private DfcPhase dfcPhase = DfcPhase.IDLE;
    private PowerState powerState = PowerState.NORMAL;

    private boolean mainPumpRunning = false;
    private boolean auxPumpRunning = false;

    /** Seconds the last power-state change was accepted (telemetry). */
    private double lastPowerTransitionAt = 0.0;

    /**
     * When the scram event reaches the bus relative to the kernel call.
     * UNDECIDED until Faggy rules; see {@link EmitTiming}.
     */
    private EmitTiming scramEmitTiming = EmitTiming.UNDECIDED;

    public GameSession(KernelBridge kernel) {
        if (kernel == null) {
            throw new IllegalArgumentException("kernel bridge must not be null");
        }
        this.kernel = kernel;
        // The bridge hands over its clock. The session never invents one and
        // keeps no second copy — one clock, one source of truth.
        this.clock = kernel.clock();
    }

    /**
     * Attach the event bus. Passing null detaches it (headless use). Every
     * state change below emits through this bus when one is attached.
     *
     * <p>Attaching also hands the same bus to every module already built on
     * this session, so one bus serves the whole plant. Without this the
     * caller would have to remember to attach the session AND the opening
     * script AND the backup-power controller, and forgetting one would not
     * throw — that module would simply go silent on the bus.
     */
    public void setEventBus(EventBus bus) {
        this.bus = bus;
        if (bus != null) {
            // Propagate to modules already built. Null is NOT propagated:
            // detaching the session must not reach back into modules the
            // caller may have wired to a bus of their own.
            for (BusInheritor m : inheritors) {
                m.adoptBus(bus);
            }
        }
    }

    public EventBus eventBus() {
        return bus;
    }

    /**
     * A module that takes its bus from the session rather than from its
     * caller. Registered at construction, unregistered when the module's
     * own bus is explicitly set (an explicit choice beats inheritance).
     */
    private final List<BusInheritor> inheritors =
            new ArrayList<BusInheritor>();

    /**
     * Register a module to inherit this session's bus. Called from a module
     * constructor.
     */
    public void registerBusInheritor(BusInheritor m) {
        if (m == null) {
            throw new IllegalArgumentException("inheritor must not be null");
        }
        if (!inheritors.contains(m)) {
            inheritors.add(m);
        }
        // a module built AFTER the bus was attached still needs it
        if (bus != null) {
            m.adoptBus(bus);
        }
    }

    /**
     * Stop a module from inheriting. Called when the module's bus is set
     * explicitly, so an override does not get stomped by the next attach.
     */
    public void unregisterBusInheritor(BusInheritor m) {
        inheritors.remove(m);
    }

    /** Modules currently inheriting this session's bus (telemetry / tests). */
    public int busInheritorCount() {
        return inheritors.size();
    }

    private void emit(String name) {
        emit(name, null);
    }

    private void emit(String name, Map<String, String> payload) {
        if (bus != null) {
            bus.emit(name, payload);
        }
    }

    /** Payload carrying one string-valued fact — never a number. */
    private static Map<String, String> fact(String key, String value) {
        return Collections.singletonMap(key, value);
    }

    // ---------------------------------------------------------------- clock

    /**
     * Advance world time by {@code dt} seconds and forward one kernel tick
     * while the plant is not frozen. Pump demands survive across ticks;
     * the kernel owns motor inertia.
     *
     * <p>The advance goes to the KERNEL CLOCK, not to a session-local
     * counter: the session asks time to move and then reads it back from
     * the same object. What that {@code dt} means in wall-clock or
     * simulation terms, and what a kernel tick is worth, are pending
     * numbers — this method carries neither.
     */
    public void tick(double dt) {
        if (dt < 0) {
            throw new IllegalArgumentException("dt must be >= 0");
        }
        clock.advance(dt);
        kernel.step();
    }

    /**
     * World time in simulated seconds, read from the kernel clock.
     */
    public double worldSeconds() {
        return clock.elapsedSeconds();
    }

    /**
     * The clock seam the session reads time through. Exposed so a caller
     * can attach the same clock object to other listeners; the session
     * itself only reads it.
     */
    public KernelClock clock() {
        return clock;
    }

    // ------------------------------------------------------ DFC forced start

    public DfcPhase dfcPhase() {
        return dfcPhase;
    }

    /**
     * Director's order: force-start DFC from IDLE. Ignored in other phases
     * (idempotent re-issue, no state churn).
     */
    public void forceStartDfc() {
        if (dfcPhase == DfcPhase.IDLE) {
            dfcPhase = DfcPhase.FORCED;
            emit(SessionEvents.DFC_FORCED_START);
        }
    }

    /**
     * Operator takes the controls: FORCED → RUNNING. Only meaningful once
     * the forced flow has begun; RUNNING is terminal for v1.
     */
    public boolean beginRunning() {
        if (dfcPhase == DfcPhase.FORCED) {
            dfcPhase = DfcPhase.RUNNING;
            emit(SessionEvents.DFC_BEGAN_RUNNING);
            return true;
        }
        return false;
    }

    // ------------------------------------------------------------------ pumps

    public boolean mainPumpRunning() {
        return mainPumpRunning;
    }

    public boolean auxPumpRunning() {
        return auxPumpRunning;
    }

    /**
     * Start / stop the main pumps. Demand 0.0 / 1.0 — the kernel ramps
     * motor inertia itself. No persistence in v1 (pending decision).
     */
    public void setMainPump(boolean running) {
        mainPumpRunning = running;
        kernel.setPumpDemand(running ? 1.0 : 0.0);
        emit(running ? SessionEvents.MAIN_PUMP_START : SessionEvents.MAIN_PUMP_STOP);
    }

    /**
     * Start / stop the aux pumps.
     */
    public void setAuxPump(boolean running) {
        auxPumpRunning = running;
        kernel.setAuxPumpDemand(running ? 1.0 : 0.0);
        emit(running ? SessionEvents.AUX_PUMP_START : SessionEvents.AUX_PUMP_STOP);
    }

    // --------------------------------------------------------- standby power

    public PowerState powerState() {
        return powerState;
    }

    /**
     * Grid signal lost: NORMAL → GRID_LOSS. From BACKUP (already running
     * on standby) the signal loss is a no-op — standby is not disturbed.
     */
    public void onGridSignalLost() {
        if (powerState == PowerState.NORMAL) {
            powerState = PowerState.GRID_LOSS;
            lastPowerTransitionAt = worldSeconds();
            emit(SessionEvents.POWER_GRID_LOSS);
        }
    }

    /**
     * Begin transfer to standby: GRID_LOSS → TRANSFER. The aux pump is
     * started as part of the transfer (standby feed). TRANSFER is an
     * observable intermediate state; it advances via {@link #confirmTransferDone}.
     */
    public void beginTransferToBackup() {
        if (powerState == PowerState.GRID_LOSS) {
            powerState = PowerState.TRANSFER;
            lastPowerTransitionAt = worldSeconds();
            setAuxPump(true);
            emit(SessionEvents.POWER_TRANSFER_BEGIN);
        }
    }

    /**
     * Transfer complete: TRANSFER → BACKUP.
     */
    public void confirmTransferDone() {
        if (powerState == PowerState.TRANSFER) {
            powerState = PowerState.BACKUP;
            lastPowerTransitionAt = worldSeconds();
            emit(SessionEvents.POWER_TRANSFER_DONE);
        }
    }

    /**
     * Grid restored: any non-NORMAL state → NORMAL. If the standby feed
     * was started (TRANSFER or BACKUP — the pump goes on during transfer),
     * it is stopped on restoration.
     */
    public void onGridRestored() {
        if (powerState == PowerState.NORMAL) {
            return;
        }
        if (powerState == PowerState.TRANSFER || powerState == PowerState.BACKUP) {
            setAuxPump(false);
        }
        powerState = PowerState.NORMAL;
        lastPowerTransitionAt = worldSeconds();
        emit(SessionEvents.POWER_RESTORED);
    }

    public double lastPowerTransitionAt() {
        return lastPowerTransitionAt;
    }

    // ------------------------------------------------------------ telemetry

    /**
     * Emergency shutdown passthrough (DFC RUNNING scenario).
     *
     * <p>Emitted on the bus: a scram is the single most consequential
     * thing that can happen to a session, and a renderer that does not hear
     * about it would keep drawing a running plant.
     *
     * <p><b>ORDERING IS PENDING A RULING.</b> Whether the event goes out
     * before or after {@code kernel.scram()} is not settled; it is with
     * Faggy, and the answer changes what every listener sees. Call
     * {@link #setScramEmitTiming} to make the session honour a chosen
     * {@link EmitTiming}; the default is {@link EmitTiming#UNDECIDED}, which
     * refuses to pretend the question was answered. See
     * {@link ScramTimingException} for what that refusal looks like.
     */
    public void scram() {
        EmitTiming timing = scramEmitTiming;
        if (timing == EmitTiming.UNDECIDED) {
            throw new ScramTimingException(
                    "scram emit timing is undecided: either rule it (Faggy) "
                            + "or call setScramEmitTiming() with an explicit "
                            + "order. Refusing to guess so the current code "
                            + "order does not quietly become the conclusion.");
        }
        if (timing == EmitTiming.BEFORE_KERNEL) {
            emit(SessionEvents.SCRAM);
            kernel.scram();
        } else {
            kernel.scram();
            emit(SessionEvents.SCRAM);
        }
    }

    /**
     * Choose when the scram event reaches the bus relative to the kernel
     * call. This is the seam the pending ruling will fill.
     *
     * <p>Passing {@link EmitTiming#UNDECIDED} puts the session back into
     * the refusing state — useful in tests that want to prove the refusal
     * still works.
     */
    public void setScramEmitTiming(EmitTiming timing) {
        if (timing == null) {
            throw new IllegalArgumentException("emit timing must not be null");
        }
        this.scramEmitTiming = timing;
    }

    /** The currently chosen scram timing, {@code UNDECIDED} until ruled. */
    public EmitTiming scramEmitTiming() {
        return scramEmitTiming;
    }

    public double reactorPowerMw() {
        return kernel.powerMw();
    }
}