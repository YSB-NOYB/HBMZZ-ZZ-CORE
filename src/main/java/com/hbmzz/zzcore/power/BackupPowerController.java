package com.hbmzz.zzcore.power;

import com.hbmzz.zzcore.event.BusInheritor;
import com.hbmzz.zzcore.event.EventBus;
import com.hbmzz.zzcore.event.SessionEvents;
import com.hbmzz.zzcore.session.GameSession;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * BackupPowerController — pumps & standby closure (zz-core v1, step 4
 * skeleton). Binds the session's power state machine to load-shedding
 * policy during a grid loss.
 *
 * <p>Load priority ORDER is configurable, not hardcoded: the caller
 * supplies an ordered list of load names; shed proceeds from the tail
 * (lowest priority) forward. What the list CONTAINS is pending the
 * director's ruling — this class ships with no built-in names.
 *
 * <p>Pump positions remain session-only state: NO persistence is done
 * here (persistence is a pending decision; when ruled on, it lands as
 * an explicit save/load seam, not baked into the state machine).
 */
public final class BackupPowerController {

    /** Ordered loads, highest priority first. Caller-supplied. */
    private final List<String> loadPriority;

    private final GameSession session;
    private final List<String> shedLog = new ArrayList<>();

    /**
     * Bus used for load-shed notifications only. The session carries its
     * own bus for state-machine events; this one is inherited from it so a
     * caller wires up a single bus. Null = nothing listening.
     */
    private EventBus bus;

    /**
     * Stable handle for this module's inheritance, so an explicit
     * {@link #setEventBus} can withdraw exactly this registration.
     */
    private final BusInheritor inheritance =
            new BusInheritor() {
                @Override
                public void adoptBus(EventBus bus) {
                    BackupPowerController.this.bus = bus;
                }
            };

    public BackupPowerController(GameSession session, List<String> loadPriority) {
        if (session == null) {
            throw new IllegalArgumentException("session must not be null");
        }
        if (loadPriority == null) {
            throw new IllegalArgumentException("loadPriority must not be null");
        }
        this.session = session;
        this.loadPriority = Collections.unmodifiableList(new ArrayList<>(loadPriority));
        session.registerBusInheritor(inheritance);
    }

    public List<String> loadPriority() {
        return loadPriority;
    }

    /**
     * Override the inherited bus — normally you do NOT call this, the
     * controller takes the session's bus on its own. Passing null detaches
     * and stops inheritance, so an explicit choice survives the next
     * {@code session.setEventBus}.
     */
    public void setEventBus(EventBus bus) {
        this.bus = bus;
        session.unregisterBusInheritor(inheritance);
    }

    private void emit(String name, String load) {
        if (bus != null) {
            bus.emit(name, Collections.singletonMap("load", load));
        }
    }

    /**
     * Handle grid signal loss: notify the session state machine and shed
     * loads from the tail (lowest priority) until the standby feed can
     * carry what remains. Shed count is decided by the load list length,
     * not by a hardcoded number.
     */
    public void onGridLoss() {
        session.onGridSignalLost();
        // v1 skeleton: full shed of every load except the standby-critical
        // head entry is the default behaviour; refined policy comes with
        // the director's load list.
        for (int i = loadPriority.size() - 1; i >= 1; i--) {
            shed(loadPriority.get(i));
        }
        session.beginTransferToBackup();
    }

    /**
     * Handle grid restoration: session returns to NORMAL, the shed log is
     * cleared, and loads come back in reverse-shed order (last off, first
     * back). The priority list decides WHO gets shed, not the order loads
     * return — returning them last-off-first-back mirrors the outage.
     */
    public void onGridRestored() {
        session.onGridRestored();
        // Reverse-shed order: walk the shed log backwards so the last load
        // shed is the first load restored (LIFO), mirroring the outage.
        for (int i = shedLog.size() - 1; i >= 0; i--) {
            emit(SessionEvents.LOAD_RESTORED, shedLog.get(i));
        }
        shedLog.clear();
    }

    private void shed(String load) {
        if (!shedLog.contains(load)) {
            shedLog.add(load);
            emit(SessionEvents.LOAD_SHED, load);
        }
    }

    /** Loads currently shed, lowest priority first (shed order). */
    public List<String> shedLog() {
        return Collections.unmodifiableList(new ArrayList<>(shedLog));
    }

    /**
     * Operator-driven pump buttons route through the session; exposed
     * here so the control-room binding layer has one place to call.
     */
    public void mainPumpButton(boolean running) {
        session.setMainPump(running);
    }

    public void auxPumpButton(boolean running) {
        session.setAuxPump(running);
    }
}