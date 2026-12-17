package org.telegram.ai;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Builds a complete Telegram theme file (.attheme) from a short palette a model
 * describes, the way this fork's OLED Ink theme was built.
 *
 * A model is good at a handful of colours with roles, poor at a thousand keys.
 * So: start from Telegram's own day or night theme, set the role keys from the
 * palette, move every other neutral to the palette's surface hue and every
 * other blue to its accent hue, and leave meaning-carrying colours (reds,
 * greens, oranges) alone. Text is checked against what it sits on and pushed
 * until it reads at 4.5:1.
 *
 * Pure Java, unit-tested; the Android side is AiThemeInstaller.
 */
public final class AiThemeFile {

    private AiThemeFile() {
    }

    /** The schema the model is asked to fill. Kept next to the parser on purpose. */
    public static final String SCHEMA =
            "{\n" +
            "  \"name\": \"short theme name\",\n" +
            "  \"dark\": true or false,\n" +
            "  \"background\": \"#RRGGBB main background\",\n" +
            "  \"surface\": \"#RRGGBB panels, headers, input bar\",\n" +
            "  \"incoming\": \"#RRGGBB other people's message bubbles\",\n" +
            "  \"outgoing\": [\"#RRGGBB\", \"#RRGGBB\"],\n" +
            "  \"accent\": \"#RRGGBB buttons, links, unread badges\",\n" +
            "  \"text\": \"#RRGGBB main text\",\n" +
            "  \"textSecondary\": \"#RRGGBB times, previews, captions\"\n" +
            "}";

    /** A parsed palette. Colours are opaque ARGB ints. */
    public static final class Palette {
        public String name;
        public boolean dark;
        public int background;
        public int surface;
        public int incoming;
        public int outgoing1;
        public int outgoing2;
        public int accent;
        public int text;
        public int textSecondary;
    }

    /** Thrown when an answer cannot be read as a palette. */
    public static class MalformedException extends Exception {
        public MalformedException(String message) {
            super(message);
        }
    }

    /** Parses a model's answer; only background and accent are required, the rest is derived. */
    public static Palette parse(String answer) throws MalformedException {
        final String json = JsonLite.extractJsonObject(answer);
        if (json == null || json.isEmpty()) {
            throw new MalformedException("empty answer");
        }
        final Palette p = new Palette();
        p.background = AiThemeSpec.parseColor(JsonLite.stringValue(json, "background"));
        p.accent = AiThemeSpec.parseColor(JsonLite.stringValue(json, "accent"));
        if (p.background == 0 || p.accent == 0) {
            throw new MalformedException("the answer needs a background and an accent colour");
        }
        // The background decides, not the model's flag: a "dark" theme on a pale
        // background would pick the wrong base and the wrong text colours.
        p.dark = luminance(p.background) < 0.18;
        String name = JsonLite.stringValue(json, "name");
        if (name == null || name.trim().isEmpty()) {
            name = "AI theme";
        }
        name = name.trim().replaceAll("[\\\\/:*?\"<>|\\n\\r]", " ");
        p.name = name.length() > 40 ? name.substring(0, 40).trim() : name;

        p.surface = orDefault(json, "surface", shiftLightness(p.background, p.dark ? 0.04 : -0.03));
        p.incoming = orDefault(json, "incoming", p.surface);
        final String[] outgoing = JsonLite.stringArray(json, "outgoing");
        p.outgoing1 = outgoing.length > 0 && AiThemeSpec.parseColor(outgoing[0]) != 0 ? AiThemeSpec.parseColor(outgoing[0]) : p.accent;
        p.outgoing2 = outgoing.length > 1 && AiThemeSpec.parseColor(outgoing[1]) != 0 ? AiThemeSpec.parseColor(outgoing[1]) : p.outgoing1;
        p.text = orDefault(json, "text", p.dark ? 0xFFF5F6F8 : 0xFF111318);
        p.textSecondary = orDefault(json, "textSecondary", p.dark ? 0xFF9AA1AE : 0xFF6B7280);
        return p;
    }

    private static int orDefault(String json, String key, int fallback) {
        final int c = AiThemeSpec.parseColor(JsonLite.stringValue(json, key));
        return c != 0 ? c : fallback;
    }

    /** The finished theme file. {@code base} is Telegram's day or night .attheme text. */
    public static String build(String base, Palette p) {
        final Map<String, Integer> roles = roles(p);
        final float[] surfaceHls = hls(p.surface);
        final float[] accentHls = hls(p.accent);
        final StringBuilder out = new StringBuilder(base.length() + 512);
        final java.util.Set<String> written = new java.util.HashSet<>();
        for (String line : base.split("\n")) {
            final int eq = line.indexOf('=');
            if (eq <= 0 || line.startsWith("WLS=") || line.startsWith("WPS")) {
                // Wallpaper data and anything unexpected pass through untouched.
                if (!line.isEmpty()) {
                    out.append(line).append('\n');
                }
                continue;
            }
            final String key = line.substring(0, eq);
            final int value;
            try {
                value = Integer.parseInt(line.substring(eq + 1).trim());
            } catch (NumberFormatException e) {
                out.append(line).append('\n');
                continue;
            }
            final Integer role = roles.get(key);
            final int result = role != null ? role : transform(value, surfaceHls, accentHls, p.dark);
            out.append(key).append('=').append(result).append('\n');
            written.add(key);
        }
        for (Map.Entry<String, Integer> e : roles.entrySet()) {
            if (!written.contains(e.getKey())) {
                out.append(e.getKey()).append('=').append(e.getValue()).append('\n');
            }
        }
        return out.toString();
    }

    /** The role keys and their colours, with text forced readable on its ground. */
    static Map<String, Integer> roles(Palette p) {
        final Map<String, Integer> r = new LinkedHashMap<>();
        final int onAccent = bestOn(p.accent);
        final int onOut = readable(p.text, p.outgoing1, p.outgoing2);
        final int textOnBg = ensureContrast(p.text, p.background, 4.5);
        final int secondaryOnBg = ensureContrast(p.textSecondary, p.background, 4.5);
        final int accentText = ensureContrast(p.accent, p.background, 4.5);

        r.put("windowBackgroundWhite", p.background);
        r.put("windowBackgroundGray", shiftLightness(p.background, p.dark ? -0.03 : -0.05));
        r.put("actionBarDefault", p.dark ? p.background : p.surface);
        r.put("actionBarDefaultSubmenuBackground", p.surface);
        r.put("chats_menuBackground", p.surface);
        r.put("chat_wallpaper", p.background);
        r.put("chat_inBubble", p.incoming);
        r.put("chat_inBubbleSelected", shiftLightness(p.incoming, p.dark ? 0.05 : -0.05));
        r.put("chat_outBubble", p.outgoing1);
        r.put("chat_outBubbleGradient", p.outgoing2);
        r.put("chat_outBubbleSelected", shiftLightness(p.outgoing1, p.dark ? 0.06 : -0.06));
        r.put("chat_messagePanelBackground", p.surface);
        r.put("chats_unreadCounter", p.accent);
        r.put("chats_unreadCounterText", onAccent);
        r.put("chats_actionBackground", p.accent);
        r.put("chats_actionPressedBackground", shiftLightness(p.accent, -0.06));
        r.put("chats_actionIcon", onAccent);
        r.put("featuredStickers_addButton", p.accent);
        r.put("featuredStickers_addButtonPressed", shiftLightness(p.accent, -0.06));
        r.put("featuredStickers_buttonText", onAccent);
        r.put("windowBackgroundWhiteBlueText", accentText);
        r.put("windowBackgroundWhiteBlueText4", accentText);
        r.put("dialogTextBlue", accentText);
        r.put("switchTrackChecked", p.accent);
        r.put("radioBackgroundChecked", p.accent);
        r.put("checkboxSquareBackground", p.accent);
        r.put("chats_pinnedIcon", p.accent);
        r.put("chat_messageTextIn", ensureContrast(p.text, p.incoming, 4.5));
        r.put("chat_messageTextOut", onOut);
        r.put("chat_outTimeText", onOut);
        r.put("chat_messageLinkOut", onOut);
        r.put("chat_messageLinkIn", ensureContrast(p.accent, p.incoming, 4.5));
        r.put("chat_inTimeText", ensureContrast(p.textSecondary, p.incoming, 4.5));
        r.put("windowBackgroundWhiteBlackText", textOnBg);
        r.put("chats_name", textOnBg);
        r.put("chats_message", secondaryOnBg);
        r.put("chats_date", secondaryOnBg);
        r.put("windowBackgroundWhiteGrayText", secondaryOnBg);
        r.put("windowBackgroundWhiteGrayText2", secondaryOnBg);
        r.put("divider", (textOnBg & 0x00FFFFFF) | 0x14000000); // hairline: 8% of the text colour
        return r;
    }

    /** Neutrals take the surface hue; blues take the accent hue; other hues stay. */
    static int transform(int argb, float[] surfaceHls, float[] accentHls, boolean dark) {
        final int alpha = argb >>> 24;
        final float[] c = hls(argb);
        final float deg = c[0] * 360f;
        if (c[2] < 0.22f || c[1] < 0.08f || c[1] > 0.95f) {
            final float sat = Math.min(surfaceHls[2] + 0.04f, c[2] + 0.10f);
            return (alpha << 24) | (rgbFromHls(surfaceHls[0], c[1], sat) & 0x00FFFFFF);
        }
        if (deg >= 185 && deg <= 250) {
            return (alpha << 24) | (rgbFromHls(accentHls[0], c[1], Math.max(c[2], accentHls[2] * 0.9f)) & 0x00FFFFFF);
        }
        return argb;
    }

    // ---------------------------------------------------------------- colour

    /** White or near-black, whichever reads better on {@code bg}. */
    static int bestOn(int bg) {
        return contrast(0xFFFFFFFF, bg) >= contrast(0xFF111318, bg) ? 0xFFFFFFFF : 0xFF111318;
    }

    /** {@code preferred} if it reads on every background given, else white or near-black. */
    static int readable(int preferred, int... backgrounds) {
        boolean ok = true;
        for (int bg : backgrounds) {
            ok &= contrast(preferred, bg) >= 4.5;
        }
        if (ok) {
            return preferred;
        }
        double white = Double.MAX_VALUE;
        double black = Double.MAX_VALUE;
        for (int bg : backgrounds) {
            white = Math.min(white, contrast(0xFFFFFFFF, bg));
            black = Math.min(black, contrast(0xFF111318, bg));
        }
        return white >= black ? 0xFFFFFFFF : 0xFF111318;
    }

    /** {@code fg}, moved lighter or darker until it reaches {@code ratio} on {@code bg}. */
    static int ensureContrast(int fg, int bg, double ratio) {
        if (contrast(fg, bg) >= ratio) {
            return fg;
        }
        final boolean lighten = luminance(bg) < 0.5;
        final float[] c = hls(fg);
        for (int i = 0; i < 40; i++) {
            c[1] = Math.max(0f, Math.min(1f, c[1] + (lighten ? 0.025f : -0.025f)));
            final int candidate = rgbFromHls(c[0], c[1], c[2]);
            if (contrast(candidate, bg) >= ratio) {
                return candidate;
            }
        }
        return bestOn(bg);
    }

    static int shiftLightness(int argb, double delta) {
        final float[] c = hls(argb);
        return rgbFromHls(c[0], (float) Math.max(0, Math.min(1, c[1] + delta)), c[2]);
    }

    static double luminance(int argb) {
        final double r = channel((argb >> 16) & 0xFF);
        final double g = channel((argb >> 8) & 0xFF);
        final double b = channel(argb & 0xFF);
        return 0.2126 * r + 0.7152 * g + 0.0722 * b;
    }

    private static double channel(int v) {
        final double c = v / 255.0;
        return c <= 0.03928 ? c / 12.92 : Math.pow((c + 0.055) / 1.055, 2.4);
    }

    /** WCAG contrast ratio of two opaque colours. */
    static double contrast(int a, int b) {
        final double la = luminance(a);
        final double lb = luminance(b);
        return (Math.max(la, lb) + 0.05) / (Math.min(la, lb) + 0.05);
    }

    /** Hue (0..1), lightness, saturation, as Python's colorsys. */
    static float[] hls(int argb) {
        final float r = ((argb >> 16) & 0xFF) / 255f;
        final float g = ((argb >> 8) & 0xFF) / 255f;
        final float b = (argb & 0xFF) / 255f;
        final float max = Math.max(r, Math.max(g, b));
        final float min = Math.min(r, Math.min(g, b));
        final float l = (max + min) / 2f;
        if (max == min) {
            return new float[]{0f, l, 0f};
        }
        final float d = max - min;
        final float s = l <= 0.5f ? d / (max + min) : d / (2f - max - min);
        float h;
        if (max == r) {
            h = (g - b) / d + (g < b ? 6f : 0f);
        } else if (max == g) {
            h = (b - r) / d + 2f;
        } else {
            h = (r - g) / d + 4f;
        }
        return new float[]{h / 6f, l, s};
    }

    static int rgbFromHls(float h, float l, float s) {
        float r;
        float g;
        float b;
        if (s == 0f) {
            r = g = b = l;
        } else {
            final float q = l < 0.5f ? l * (1f + s) : l + s - l * s;
            final float p = 2f * l - q;
            r = hue(p, q, h + 1f / 3f);
            g = hue(p, q, h);
            b = hue(p, q, h - 1f / 3f);
        }
        return 0xFF000000 | (Math.round(r * 255f) << 16) | (Math.round(g * 255f) << 8) | Math.round(b * 255f);
    }

    private static float hue(float p, float q, float t) {
        if (t < 0f) t += 1f;
        if (t > 1f) t -= 1f;
        if (t < 1f / 6f) return p + (q - p) * 6f * t;
        if (t < 1f / 2f) return q;
        if (t < 2f / 3f) return p + (q - p) * (2f / 3f - t) * 6f;
        return p;
    }
}
