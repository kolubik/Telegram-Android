package com.radolyn.ayugram.utils;

import android.app.Activity;
import android.os.Build;
import android.view.Display;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;

import com.radolyn.ayugram.AyuConfig;

import org.telegram.messenger.FileLog;

/**
 * Asks the screen for its fastest mode.
 *
 * An adaptive panel decides the refresh rate itself and keeps a chat at 60 Hz
 * unless the app says it wants more, which is why scrolling can look slower
 * than the panel is capable of. This asks for the fastest mode of the size the
 * screen is already in, so the resolution never changes — and it costs battery,
 * so it is a switch.
 */
public final class AyuDisplay {

    private AyuDisplay() {
    }

    public static void applyTo(Activity activity) {
        try {
            AyuConfig.load();
            if (!AyuConfig.maxRefreshRate || activity == null) {
                return;
            }
            final Window window = activity.getWindow();
            final Display display = activity.getWindowManager().getDefaultDisplay();
            if (window == null || display == null) {
                return;
            }
            final Display.Mode current = display.getMode();
            Display.Mode best = current;
            for (Display.Mode mode : display.getSupportedModes()) {
                // Only modes of the current size: another size would change the resolution.
                if (mode.getPhysicalWidth() == current.getPhysicalWidth()
                        && mode.getPhysicalHeight() == current.getPhysicalHeight()
                        && mode.getRefreshRate() > best.getRefreshRate()) {
                    best = mode;
                }
            }
            if (best.getModeId() == current.getModeId()) {
                return;
            }
            final WindowManager.LayoutParams params = window.getAttributes();
            params.preferredDisplayModeId = best.getModeId();
            params.preferredRefreshRate = best.getRefreshRate();
            window.setAttributes(params);
            // On API 35 the content votes for the peak rate too, which is as close
            // as an app gets to the developer option that forces it.
            final View root = window.getDecorView();
            if (Build.VERSION.SDK_INT >= 35 && root != null) {
                root.setRequestedFrameRate(best.getRefreshRate());
            }
        } catch (Throwable e) {
            FileLog.e("AyuGram: refresh rate", e);
        }
    }
}
