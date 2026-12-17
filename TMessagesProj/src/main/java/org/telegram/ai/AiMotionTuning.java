package org.telegram.ai;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.ui.Components.Motion;

/**
 * Turns "make it snappier", "softer, like iOS" into spring values for the three
 * motion presets. The model only proposes numbers; {@link Motion} clamps them to
 * a range where nothing can become sluggish, jittery or wobbly.
 */
public final class AiMotionTuning {

    private AiMotionTuning() {
    }

    static final String SYSTEM_PROMPT =
            "You tune spring animations of a mobile chat app. There are three presets:\n" +
            "snappy: taps, sending a message, the reaction picker, menus (spec: stiffness 450, dampingRatio 0.84);\n" +
            "gesture: swipes, bottom sheets, a bubble returning after a drag (spec: stiffness 320, dampingRatio 0.84);\n" +
            "morph: layout changes, an avatar moving into the header (spec: stiffness 380, dampingRatio 0.92).\n" +
            "Higher stiffness is faster; dampingRatio 1 has no bounce, lower bounces more.\n" +
            "Allowed: stiffness 150-800, dampingRatio 0.55-1.0. Keep snappy at least as fast as gesture.\n" +
            "Answer with one JSON object and nothing else:\n" +
            "{\"snappy\":{\"stiffness\":n,\"dampingRatio\":n},\"gesture\":{...},\"morph\":{...}," +
            "\"summary\":\"one short sentence in the language of the request\"}";

    /** Proposed values, already clamped. Index order matches {@link Motion#values()}. */
    public static final class Tuning {
        public final float[] stiffness = new float[3];
        public final float[] ratio = new float[3];
        public String summary = "";

        public void applyToMotion() {
            final Motion[] presets = Motion.values();
            for (int i = 0; i < presets.length; i++) {
                presets[i].tune(stiffness[i], ratio[i]);
            }
        }
    }

    /** Offline presets for people without a key. */
    public static Tuning preset(String id) {
        final Tuning t = new Tuning();
        final float speed;
        final float ratio;
        switch (id) {
            case "fast":
                speed = 1.45f;
                ratio = 0.9f;
                break;
            case "soft":
                speed = 0.7f;
                ratio = 1f;
                break;
            case "bouncy":
                speed = 1.1f;
                ratio = 0.62f;
                break;
            default:
                speed = 1f;
                ratio = 0f;
        }
        final Motion[] presets = Motion.values();
        for (int i = 0; i < presets.length; i++) {
            t.stiffness[i] = Motion.clampStiffness(presets[i].stiffness * speed);
            t.ratio[i] = ratio == 0f ? presets[i].dampingRatio() : Motion.clampRatio(ratio);
        }
        t.summary = id;
        return t;
    }

    public static Tuning parse(String answer) throws AiThemeFile.MalformedException {
        final String json = JsonLite.extractJsonObject(answer);
        if (json == null || json.isEmpty()) {
            throw new AiThemeFile.MalformedException("empty answer");
        }
        final Tuning t = new Tuning();
        final Motion[] presets = Motion.values();
        int found = 0;
        for (int i = 0; i < presets.length; i++) {
            final String section = section(json, presets[i].name().toLowerCase());
            final double k = section == null ? Double.NaN : JsonLite.numberValue(section, "stiffness", Double.NaN);
            final double r = section == null ? Double.NaN : JsonLite.numberValue(section, "dampingRatio", Double.NaN);
            t.stiffness[i] = Motion.clampStiffness(Double.isNaN(k) ? presets[i].stiffness : (float) k);
            t.ratio[i] = Motion.clampRatio(Double.isNaN(r) ? presets[i].dampingRatio() : (float) r);
            if (!Double.isNaN(k) || !Double.isNaN(r)) {
                found++;
            }
        }
        if (found == 0) {
            throw new AiThemeFile.MalformedException("no spring values in the answer");
        }
        // Taps must not lag behind swipes, whatever the model said.
        t.stiffness[0] = Math.max(t.stiffness[0], t.stiffness[1]);
        final String summary = JsonLite.stringValue(json, "summary");
        t.summary = summary == null ? "" : summary.trim();
        return t;
    }

    /** The object value of {@code key}, as text; null when absent. */
    static String section(String json, String key) {
        final int at = json.indexOf("\"" + key + "\"");
        if (at < 0) {
            return null;
        }
        final int open = json.indexOf('{', at);
        if (open < 0) {
            return null;
        }
        int depth = 0;
        for (int i = open; i < json.length(); i++) {
            final char c = json.charAt(i);
            if (c == '{') {
                depth++;
            } else if (c == '}' && --depth == 0) {
                return json.substring(open, i + 1);
            }
        }
        return null;
    }

    public interface Callback {
        void onTuned(Tuning tuning);

        void onError(String message);
    }

    public static void generateAndApply(String request, Callback callback) {
        if (request == null || request.trim().isEmpty()) {
            callback.onError("Опишите, какими должны быть анимации");
            return;
        }
        final AiProvider provider = AiSettings.provider();
        if (!AiSettings.hasApiKey(provider)) {
            callback.onError("Добавьте ключ " + provider.displayName + " в настройках ИИ");
            return;
        }
        new Thread(() -> {
            try {
                final Tuning t = parse(AiClient.complete(provider, SYSTEM_PROMPT, request.trim()));
                AndroidUtilities.runOnUIThread(() -> {
                    t.applyToMotion();
                    callback.onTuned(t);
                });
            } catch (AiClient.AiException e) {
                AndroidUtilities.runOnUIThread(() -> callback.onError(e.getMessage()));
            } catch (AiThemeFile.MalformedException e) {
                AndroidUtilities.runOnUIThread(() -> callback.onError("Ответ модели не подошёл (" + e.getMessage() + ")"));
            }
        }, "AiMotionTuning").start();
    }
}
