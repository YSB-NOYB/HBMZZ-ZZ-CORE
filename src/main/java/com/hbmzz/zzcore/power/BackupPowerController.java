package com.hbmzz.zzcore.power;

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

    public BackupPowerController(GameSession session, List<String> loadPriority) {
        if (session == null) {
            throw new IllegalArgumentException("session must not be null");
        }
        if (loadPriority == null) {
            throw new IllegalArgumentException("loadPriority must not be null");
        }
        this.session = session;
        this.loadPriority = Collections.unmodifiableList(new ArrayList<>(loadPriority));
    }

    public List<String> loadPriority() {
        return loadPriority;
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
     * Handle grid restoration: session returns to NORMAL; the shed log
     * is cleared and loads come back in priority order.
     */
    public void onGridRestored() {
        session.onGridRestored();
        shedLog.clear();
    }

    private void shed(String load) {
        if (!shedLog.contains(load)) {
            shedLog.add(load);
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