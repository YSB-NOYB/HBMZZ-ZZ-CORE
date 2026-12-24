package com.hbmzz.zzcore.config;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.BufferedReader;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * ConfigSource — reads the plain-text "key = value, value" config files
 * that supply the pending lists (control-room node names, load priority
 * order, opening event names).
 *
 * <p>Why a hand-rolled parser: the four pending decisions are exactly the
 * things that live in config, so the format stays trivially readable and
 * diffable — no dependency, no schema, no version negotiation. Lines are
 * {@code key = v1, v2, ...}; {@code #} starts a comment; blank lines skip.
 *
 * <p>UTF-8 is forced on every read. This is the same trap the build layer
 * guards against for javac: a config file with Chinese node names read as
 * GBK yields mojibake keys that then silently fail a name lookup. Pinning
 * the charset here means callers cannot get it wrong by omission.
 *
 * <p>This class holds NO defaults. An unknown key is not invented; a
 * missing key is reported, not guessed.
 */
public final class ConfigSource {

    private static final Charset CHARSET = Charset.forName("UTF-8");

    private final Map<String, List<String>> values;

    private ConfigSource(Map<String, List<String>> values) {
        this.values = values;
    }

    /**
     * Parse config text. Duplicate keys are a hard error — silently keeping
     * the last one would hide a config mistake.
     *
     * @throws IllegalArgumentException on a duplicate key or a line with
     *         no separator
     */
    public static ConfigSource parse(String text) {
        if (text == null) {
            throw new IllegalArgumentException("config text must not be null");
        }
        Map<String, List<String>> out = new LinkedHashMap<String, List<String>>();
        int lineNo = 0;
        for (String raw : text.split("\n", -1)) {
            lineNo++;
            String line = raw.trim();
            if (line.isEmpty() || line.startsWith("#")) {
                continue;
            }
            int eq = line.indexOf('=');
            if (eq < 0) {
                throw new IllegalArgumentException(
                        "line " + lineNo + ": expected 'key = value', got: " + line);
            }
            String key = line.substring(0, eq).trim();
            if (key.isEmpty()) {
                throw new IllegalArgumentException("line " + lineNo + ": empty key");
            }
            if (out.containsKey(key)) {
                throw new IllegalArgumentException(
                        "line " + lineNo + ": duplicate key '" + key + "'");
            }
            List<String> vals = new ArrayList<String>();
            String tail = line.substring(eq + 1).trim();
            if (!tail.isEmpty()) {
                for (String v : tail.split(",")) {
                    String t = v.trim();
                    if (!t.isEmpty()) {
                        vals.add(t);
                    }
                }
            }
            out.put(key, Collections.unmodifiableList(vals));
        }
        return new ConfigSource(out);
    }

    /** Read and parse an InputStream. Closed by this method. */
    public static ConfigSource parseStream(InputStream in) throws IOException {
        if (in == null) {
            throw new IllegalArgumentException("input stream must not be null");
        }
        try {
            BufferedReader r = new BufferedReader(
                    new InputStreamReader(in, CHARSET));
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = r.readLine()) != null) {
                sb.append(line).append('\n');
            }
            return parse(sb.toString());
        } finally {
            in.close();
        }
    }

    /**
     * Parse config text from bytes, decoded as UTF-8. Byte-level entry
     * point: a file read off disk keeps its encoding until here.
     */
    public static ConfigSource parseBytes(byte[] bytes) {
        if (bytes == null) {
            throw new IllegalArgumentException("bytes must not be null");
        }
        return parse(new String(bytes, CHARSET));
    }

    /**
     * Values for a key. An absent key yields an empty list, never a
     * guessed value — callers validate presence explicitly.
     */
    public List<String> values(String key) {
        List<String> v = values.get(key);
        return v == null ? Collections.<String>emptyList() : v;
    }

    /** True when the key is present, even if its value list is empty. */
    public boolean has(String key) {
        return values.containsKey(key);
    }

    /**
     * Require a key to be present and non-empty.
     *
     * @throws IllegalStateException when the key is missing or empty
     */
    public List<String> require(String key) {
        List<String> v = values(key);
        if (v.isEmpty()) {
            throw new IllegalStateException("required config key missing or empty: " + key);
        }
        return v;
    }

    /** Single-valued key, or empty when absent. */
    public String firstOrEmpty(String key) {
        List<String> v = values(key);
        return v.isEmpty() ? "" : v.get(0);
    }

    /** All keys, in file order (telemetry / debugging). */
    public List<String> keys() {
        return Collections.unmodifiableList(
                new ArrayList<String>(values.keySet()));
    }

    /** Round-trip helper for tests: re-serialise to canonical text. */
    public String toText() {
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, List<String>> e : values.entrySet()) {
            sb.append(e.getKey()).append(" = ");
            for (int i = 0; i < e.getValue().size(); i++) {
                if (i > 0) {
                    sb.append(", ");
                }
                sb.append(e.getValue().get(i));
            }
            sb.append('\n');
        }
        return sb.toString();
    }
}