package com.hbmzz.zzcore.config;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * ConfigKeys — the names of the config keys the pending lists will live
 * under (zz-core v1, step 7).
 *
 * <p>This class pins KEY NAMES only. It contains no values, no defaults
 * and no counts: which node names exist, which loads are shed first and
 * whether the opening may be skipped are all pending the director's
 * ruling. When a ruling lands, the values appear in a config file under
 * these keys — this class does not change.
 *
 * <p>Keeping the keys in one place means the wiring layer and whatever
 * writes the config file agree on spelling without a hardcoded string
 * duplicated in three packages.
 */
public final class ConfigKeys {

    /** Control-room node names, in panel order. */
    public static final String CONTROL_ROOM_NODES = "control.room.nodes";

    /** Loads by priority, highest priority first. */
    public static final String LOAD_PRIORITY = "power.load.priority";

    /** Opening script event names, in play order. */
    public static final String OPENING_SCRIPT = "opening.script";

    /**
     * Every key this module reads. Tests iterate this to check that no
     * reader invents a key of its own.
     */
    public static final List<String> ALL;

    static {
        ALL = Collections.unmodifiableList(Arrays.asList(
                CONTROL_ROOM_NODES, LOAD_PRIORITY, OPENING_SCRIPT));
    }

    private ConfigKeys() {
    }

    /** True when the key belongs to this module's table. */
    public static boolean isKnown(String key) {
        return ALL.contains(key);
    }
}