package org.telegram.ai;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.ui.ActionBar.Theme;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/**
 * Asks the model for a palette and installs it as a real theme file: it shows up
 * in Settings → Chat settings → Color theme next to the built-in ones, can be
 * shared as an .attheme file and survives restarts like any imported theme.
 */
public final class AiThemeInstaller {

    private static final String SYSTEM_PROMPT =
            "You design colour themes for a mobile chat app. " +
            "Answer with a single JSON object and nothing else: no prose, no code fence. " +
            "Use exactly this shape:\n" + AiThemeFile.SCHEMA + "\n" +
            "Rules: colours must be harmonious and calm enough to read for hours; " +
            "text must be clearly readable on background, surface and incoming; " +
            "outgoing bubbles are usually the accent family; " +
            "\"name\" is 1-3 words in the language of the request. Every colour is #RRGGBB.";

    private AiThemeInstaller() {
    }

    public interface Callback {
        void onInstalled(String themeName, AiThemeFile.Palette palette);

        /** {@code message} is already fit to show the user. */
        void onError(String message);
    }

    /** Network and file work off the main thread; the theme is applied and the callback runs on it. */
    public static void generateAndInstall(String designPrompt, Callback callback) {
        if (designPrompt == null || designPrompt.trim().isEmpty()) {
            callback.onError("Опишите тему");
            return;
        }
        final AiProvider provider = AiSettings.provider();
        if (!AiSettings.hasApiKey(provider)) {
            callback.onError("Добавьте ключ " + provider.displayName + " в настройках ИИ");
            return;
        }
        new Thread(() -> {
            try {
                final String answer = AiClient.complete(provider, SYSTEM_PROMPT, designPrompt.trim());
                final AiThemeFile.Palette palette = AiThemeFile.parse(answer);
                final String base = readAsset(palette.dark ? "night.attheme" : "day.attheme");
                final String file = AiThemeFile.build(base, palette);
                final File tmp = new File(ApplicationLoader.applicationContext.getCacheDir(), "ai_theme.attheme");
                try (FileOutputStream out = new FileOutputStream(tmp)) {
                    out.write(file.getBytes(StandardCharsets.UTF_8));
                }
                final String themeName = "AI " + palette.name;
                AndroidUtilities.runOnUIThread(() -> {
                    final Theme.ThemeInfo info = Theme.applyThemeFile(tmp, themeName, null, false);
                    if (info == null) {
                        callback.onError("Не удалось применить тему");
                    } else {
                        callback.onInstalled(themeName, palette);
                    }
                });
            } catch (AiClient.AiException e) {
                AndroidUtilities.runOnUIThread(() -> callback.onError(e.getMessage()));
            } catch (AiThemeFile.MalformedException e) {
                AndroidUtilities.runOnUIThread(() -> callback.onError("Ответ модели — не тема (" + e.getMessage() + ")"));
            } catch (Exception e) {
                AndroidUtilities.runOnUIThread(() -> callback.onError("Ошибка: " + e.getMessage()));
            }
        }, "AiThemeInstaller").start();
    }

    private static String readAsset(String name) throws Exception {
        try (InputStream in = ApplicationLoader.applicationContext.getAssets().open(name)) {
            final ByteArrayOutputStream out = new ByteArrayOutputStream();
            final byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
            }
            return out.toString("UTF-8");
        }
    }
}
