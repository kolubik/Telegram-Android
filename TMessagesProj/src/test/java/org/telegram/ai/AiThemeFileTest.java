package org.telegram.ai;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.junit.Test;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.HashMap;
import java.util.Map;

public class AiThemeFileTest {

    private static String asset(String name) throws Exception {
        File f = new File("src/main/assets/" + name);
        if (!f.exists()) {
            f = new File("TMessagesProj/src/main/assets/" + name);
        }
        return new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
    }

    private static Map<String, Integer> values(String attheme) {
        final Map<String, Integer> map = new HashMap<>();
        for (String line : attheme.split("\n")) {
            final int eq = line.indexOf('=');
            if (eq > 0) {
                try {
                    map.put(line.substring(0, eq), Integer.parseInt(line.substring(eq + 1).trim()));
                } catch (NumberFormatException ignored) {
                }
            }
        }
        return map;
    }

    @Test
    public void parsesAFencedAnswerAndDerivesMissingRoles() throws Exception {
        final AiThemeFile.Palette p = AiThemeFile.parse("Here you go:\n```json\n{\"name\":\"Лаванда/ночь\",\"background\":\"#0E0B14\",\"accent\":\"#A78BFA\"}\n```");
        assertTrue(p.dark);
        assertEquals("Лаванда ночь", p.name);
        assertEquals(0xFFA78BFA, p.outgoing1);
        assertEquals(p.outgoing1, p.outgoing2);
        assertTrue(p.surface != p.background);
    }

    @Test
    public void paleBackgroundIsNeverDarkWhateverTheFlag() throws Exception {
        final AiThemeFile.Palette p = AiThemeFile.parse("{\"dark\":true,\"background\":\"#F7F3EE\",\"accent\":\"#C2410C\"}");
        assertFalse(p.dark);
    }

    @Test
    public void rejectsAnswersWithoutTheEssentials() {
        try {
            AiThemeFile.parse("{\"name\":\"x\",\"accent\":\"#123456\"}");
            fail();
        } catch (AiThemeFile.MalformedException expected) {
        }
    }

    @Test
    public void buildsACompleteThemeWithReadableText() throws Exception {
        final AiThemeFile.Palette p = AiThemeFile.parse(
                "{\"name\":\"Ink\",\"background\":\"#0B0D12\",\"surface\":\"#151922\",\"incoming\":\"#1A1F2B\"," +
                "\"outgoing\":[\"#FDE047\",\"#FACC15\"],\"accent\":\"#FACC15\",\"text\":\"#30343C\",\"textSecondary\":\"#3A3F48\"}");
        final String base = asset("night.attheme");
        final String out = AiThemeFile.build(base, p);
        final Map<String, Integer> in = values(base);
        final Map<String, Integer> res = values(out);
        assertTrue(res.keySet().containsAll(in.keySet()));
        assertEquals(0xFF0B0D12, (int) res.get("windowBackgroundWhite"));
        // The model's text colours were unreadable; the generator must have fixed them.
        assertTrue(AiThemeFile.contrast(res.get("windowBackgroundWhiteBlackText"), p.background) >= 4.5);
        assertTrue(AiThemeFile.contrast(res.get("chats_message"), p.background) >= 4.5);
        assertTrue(AiThemeFile.contrast(res.get("chat_messageTextIn"), p.incoming) >= 4.5);
        // Yellow bubbles: dark text on them, not white.
        assertTrue(AiThemeFile.contrast(res.get("chat_messageTextOut"), p.outgoing1) >= 4.5);
        assertTrue(AiThemeFile.contrast(res.get("chats_unreadCounterText"), p.accent) >= 4.5);
    }

    @Test
    public void leavesMeaningfulColoursAlone() throws Exception {
        final AiThemeFile.Palette p = AiThemeFile.parse("{\"background\":\"#FFFFFF\",\"accent\":\"#16A34A\"}");
        final String base = asset("day.attheme");
        final Map<String, Integer> in = values(base);
        final Map<String, Integer> res = values(AiThemeFile.build(base, p));
        final Integer red = in.get("chat_messageRedOverlay");
        if (red == null) {
            // Pick any clearly red key from the base instead.
            for (Map.Entry<String, Integer> e : in.entrySet()) {
                final float[] hls = AiThemeFile.hls(e.getValue());
                if (hls[2] > 0.5f && hls[1] > 0.3f && hls[1] < 0.7f && (hls[0] < 0.03f || hls[0] > 0.97f)
                        && !e.getKey().startsWith("chat_out") && !e.getKey().startsWith("chats_unread")) {
                    assertEquals(e.getKey(), e.getValue(), res.get(e.getKey()));
                    return;
                }
            }
        } else {
            assertEquals(red, res.get("chat_messageRedOverlay"));
        }
    }

    @Test
    public void hlsRoundTrips() {
        for (int c : new int[]{0xFF000000, 0xFFFFFFFF, 0xFF2563EB, 0xFFF59E0B, 0xFF0B0D12, 0xFF7C3AED}) {
            final float[] h = AiThemeFile.hls(c);
            assertEquals(Integer.toHexString(c), c, AiThemeFile.rgbFromHls(h[0], h[1], h[2]));
        }
    }

    @Test
    public void contrastMatchesWcag() {
        assertEquals(21.0, AiThemeFile.contrast(0xFF000000, 0xFFFFFFFF), 0.01);
        assertEquals(1.0, AiThemeFile.contrast(0xFF777777, 0xFF777777), 0.001);
    }
}
