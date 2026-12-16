package org.telegram.ai;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.junit.Test;

/** Covers what a model actually returns, including the sloppy shapes. */
public class AiThemeSpecTest {

    @Test
    public void parsesACleanAnswer() throws Exception {
        final String answer = "{\"name\":\"Midnight Indigo\",\"dark\":true,"
                + "\"accent\":\"#5B6CF5\",\"accent2\":\"#7C8DFF\","
                + "\"outBubble\":[\"#3D4BD0\",\"#5B6CF5\"],"
                + "\"background\":[\"#101223\",\"#1A1D3A\"],"
                + "\"backgroundRotation\":90}";

        final AiThemeSpec spec = AiThemeSpec.parse(answer);

        assertEquals("Midnight Indigo", spec.name);
        assertTrue(spec.dark);
        assertEquals(0xFF5B6CF5, spec.accentColor);
        assertEquals(0xFF7C8DFF, spec.accentColor2);
        assertArrayEquals(new int[]{0xFF3D4BD0, 0xFF5B6CF5}, spec.outBubbleColors);
        assertArrayEquals(new int[]{0xFF101223, 0xFF1A1D3A}, spec.backgroundColors);
        assertEquals(90, spec.backgroundRotation);
    }

    @Test
    public void stripsMarkdownCodeFence() throws Exception {
        final String answer = "```json\n{\"accent\":\"#112233\"}\n```";

        assertEquals(0xFF112233, AiThemeSpec.parse(answer).accentColor);
    }

    @Test
    public void fallsBackWhenOptionalFieldsAreMissing() throws Exception {
        final AiThemeSpec spec = AiThemeSpec.parse("{\"accent\":\"#AABBCC\"}");

        assertEquals("AI theme", spec.name);
        assertFalse(spec.dark);
        assertEquals(0, spec.accentColor2);
        // With no bubble colours given, the accent itself is used.
        assertArrayEquals(new int[]{0xFFAABBCC}, spec.outBubbleColors);
        assertEquals(0, spec.backgroundColors.length);
        assertEquals(45, spec.backgroundRotation);
    }

    @Test
    public void rejectsAnswerWithoutAccent() {
        try {
            AiThemeSpec.parse("{\"name\":\"No colours here\"}");
            fail("expected MalformedException");
        } catch (AiThemeSpec.MalformedException expected) {
            assertTrue(expected.getMessage().contains("accent"));
        }
    }

    @Test
    public void rejectsEmptyAnswer() {
        try {
            AiThemeSpec.parse("   ");
            fail("expected MalformedException");
        } catch (AiThemeSpec.MalformedException expected) {
            assertEquals("empty answer", expected.getMessage());
        }
    }

    @Test
    public void dropsUnparseableColoursFromGradients() throws Exception {
        final String answer = "{\"accent\":\"#5B6CF5\","
                + "\"outBubble\":[\"#3D4BD0\",\"not a colour\",\"#5B6CF5\"]}";

        assertArrayEquals(new int[]{0xFF3D4BD0, 0xFF5B6CF5},
                AiThemeSpec.parse(answer).outBubbleColors);
    }

    @Test
    public void keepsAtMostFourGradientStops() throws Exception {
        final String answer = "{\"accent\":\"#5B6CF5\",\"outBubble\":"
                + "[\"#111111\",\"#222222\",\"#333333\",\"#444444\",\"#555555\"]}";

        assertEquals(4, AiThemeSpec.parse(answer).outBubbleColors.length);
    }

    @Test
    public void normalisesRotationIntoRange() throws Exception {
        assertEquals(45, AiThemeSpec.parse(
                "{\"accent\":\"#5B6CF5\",\"backgroundRotation\":405}").backgroundRotation);
        assertEquals(315, AiThemeSpec.parse(
                "{\"accent\":\"#5B6CF5\",\"backgroundRotation\":-45}").backgroundRotation);
    }

    @Test
    public void truncatesAnOverlongName() throws Exception {
        final StringBuilder longName = new StringBuilder();
        for (int i = 0; i < 10; i++) {
            longName.append("0123456789");
        }
        final AiThemeSpec spec = AiThemeSpec.parse(
                "{\"name\":\"" + longName + "\",\"accent\":\"#5B6CF5\"}");

        assertEquals(40, spec.name.length());
    }

    @Test
    public void parsesColourSpellings() {
        assertEquals(0xFF5B6CF5, AiThemeSpec.parseColor("#5B6CF5"));
        assertEquals(0xFF5B6CF5, AiThemeSpec.parseColor("5b6cf5"));
        assertEquals(0xFF5B6CF5, AiThemeSpec.parseColor("0x5B6CF5"));
        assertEquals(0xFF5B6CF5, AiThemeSpec.parseColor("  #5B6CF5  "));
        // #RGB shorthand expands each nibble.
        assertEquals(0xFF1122CC, AiThemeSpec.parseColor("#12C"));
        // An alpha channel from the model is dropped; theme colours are opaque.
        assertEquals(0xFF5B6CF5, AiThemeSpec.parseColor("#805B6CF5"));
    }

    @Test
    public void returnsZeroForUnparseableColours() {
        assertEquals(0, AiThemeSpec.parseColor(null));
        assertEquals(0, AiThemeSpec.parseColor(""));
        assertEquals(0, AiThemeSpec.parseColor("blue"));
        assertEquals(0, AiThemeSpec.parseColor("#12345"));
        assertEquals(0, AiThemeSpec.parseColor("#GGHHII"));
    }
}
