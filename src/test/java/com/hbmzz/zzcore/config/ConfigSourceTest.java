package com.hbmzz.zzcore.config;

import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.UnsupportedEncodingException;
import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class ConfigSourceTest {

    @Test
    public void parsesKeyWithMultipleValues() {
        ConfigSource c = ConfigSource.parse("nodes = alpha, beta, gamma\n");

        assertTrue(c.has("nodes"));
        assertEquals(Arrays.asList("alpha", "beta", "gamma"), c.values("nodes"));
    }

    @Test
    public void skipsCommentsAndBlankLines() {
        ConfigSource c = ConfigSource.parse(
                "# a comment\n\nnodes = a\n   \n# another\nloads = x\n");

        assertEquals(2, c.keys().size());
        assertEquals(Arrays.asList("a"), c.values("nodes"));
    }

    @Test
    public void keyWithEmptyValueIsEmptyListNotError() {
        ConfigSource c = ConfigSource.parse("nodes =\n");

        assertTrue(c.has("nodes"));
        assertEquals(0, c.values("nodes").size());
    }

    @Test
    public void absentKeyYieldsEmptyListNeverAGuess() {
        ConfigSource c = ConfigSource.parse("nodes = a\n");

        assertFalse(c.has("missing"));
        assertEquals(0, c.values("missing").size());
        assertEquals("", c.firstOrEmpty("missing"));
    }

    @Test
    public void trailingCommasAndSpacesAreTrimmed() {
        ConfigSource c = ConfigSource.parse("nodes =  a , , b ,\n");

        assertEquals(Arrays.asList("a", "b"), c.values("nodes"));
    }

    @Test
    public void valueContainingEqualsSignIsKept() {
        ConfigSource c = ConfigSource.parse("label = a=b, c\n");

        assertEquals(Arrays.asList("a=b", "c"), c.values("label"));
    }

    @Test(expected = IllegalArgumentException.class)
    public void missingSeparatorRejected() {
        ConfigSource.parse("nodes alpha\n");
    }

    @Test(expected = IllegalArgumentException.class)
    public void duplicateKeyRejected() {
        ConfigSource.parse("nodes = a\nnodes = b\n");
    }

    @Test(expected = IllegalArgumentException.class)
    public void emptyKeyRejected() {
        ConfigSource.parse("  = a\n");
    }

    @Test(expected = IllegalStateException.class)
    public void requireFailsOnMissingKey() {
        ConfigSource.parse("nodes = a\n").require("loads");
    }

    @Test(expected = IllegalStateException.class)
    public void requireFailsOnEmptyKey() {
        ConfigSource.parse("loads =\n").require("loads");
    }

    @Test
    public void firstOrEmptyReturnsFirst() {
        ConfigSource c = ConfigSource.parse("mode = manual, auto\n");

        assertEquals("manual", c.firstOrEmpty("mode"));
    }

    @Test
    public void streamIsReadAsUtf8() throws IOException, UnsupportedEncodingException {
        // a Chinese node name must survive the round trip; reading this as
        // GBK would mojibake the key and silently break a name lookup
        String text = "控制室节点 = 主控台, 备用盘\n";
        byte[] utf8 = text.getBytes("UTF-8");
        ConfigSource c = ConfigSource.parseStream(new ByteArrayInputStream(utf8));

        assertTrue(c.has("控制室节点"));
        assertEquals(Arrays.asList("主控台", "备用盘"), c.values("控制室节点"));
    }

    @Test
    public void parseBytesDecodesUtf8() throws UnsupportedEncodingException {
        String text = "loads = 安全, 冷却\n";
        ConfigSource c = ConfigSource.parseBytes(text.getBytes("UTF-8"));

        assertEquals(Arrays.asList("安全", "冷却"), c.values("loads"));
    }

    @Test
    public void textRoundTrips() {
        String text = "nodes = a, b\nloads = x\n";
        ConfigSource c = ConfigSource.parse(text);

        assertEquals(text, c.toText());
        assertEquals(text, ConfigSource.parse(c.toText()).toText());
    }

    @Test(expected = IllegalArgumentException.class)
    public void nullTextRejected() {
        ConfigSource.parse(null);
    }

    @Test(expected = IllegalArgumentException.class)
    public void nullStreamRejected() throws IOException {
        ConfigSource.parseStream(null);
    }

    @Test
    public void keyOrderFollowsFileOrder() {
        ConfigSource c = ConfigSource.parse("z = 1\na = 2\nm = 3\n");

        assertEquals(Arrays.asList("z", "a", "m"), c.keys());
    }

    @Test
    public void listsAreImmutable() {
        ConfigSource c = ConfigSource.parse("nodes = a\n");
        List<String> v = c.values("nodes");
        try {
            v.add("b");
            throw new AssertionError("list should be immutable");
        } catch (UnsupportedOperationException expected) {
            // good
        }
    }

    @Test
    public void noDefaultsBakedIn() {
        // guard: an empty config yields nothing. The pending lists (node
        // names, load order) must come from config, never from a default.
        ConfigSource c = ConfigSource.parse("");

        assertEquals(0, c.keys().size());
        assertFalse(c.has("nodes"));
        assertFalse(c.has("loads"));
    }
}