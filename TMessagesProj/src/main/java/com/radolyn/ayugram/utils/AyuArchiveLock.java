package com.radolyn.ayugram.utils;

import android.app.KeyguardManager;
import android.content.Context;
import android.hardware.biometrics.BiometricManager;
import android.hardware.biometrics.BiometricPrompt;
import android.os.Build;
import android.os.CancellationSignal;
import android.os.SystemClock;

import com.radolyn.ayugram.AyuConfig;

import org.telegram.messenger.FileLog;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;

/**
 * Puts the archive behind the phone's own lock: fingerprint, face or device PIN, through the
 * system prompt. Once unlocked it stays open for a few minutes, so going back and forth
 * between chats does not ask every time.
 */
public final class AyuArchiveLock {

    private static final long UNLOCKED_FOR_MS = 5 * 60 * 1000L;
    private static long unlockedUntil;

    private AyuArchiveLock() {
    }

    /** The system prompt with a device-credential fallback needs Android 9, and a set lock. */
    public static boolean isAvailable(Context context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            return false;
        }
        final KeyguardManager keyguard = (KeyguardManager) context.getSystemService(Context.KEYGUARD_SERVICE);
        return keyguard != null && keyguard.isDeviceSecure();
    }

    /** Runs {@code onUnlocked} at once when the lock is off or recently passed, else after it. */
    public static void open(Context context, Runnable onUnlocked) {
        AyuConfig.load();
        if (!AyuConfig.lockArchive || SystemClock.elapsedRealtime() < unlockedUntil || !isAvailable(context)) {
            onUnlocked.run();
            return;
        }
        authenticate(context, onUnlocked);
    }

    /** Always asks: for turning the lock off, which must not be done by whoever holds the phone. */
    public static void authenticate(Context context, Runnable onSuccess) {
        if (!isAvailable(context)) {
            onSuccess.run();
            return;
        }
        try {
            final BiometricPrompt.Builder builder = new BiometricPrompt.Builder(context)
                    .setTitle(LocaleController.getString(R.string.AyuLockTitle))
                    .setSubtitle(LocaleController.getString(R.string.AyuLockSubtitle));
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                builder.setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_WEAK
                        | BiometricManager.Authenticators.DEVICE_CREDENTIAL);
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                builder.setDeviceCredentialAllowed(true);
            } else {
                // Android 9 has no PIN fallback in this prompt: a cancel button is required.
                builder.setNegativeButton(LocaleController.getString(R.string.Cancel),
                        context.getMainExecutor(), (dialog, which) -> { });
            }
            builder.build().authenticate(new CancellationSignal(), context.getMainExecutor(),
                    new BiometricPrompt.AuthenticationCallback() {
                        @Override
                        public void onAuthenticationSucceeded(BiometricPrompt.AuthenticationResult result) {
                            unlockedUntil = SystemClock.elapsedRealtime() + UNLOCKED_FOR_MS;
                            onSuccess.run();
                        }
                    });
        } catch (Exception e) {
            // A prompt that cannot be shown must not open the archive.
            FileLog.e("AyuGram: archive lock", e);
        }
    }

    /** Locks again at once, as after turning the lock on. */
    public static void relock() {
        unlockedUntil = 0;
    }
}
