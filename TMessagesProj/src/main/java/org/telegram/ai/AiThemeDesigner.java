package org.telegram.ai;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.ui.ActionBar.Theme;

/**
 * Turns a plain-language design prompt into a theme the app can wear.
 *
 * The model is asked for a handful of colours, not the whole colour table:
 * Telegram already derives a consistent palette from an accent, a bubble
 * gradient and a background gradient ({@link Theme.ThemeAccent}), so letting it
 * do that maths produces a usable theme where a model-authored colour table
 * would clash with itself.
 */
public final class AiThemeDesigner {

    /** Base themes a generated accent can sit on. */
    private static final String BASE_LIGHT = "Day";
    private static final String BASE_DARK = "Night";

    private static final String SYSTEM_PROMPT =
            "You design colour themes for a mobile chat app. " +
            "Answer with a single JSON object and nothing else: no prose, no code fence. " +
            "Use this shape:\n" + AiThemeSpec.JSON_SCHEMA_PROMPT + "\n" +
            "Rules: \"accent\" is the one colour used for buttons, links and active controls. " +
            "\"outBubble\" is a gradient of 1-4 colours for the user's own message bubbles; " +
            "they must contrast with white text. " +
            "\"background\" is a gradient of 0-4 colours for the chat wallpaper; " +
            "return an empty array to keep the default wallpaper. " +
            "Set \"dark\" to true only for a dark theme. " +
            "Every colour is a #RRGGBB string.";

    private AiThemeDesigner() {
    }

    /** The outcome of a successful generation. */
    public static class Result {
        public final AiThemeSpec spec;
        public final Theme.ThemeInfo baseTheme;
        public final Theme.ThemeAccent accent;

        Result(AiThemeSpec spec, Theme.ThemeInfo baseTheme, Theme.ThemeAccent accent) {
            this.spec = spec;
            this.baseTheme = baseTheme;
            this.accent = accent;
        }
    }

    public interface Callback {
        void onThemeReady(Result result);

        /** {@code message} is already fit to show the user. */
        void onError(String message);
    }

    /**
     * Asks the configured vendor for a theme matching {@code designPrompt} and
     * applies it. Runs the network call on a background thread and calls back on
     * the main thread.
     */
    public static void generateAndApply(String designPrompt, Callback callback) {
        if (designPrompt == null || designPrompt.trim().isEmpty()) {
            callback.onError("Describe the theme you want first");
            return;
        }
        final AiProvider provider = AiSettings.provider();
        if (!AiSettings.hasApiKey(provider)) {
            callback.onError("Add your " + provider.displayName + " API key in AI settings first");
            return;
        }

        new Thread(() -> {
            try {
                final String answer = AiClient.complete(provider, SYSTEM_PROMPT, designPrompt.trim());
                final AiThemeSpec spec = AiThemeSpec.parse(answer);
                AndroidUtilities.runOnUIThread(() -> {
                    try {
                        callback.onThemeReady(apply(spec));
                    } catch (Exception e) {
                        callback.onError("Could not apply the theme: " + e.getMessage());
                    }
                });
            } catch (AiClient.AiException e) {
                AndroidUtilities.runOnUIThread(() -> callback.onError(e.getMessage()));
            } catch (AiThemeSpec.MalformedException e) {
                AndroidUtilities.runOnUIThread(() ->
                        callback.onError("The model's answer was not a theme (" + e.getMessage() + ")"));
            }
        }, "AiThemeDesigner").start();
    }

    /**
     * Installs {@code spec} as a new accent on the matching base theme and
     * switches to it. Must run on the main thread: it mutates live theme state.
     */
    public static Result apply(AiThemeSpec spec) {
        final Theme.ThemeInfo base = Theme.getTheme(spec.dark ? BASE_DARK : BASE_LIGHT);
        if (base == null) {
            throw new IllegalStateException("base theme missing");
        }

        // ThemeAccent's no-arg constructor is package-private, so a new accent is
        // built by copying the base theme's current one. That copy also carries
        // fields belonging to the template — the server-side theme record, its
        // file on disk and its uploads — which must be cleared, or the new accent
        // would claim to be that shared theme and overwrite its file.
        final Theme.ThemeAccent template = base.getAccent(false);
        if (template == null) {
            throw new IllegalStateException("base theme has no accent to build on");
        }
        final Theme.ThemeAccent accent = new Theme.ThemeAccent(template);
        accent.info = null;
        accent.pathToFile = null;
        accent.uploadingThumb = null;
        accent.uploadingFile = null;
        accent.uploadedThumb = null;
        accent.uploadedFile = null;
        accent.overrideWallpaper = null;
        accent.pattern = null;
        accent.isDefault = false;

        accent.id = ++base.lastAccentId;
        accent.parentTheme = base;
        accent.accentColor = spec.accentColor;
        accent.accentColor2 = spec.accentColor2;

        // ThemeAccent reads the bubble gradient as a primary colour plus up to
        // three gradient stops; absent stops must stay 0 or the gradient renders
        // as a hard edge against black.
        accent.myMessagesAccentColor = spec.outBubbleColors[0];
        accent.myMessagesGradientAccentColor1 = colorAt(spec.outBubbleColors, 1);
        accent.myMessagesGradientAccentColor2 = colorAt(spec.outBubbleColors, 2);
        accent.myMessagesGradientAccentColor3 = colorAt(spec.outBubbleColors, 3);
        // Animate the bubble gradient only when there is a gradient to animate.
        accent.myMessagesAnimated = accent.myMessagesGradientAccentColor1 != 0;

        // The background overrides are longs so that 0 can mean "not overridden"
        // while a real opaque black is still representable.
        accent.backgroundOverrideColor = backgroundOverride(spec.backgroundColors, 0);
        accent.backgroundGradientOverrideColor1 = backgroundOverride(spec.backgroundColors, 1);
        accent.backgroundGradientOverrideColor2 = backgroundOverride(spec.backgroundColors, 2);
        accent.backgroundGradientOverrideColor3 = backgroundOverride(spec.backgroundColors, 3);
        accent.backgroundRotation = spec.backgroundRotation;
        accent.patternSlug = "";
        accent.patternIntensity = 0;

        base.themeAccentsMap.put(accent.id, accent);
        base.themeAccents.add(0, accent);
        base.setCurrentAccentId(accent.id);

        Theme.saveThemeAccents(base, true, false, false, false);
        Theme.applyTheme(base, true, spec.dark);

        return new Result(spec, base, accent);
    }

    private static int colorAt(int[] colors, int index) {
        return index < colors.length ? colors[index] : 0;
    }

    /**
     * Maps a background colour to ThemeAccent's override encoding: 0 means "use
     * the base theme's wallpaper", so an explicit colour is returned as its ARGB
     * value and a missing one as 0.
     */
    private static long backgroundOverride(int[] colors, int index) {
        return index < colors.length ? (colors[index] & 0xFFFFFFFFL) : 0L;
    }
}
