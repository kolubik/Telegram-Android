package org.telegram.ai;

/**
 * Minimal, dependency-free JSON reading helpers.
 *
 * The app's own code uses org.json, but org.json lives in android.jar and throws
 * in local JVM unit tests, so the AI layer parses the few fixed shapes it needs
 * with these helpers instead. They are deliberately narrow: they understand the
 * response envelopes of the supported providers and the theme schema this app
 * asks the model for, not arbitrary JSON.
 */
public final class JsonLite {

    private JsonLite() {
    }

    /**
     * Returns the string value of the first {@code "key": "..."} pair found,
     * with JSON escapes resolved, or null when the key is absent.
     */
    public static String stringValue(String json, String key) {
        if (json == null || key == null) {
            return null;
        }
        int at = 0;
        final String needle = '"' + key + '"';
        while (true) {
            final int keyAt = json.indexOf(needle, at);
            if (keyAt < 0) {
                return null;
            }
            int i = keyAt + needle.length();
            i = skipWhitespace(json, i);
            if (i >= json.length() || json.charAt(i) != ':') {
                at = keyAt + needle.length();
                continue;
            }
            i = skipWhitespace(json, i + 1);
            if (i >= json.length() || json.charAt(i) != '"') {
                at = keyAt + needle.length();
                continue;
            }
            return readString(json, i);
        }
    }

    /**
     * Returns the numeric value of the first {@code "key": <number>} pair found,
     * or {@code fallback} when the key is absent or not a number.
     */
    public static double numberValue(String json, String key, double fallback) {
        if (json == null || key == null) {
            return fallback;
        }
        final int valueAt = valueStart(json, key);
        if (valueAt < 0) {
            return fallback;
        }
        int end = valueAt;
        while (end < json.length()) {
            final char c = json.charAt(end);
            if (c == '-' || c == '+' || c == '.' || c == 'e' || c == 'E' || (c >= '0' && c <= '9')) {
                end++;
            } else {
                break;
            }
        }
        if (end == valueAt) {
            return fallback;
        }
        try {
            return Double.parseDouble(json.substring(valueAt, end));
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    /**
     * Returns the boolean value of the first {@code "key": true|false} pair found,
     * or {@code fallback} when the key is absent or not a boolean.
     */
    public static boolean booleanValue(String json, String key, boolean fallback) {
        final int valueAt = valueStart(json, key);
        if (valueAt < 0) {
            return fallback;
        }
        if (json.startsWith("true", valueAt)) {
            return true;
        }
        if (json.startsWith("false", valueAt)) {
            return false;
        }
        return fallback;
    }

    /**
     * Returns the strings of the first {@code "key": ["a", "b"]} array found, or
     * an empty array when the key is absent or holds no strings. Non-string
     * elements are skipped.
     */
    public static String[] stringArray(String json, String key) {
        final int valueAt = valueStart(json, key);
        if (valueAt < 0 || json.charAt(valueAt) != '[') {
            return new String[0];
        }
        final java.util.ArrayList<String> out = new java.util.ArrayList<>();
        int i = valueAt + 1;
        while (i < json.length()) {
            i = skipWhitespace(json, i);
            if (i >= json.length() || json.charAt(i) == ']') {
                break;
            }
            if (json.charAt(i) == '"') {
                out.add(readString(json, i));
                i = endOfString(json, i) + 1;
            } else {
                i++;
            }
        }
        return out.toArray(new String[0]);
    }

    /**
     * Strips a Markdown code fence around a JSON body, which models add even when
     * asked not to. Returns the input unchanged when no fence is present.
     */
    public static String stripCodeFence(String text) {
        if (text == null) {
            return null;
        }
        final String trimmed = text.trim();
        if (!trimmed.startsWith("```")) {
            return trimmed;
        }
        final int firstNewline = trimmed.indexOf('\n');
        if (firstNewline < 0) {
            return trimmed;
        }
        final int closing = trimmed.lastIndexOf("```");
        if (closing <= firstNewline) {
            return trimmed.substring(firstNewline + 1).trim();
        }
        return trimmed.substring(firstNewline + 1, closing).trim();
    }

    /**
     * The JSON object inside a model's answer: strips a code fence, then keeps the
     * outermost braces, since models often add a sentence before or after.
     * Returns the input trimmed when it holds no braces.
     */
    public static String extractJsonObject(String text) {
        final String body = stripCodeFence(text);
        if (body == null) {
            return null;
        }
        final int start = body.indexOf('{');
        final int end = body.lastIndexOf('}');
        return start >= 0 && end > start ? body.substring(start, end + 1) : body.trim();
    }

    /** Escapes a string for embedding in a JSON document. */
    public static String escape(String value) {
        if (value == null) {
            return "";
        }
        final StringBuilder sb = new StringBuilder(value.length() + 16);
        for (int i = 0; i < value.length(); i++) {
            final char c = value.charAt(i);
            switch (c) {
                case '"': sb.append("\\\""); break;
                case '\\': sb.append("\\\\"); break;
                case '\n': sb.append("\\n"); break;
                case '\r': sb.append("\\r"); break;
                case '\t': sb.append("\\t"); break;
                case '\b': sb.append("\\b"); break;
                case '\f': sb.append("\\f"); break;
                default:
                    if (c < 0x20) {
                        sb.append(String.format(java.util.Locale.US, "\\u%04x", (int) c));
                    } else {
                        sb.append(c);
                    }
            }
        }
        return sb.toString();
    }

    private static int valueStart(String json, String key) {
        if (json == null || key == null) {
            return -1;
        }
        final String needle = '"' + key + '"';
        final int keyAt = json.indexOf(needle);
        if (keyAt < 0) {
            return -1;
        }
        int i = skipWhitespace(json, keyAt + needle.length());
        if (i >= json.length() || json.charAt(i) != ':') {
            return -1;
        }
        i = skipWhitespace(json, i + 1);
        return i < json.length() ? i : -1;
    }

    private static int skipWhitespace(String json, int from) {
        int i = from;
        while (i < json.length() && Character.isWhitespace(json.charAt(i))) {
            i++;
        }
        return i;
    }

    /** Reads the JSON string that starts at the opening quote {@code at}. */
    private static String readString(String json, int at) {
        final StringBuilder sb = new StringBuilder();
        int i = at + 1;
        while (i < json.length()) {
            final char c = json.charAt(i);
            if (c == '\\' && i + 1 < json.length()) {
                final char next = json.charAt(i + 1);
                switch (next) {
                    case 'n': sb.append('\n'); i += 2; break;
                    case 'r': sb.append('\r'); i += 2; break;
                    case 't': sb.append('\t'); i += 2; break;
                    case 'b': sb.append('\b'); i += 2; break;
                    case 'f': sb.append('\f'); i += 2; break;
                    case '"': sb.append('"'); i += 2; break;
                    case '\\': sb.append('\\'); i += 2; break;
                    case '/': sb.append('/'); i += 2; break;
                    case 'u':
                        if (i + 5 < json.length()) {
                            try {
                                sb.append((char) Integer.parseInt(json.substring(i + 2, i + 6), 16));
                                i += 6;
                            } catch (NumberFormatException e) {
                                sb.append(next);
                                i += 2;
                            }
                        } else {
                            i += 2;
                        }
                        break;
                    default:
                        sb.append(next);
                        i += 2;
                }
            } else if (c == '"') {
                break;
            } else {
                sb.append(c);
                i++;
            }
        }
        return sb.toString();
    }

    /** Returns the index of the closing quote of the string opening at {@code at}. */
    private static int endOfString(String json, int at) {
        int i = at + 1;
        while (i < json.length()) {
            final char c = json.charAt(i);
            if (c == '\\') {
                i += 2;
            } else if (c == '"') {
                return i;
            } else {
                i++;
            }
        }
        return json.length() - 1;
    }
}
