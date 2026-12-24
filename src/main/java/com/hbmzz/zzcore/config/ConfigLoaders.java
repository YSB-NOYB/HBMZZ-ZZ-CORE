package com.hbmzz.zzcore.config;

import com.hbmzz.zzcore.controlroom.ControlRoom;
import com.hbmzz.zzcore.opening.OpeningSequence;
import com.hbmzz.zzcore.power.BackupPowerController;
import com.hbmzz.zzcore.session.GameSession;

import java.util.List;

/**
 * ConfigLoaders — the single place config turns into wired-up objects
 * (zz-core v1, step 7).
 *
 * <p>Before this, {@link ConfigSource} could parse a config file but
 * nothing consumed it: every caller hand-built its own list. This closes
 * that gap. The three module factories read their list from config under
 * the {@link ConfigKeys} names and hand it to the module constructor.
 *
 * <p>Deliberate limits:
 * <ul>
 *   <li>No defaults. A missing key fails loudly instead of shipping an
 *       empty registry that would pass every test and nothing in-game.</li>
 *   <li>The DFC baseline count for {@link ControlRoom#validateAgainstBaseline}
 *       is NOT read from config — it is a pending decision, so it stays a
 *       caller-supplied argument. See {@link #controlRoomWithBaseline}.</li>
 *   <li>The opening skip policy is NOT read from config either. It is a
 *       decision, not a list; reading "allow" off a text file would let a
 *       config edit silently resolve a ruling the director has not made.
 *       {@link OpeningSequence} therefore comes back UNDECIDED. The script
 *       ORDER is data and IS read from config.</li>
 * </ul>
 */
public final class ConfigLoaders {

    private ConfigLoaders() {
    }

    /**
     * Build a control room from {@link ConfigKeys#CONTROL_ROOM_NODES}.
     *
     * @throws IllegalStateException when the key is absent or empty
     */
    public static ControlRoom controlRoom(ConfigSource config) {
        return new ControlRoom(nodes(config));
    }

    /**
     * Build a control room AND run baseline validation, with the baseline
     * count supplied by the caller rather than read from config.
     */
    public static ControlRoom controlRoomWithBaseline(ConfigSource config,
                                                      int dfcBaselineCount) {
        ControlRoom room = controlRoom(config);
        room.validateAgainstBaseline(dfcBaselineCount);
        return room;
    }

    /**
     * Build a backup-power controller from
     * {@link ConfigKeys#LOAD_PRIORITY}.
     *
     * @throws IllegalStateException when the key is absent or empty
     */
    public static BackupPowerController backupPower(GameSession session,
                                                     ConfigSource config) {
        return new BackupPowerController(session, loads(config));
    }

    /**
     * Build an opening sequence whose play order comes from
     * {@link ConfigKeys#OPENING_SCRIPT}.
     *
     * <p>The script ORDER is data, so it is read from config. What is NOT
     * read from config is the skip policy — that is a decision, not a list,
     * and the sequence comes back {@code UNDECIDED} either way.
     *
     * @throws IllegalStateException when the key is absent or empty
     */
    public static OpeningSequence opening(GameSession session,
                                          ConfigSource config) {
        return new OpeningSequence(session,
                OpeningSequence.parseScript(
                        require(config, ConfigKeys.OPENING_SCRIPT)));
    }

    /**
     * Build an opening sequence over every known event in declaration
     * order, with no config file. Use when no config has been delivered yet.
     */
    public static OpeningSequence opening(GameSession session) {
        return new OpeningSequence(session);
    }

    // ------------------------------------------------------------- raw lists

    /** Node names, in panel order. */
    public static List<String> nodes(ConfigSource config) {
        return require(config, ConfigKeys.CONTROL_ROOM_NODES);
    }

    /** Loads by priority, highest first. */
    public static List<String> loads(ConfigSource config) {
        return require(config, ConfigKeys.LOAD_PRIORITY);
    }

    private static List<String> require(ConfigSource config, String key) {
        if (config == null) {
            throw new IllegalArgumentException("config must not be null");
        }
        // require() already fails loudly on missing-or-empty; a config that
        // declares the key with no values is the same mistake as omitting it.
        return config.require(key);
    }
}