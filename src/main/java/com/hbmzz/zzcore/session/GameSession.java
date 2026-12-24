package com.hbmzz.zzcore.session;

import com.hbmzz.zzcore.event.EventBus;
import com.hbmzz.zzcore.event.SessionEvents;
import com.hbmzz.zzcore.kernel.KernelBridge;

import java.util.Collections;
import java.util.Map;

/**
 * GameSession — headless "one game" state machine (zz-core v1, step 1).
 *
 * <p>No rendering, no I/O: pure state transitions + kernel calls, fully
 * unit-testable against a stub KernelBridge. Holds:
 *
 * <ul>
 *   <li>world clock (world time in simulated seconds);</li>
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
     * Optional publish/subscribe seam. Null means "nothing is listening"
     * and every emit site short-circuits; the session stays usable headless
     * without a bus attached.
     */
    private EventBus bus;

    private double worldSeconds = 0.0;
    private DfcPhase dfcPhase = DfcPhase.IDLE;
    private PowerState powerState = PowerState.NORMAL;

    private boolean mainPumpRunning = false;
    private boolean auxPumpRunning = false;

    /** Seconds the last power-state change was accepted (telemetry). */
    private double lastPowerTransitionAt = 0.0;

    public GameSession(KernelBridge kernel) {
        if (kernel == null) {
            throw new IllegalArgumentException("kernel bridge must not be null");
        }
        this.kernel = kernel;
    }

    /**
     * Attach the event bus. Passing null detaches it (headless use). Every
     * state change below emits through this bus when one is attached.
     */
    public void setEventBus(EventBus bus) {
        this.bus = bus;
    }

    public EventBus eventBus() {
        return bus;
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
     */
    public void tick(double dt) {
        if (dt < 0) {
            throw new IllegalArgumentException("dt must be >= 0");
        }
        worldSeconds += dt;
        kernel.step();
    }

    public double worldSeconds() {
        return worldSeconds;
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
            lastPowerTransitionAt = worldSeconds;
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
            lastPowerTransitionAt = worldSeconds;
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
            lastPowerTransitionAt = worldSeconds;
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
        lastPowerTransitionAt = worldSeconds;
        emit(SessionEvents.POWER_RESTORED);
    }

    public double lastPowerTransitionAt() {
        return lastPowerTransitionAt;
    }

    // ------------------------------------------------------------ telemetry

    /** Emergency shutdown passthrough (DFC RUNNING scenario). */
    public void scram() {
        kernel.scram();
    }

    public double reactorPowerMw() {
        return kernel.powerMw();
    }
}