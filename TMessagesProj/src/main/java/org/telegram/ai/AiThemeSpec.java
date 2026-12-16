package org.telegram.ai;

/**
 * A theme as the model describes it: the handful of colours Telegram's own
 * {@code Theme.ThemeAccent} needs to derive a full, self-consistent palette.
 *
 * Asking a model for the whole colour table (over a thousand keys) produces
 * clashing palettes; asking for an accent, a bubble gradient and a background
 * gradient lets the app's existing colour maths do the rest.
 *
 * Pure Java on purpose: no Android types, so it is unit-testable on the JVM.
 */
public final class AiThemeSpec {

    /** The schema the model is asked to return. Kept next to the parser on purpose. */
    public static final String JSON_SCHEMA_PROMPT =
            "{\n" +
            "  \"name\": \"short theme name\",\n" +
            "  \"dark\": true or false,\n" +
            "  \"accent\": \"#RRGGBB\",\n" +
            "  \"accent2\": \"#RRGGBB or empty string\",\n" +
            "  \"outBubble\": [\"#RRGGBB\", \"#RRGGBB\"],\n" +
            "  \"background\": [\"#RRGGBB\", \"#RRGGBB\"],\n" +
            "  \"backgroundRotation\": 45\n" +
            "}";

    public final String name;
    public final boolean dark;
    public final int accentColor;
    /** 0 when the model gave no second accent. */
    public final int accentColor2;
    /** 1 to 4 colours for outgoing message bubbles; never empty. */
    public final int[] outBubbleColors;
    /** 0 to 4 colours for the chat background; empty keeps the base wallpaper. */
    public final int[] backgroundColors;
    public final int backgroundRotation;

    private AiThemeSpec(String name, boolean dark, int accentColor, int accentColor2,
                        int[] outBubbleColors, int[] backgroundColors, int backgroundRotation) {
        this.name = name;
        this.dark = dark;
        this.accentColor = accentColor;
        this.accentColor2 = accentColor2;
        this.outBubbleColors = outBubbleColors;
        this.backgroundColors = backgroundColors;
        this.backgroundRotation = backgroundRotation;
    }

    /** Thrown when the model's answer cannot be read as a theme. */
    public static class MalformedException extends Exception {
        public MalformedException(String message) {
            super(message);
        }
    }

    /**
     * Parses the model's answer. Accepts a bare JSON object or one wrapped in a
     * Markdown code fence.
     *
     * @throws MalformedException when no usable accent colour is present; every
     *         other field falls back to a sane default so one sloppy field does
     *         not throw away an otherwise good answer.
     */
    public static AiThemeSpec parse(String modelAnswer) throws MalformedException {
        final String json = JsonLite.stripCodeFence(modelAnswer);
        if (json == null || json.isEmpty()) {
            throw new MalformedException("empty answer");
        }

        final int accent = parseColor(JsonLite.stringValue(json, "accent"));
        if (accent == 0) {
            throw new MalformedException("no usable \"accent\" colour in answer");
        }

        String name = JsonLite.stringValue(json, "name");
        if (name == null || name.trim().isEmpty()) {
            name = "AI theme";
        } else if (name.length() > 40) {
            name = name.substring(0, 40);
        }

        final int[] bubbles = parseColors(JsonLite.stringArray(json, "outBubble"));
        final int[] background = parseColors(JsonLite.stringArray(json, "background"));

        int rotation = (int) Math.round(JsonLite.numberValue(json, "backgroundRotation", 45));
        // ThemeAccent stores the gradient angle in degrees; keep it in range.
        rotation = ((rotation % 360) + 360) % 360;

        return new AiThemeSpec(
                name.trim(),
                JsonLite.booleanValue(json, "dark", false),
                accent,
                parseColor(JsonLite.stringValue(json, "accent2")),
                bubbles.length > 0 ? bubbles : new int[]{accent},
                background,
                rotation
        );
    }

    /**
     * Parses {@code #RGB}, {@code #RRGGBB} or {@code #AARRGGBB} into an ARGB int
     * with the alpha forced opaque. Returns 0 for anything unparseable, which
     * callers read as "not given" — a fully transparent colour is never a valid
     * theme colour here, so 0 is safe as a sentinel.
     */
    static int parseColor(String value) {
        if (value == null) {
            return 0;
        }
        String hex = value.trim();
        if (hex.startsWith("#")) {
            hex = hex.substring(1);
        } else if (hex.startsWith("0x") || hex.startsWith("0X")) {
            hex = hex.substring(2);
        }
        if (hex.length() == 3) {
            // #RGB shorthand: expand each nibble.
            final StringBuilder sb = new StringBuilder(6);
            for (int i = 0; i < 3; i++) {
                sb.append(hex.charAt(i)).append(hex.charAt(i));
            }
            hex = sb.toString();
        }
        if (hex.length() == 8) {
            // Drop any alpha the model invented; theme colours are opaque.
            hex = hex.substring(2);
        }
        if (hex.length() != 6) {
            return 0;
        }
        try {
            return 0xFF000000 | Integer.parseInt(hex, 16);
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /** Parses up to four colours, dropping unparseable entries. */
    private static int[] parseColors(String[] values) {
        final int[] parsed = new int[Math.min(values.length, 4)];
        int count = 0;
        for (String value : values) {
            if (count == parsed.length) {
                break;
            }
            final int color = parseColor(value);
            if (color != 0) {
                parsed[count++] = color;
            }
        }
        if (count == parsed.length) {
            return parsed;
        }
        final int[] trimmed = new int[count];
        System.arraycopy(parsed, 0, trimmed, 0, count);
        return trimmed;
    }
}
