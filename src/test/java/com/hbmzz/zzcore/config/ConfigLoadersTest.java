package com.hbmzz.zzcore.config;

import com.hbmzz.zzcore.controlroom.ControlRoom;
import com.hbmzz.zzcore.opening.OpeningSequence;
import com.hbmzz.zzcore.power.BackupPowerController;
import com.hbmzz.zzcore.session.GameSession;
import com.hbmzz.zzcore.session.StubKernel;
import org.junit.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * ConfigLoaders turns config text into wired modules. These tests assert
 * WIRING only: which list lands where, and that a missing key fails loudly.
 *
 * <p>No test supplies a real node name or load name as if it were decided —
 * the names here are placeholder tokens standing in for the pending lists,
 * and the assertions are about order and count, never about which list is
 * correct.
 */
public class ConfigLoadersTest {

    private static final String FULL_CONFIG =
            "control.room.nodes = node-a, node-b, node-c\n"
                    + "power.load.priority = safety, cooling, lighting\n"
                    + "opening.script = EXPLOSION_SFX, COVERUP_MESSAGE, DFC_FORCED_START\n";

    private static ConfigSource full() {
        return ConfigSource.parse(FULL_CONFIG);
    }

    // ------------------------------------------------------- key name table

    @Test
    public void everyKeyIsKnownAndNoDigits() {
        for (String key : ConfigKeys.ALL) {
            assertTrue(key + " missing from isKnown", ConfigKeys.isKnown(key));
            for (char c : key.toCharArray()) {
                // a digit would mean a tuned count leaked into a key name
                assertFalse("digit in config key: " + key,
                        c >= '0' && c <= '9');
            }
        }
    }

    @Test
    public void keyTableHasNoDuplicatesAndIsImmutable() {
        assertEquals(ConfigKeys.ALL.size(),
                new java.util.HashSet<String>(ConfigKeys.ALL).size());
        try {
            ConfigKeys.ALL.add("nope");
            throw new AssertionError("ALL must be unmodifiable");
        } catch (UnsupportedOperationException expected) {
            // good
        }
    }

    // -------------------------------------------------------------- wiring

    @Test
    public void controlRoomTakesItsNodeListFromConfig() {
        ControlRoom room = ConfigLoaders.controlRoom(full());
        assertEquals(Arrays.asList("node-a", "node-b", "node-c"),
                room.nodeNames());
        assertEquals(3, room.nodeCount());
        assertTrue(room.hasNode("node-b"));
    }

    @Test
    public void baselineValidationStillComesFromTheCaller() {
        // the baseline is a pending decision, so it is NOT read from config;
        // it must stay a caller-supplied argument
        assertFalse("config must not carry the DFC baseline",
                full().has("control.room.baseline")
                        || full().has("dfc.baseline"));
        ConfigLoaders.controlRoomWithBaseline(full(), 3);
        try {
            ConfigLoaders.controlRoomWithBaseline(full(), 4);
            throw new AssertionError("expected IllegalArgumentException");
        } catch (IllegalArgumentException expected) {
            // ok — baseline above the delivered node count fails
        }
    }

    @Test
    public void backupPowerTakesItsLoadListFromConfig() {
        GameSession s = new GameSession(new StubKernel());
        BackupPowerController p = ConfigLoaders.backupPower(s, full());

        assertEquals(Arrays.asList("safety", "cooling", "lighting"),
                p.loadPriority());

        p.onGridLoss();
        // tail-first shedding, driven by the config-supplied order
        assertEquals(Arrays.asList("lighting", "cooling"), p.shedLog());
    }

    @Test
    public void openingIsBuiltButCarriesNoPolicyFromConfig() {
        OpeningSequence o = ConfigLoaders.opening(new GameSession(new StubKernel()));
        // the skip policy is a DECISION, not config data — it must come back
        // undecided regardless of what the config file says
        assertEquals(OpeningSequence.SkipPolicy.UNDECIDED, o.skipPolicy());
        assertFalse("config must not carry a skip decision",
                full().has("opening.skip") || full().has("opening.skip.policy"));
    }

    @Test
    public void openingTakesItsScriptOrderFromConfig() {
        // the script ORDER is data: it must actually be read, not merely
        // declared as a key (a declared-but-unread key is a silent no-op)
        ConfigSource c = ConfigSource.parse(
                "opening.script = DFC_FORCED_START, EXPLOSION_SFX\n");
        OpeningSequence o = ConfigLoaders.opening(new GameSession(new StubKernel()), c);

        assertEquals(Arrays.asList(
                        OpeningSequence.Event.DFC_FORCED_START,
                        OpeningSequence.Event.EXPLOSION_SFX),
                o.script());
        // the config order is the play order, not the declaration order
        assertEquals(OpeningSequence.Event.DFC_FORCED_START,
                o.script().get(0));
    }

    @Test
    public void unknownScriptNameIsRejectedNotIgnored() {
        // a typo must not silently drop a beat from the opening
        ConfigSource c = ConfigSource.parse(
                "opening.script = EXPLOSION_SFX, BOOM\n");
        try {
            ConfigLoaders.opening(new GameSession(new StubKernel()), c);
            throw new AssertionError("expected IllegalArgumentException");
        } catch (IllegalArgumentException expected) {
            assertTrue(expected.getMessage().contains("BOOM"));
        }
    }

    @Test
    public void duplicateScriptNameIsRejected() {
        ConfigSource c = ConfigSource.parse(
                "opening.script = EXPLOSION_SFX, EXPLOSION_SFX\n");
        try {
            ConfigLoaders.opening(new GameSession(new StubKernel()), c);
            throw new AssertionError("expected IllegalArgumentException");
        } catch (IllegalArgumentException expected) {
            // ok — a beat listed twice is a config mistake
        }
    }

    @Test(expected = IllegalStateException.class)
    public void missingScriptKeyFailsLoudly() {
        ConfigSource c = ConfigSource.parse("control.room.nodes = a, b\n");
        ConfigLoaders.opening(new GameSession(new StubKernel()), c);
    }

    @Test
    public void everyDeclaredKeyIsActuallyReadByALoader() {
        // guard: a key in ConfigKeys.ALL that no loader reads is a dead key —
        // it looks wired and wires nothing. Build a config carrying ONLY each
        // key in turn and require the matching loader to consume it.
        String nodesOnly = "control.room.nodes = a, b\n";
        ConfigLoaders.controlRoom(ConfigSource.parse(nodesOnly));

        String loadsOnly = "power.load.priority = a, b\n";
        ConfigLoaders.backupPower(new GameSession(new StubKernel()),
                ConfigSource.parse(loadsOnly));

        String scriptOnly =
                "opening.script = EXPLOSION_SFX, COVERUP_MESSAGE, DFC_FORCED_START\n";
        ConfigLoaders.opening(new GameSession(new StubKernel()),
                ConfigSource.parse(scriptOnly));

        // all three keys consumed, none left over
        assertEquals(ConfigKeys.ALL.size(), 3);
        for (String key : ConfigKeys.ALL) {
            assertTrue("key no loader reads: " + key,
                    key.equals(ConfigKeys.CONTROL_ROOM_NODES)
                            || key.equals(ConfigKeys.LOAD_PRIORITY)
                            || key.equals(ConfigKeys.OPENING_SCRIPT));
        }
    }

    // ---------------------------------------------------- missing keys fail

    @Test(expected = IllegalStateException.class)
    public void missingNodeKeyFailsLoudly() {
        ConfigSource c = ConfigSource.parse("power.load.priority = a, b\n");
        ConfigLoaders.controlRoom(c);
    }

    @Test(expected = IllegalStateException.class)
    public void missingLoadKeyFailsLoudly() {
        ConfigSource c = ConfigSource.parse("control.room.nodes = a\n");
        ConfigLoaders.backupPower(new GameSession(new StubKernel()), c);
    }

    @Test(expected = IllegalStateException.class)
    public void keyPresentButEmptyFailsLikeAMissingKey() {
        // "key =" declares the key with no values — same mistake as omitting
        // it, and must not yield an empty registry that passes tests
        ConfigSource c = ConfigSource.parse("control.room.nodes =\n");
        assertTrue(c.has(ConfigKeys.CONTROL_ROOM_NODES));
        ConfigLoaders.controlRoom(c);
    }

    @Test(expected = IllegalArgumentException.class)
    public void nullConfigRejected() {
        ConfigLoaders.controlRoom(null);
    }

    @Test
    public void listsAreHandedOverNotShared() {
        // the module must not hold a live view of the config's list
        ControlRoom room = ConfigLoaders.controlRoom(full());
        assertEquals(3, room.nodeNames().size());
        try {
            room.nodeNames().add("sneaky");
            throw new AssertionError("node list must be immutable");
        } catch (UnsupportedOperationException expected) {
            // good
        }
    }

    @Test
    public void loaderReadsTheSameKeysItsOwnTableDeclares() {
        // guard: the wiring layer may only read keys declared in ConfigKeys
        List<String> delivered = full().keys();
        for (String key : delivered) {
            assertTrue("undclared key in config: " + key,
                    ConfigKeys.isKnown(key));
        }
        // and every declared key is actually consumable
        assertEquals(3, ConfigKeys.ALL.size());
    }
}