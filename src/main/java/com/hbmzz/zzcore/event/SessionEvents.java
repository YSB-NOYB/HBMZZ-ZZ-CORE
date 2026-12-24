package com.hbmzz.zzcore.event;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * SessionEvents — the name table every headless class emits through the
 * {@link EventBus}, and every renderer subscribes to.
 *
 * <p>These are NAMES, not parameters. No event carries a numeric value
 * here; the DFC / NTMCE parameter naming is a pending ruling from the
 * director. When that lands, the emitted event NAMES may be renamed at
 * the emit sites and this table is the single place to do it.
 *
 * <p>The table is deliberately over-inclusive for now: {@link #ALL} lets
 * tests subscribe to everything at once, so a renderer binding written
 * today does not have to be edited every time a new name appears.
 */
public final class SessionEvents {

    // ---------------------------------------------------------- DFC lifecycle
    public static final String DFC_FORCED_START = "dfc.forced_start";
    public static final String DFC_BEGAN_RUNNING = "dfc.began_running";

    // ------------------------------------------------------- pump commands
    public static final String MAIN_PUMP_START = "pump.main.start";
    public static final String MAIN_PUMP_STOP = "pump.main.stop";
    public static final String AUX_PUMP_START = "pump.aux.start";
    public static final String AUX_PUMP_STOP = "pump.aux.stop";

    // ------------------------------------------------- standby power states
    public static final String POWER_GRID_LOSS = "power.grid_loss";
    public static final String POWER_TRANSFER_BEGIN = "power.transfer_begin";
    public static final String POWER_TRANSFER_DONE = "power.transfer_done";
    public static final String POWER_RESTORED = "power.restored";

    // ------------------------------------------------------- load shedding
    public static final String LOAD_SHED = "load.shed";
    public static final String LOAD_RESTORED = "load.restored";

    // ----------------------------------------------------- emergency stop
    /**
     * Emergency shutdown. Named {@code scram.emergency_stop} rather than a
     * bare {@code scram} so the table keeps its dotted-name convention.
     */
    public static final String SCRAM = "scram.emergency_stop";

    // ------------------------------------------------------ opening script
    public static final String OPENING_EVENT = "opening.event";
    public static final String OPENING_SKIPPED = "opening.skipped";

    /**
     * Every name in the table. Used by tests and by a renderer that wants
     * to log everything.
     */
    public static final List<String> ALL;

    static {
        List<String> all = Arrays.asList(
                DFC_FORCED_START, DFC_BEGAN_RUNNING,
                MAIN_PUMP_START, MAIN_PUMP_STOP,
                AUX_PUMP_START, AUX_PUMP_STOP,
                POWER_GRID_LOSS, POWER_TRANSFER_BEGIN,
                POWER_TRANSFER_DONE, POWER_RESTORED,
                LOAD_SHED, LOAD_RESTORED,
                SCRAM,
                OPENING_EVENT, OPENING_SKIPPED);
        ALL = Collections.unmodifiableList(all);
    }

    private SessionEvents() {
    }

    /** True when the name appears in the table. */
    public static boolean isKnown(String name) {
        return ALL.contains(name);
    }
}