package org.telegram.ai;

import android.content.SharedPreferences;

import org.telegram.messenger.ApplicationLoader;

/**
 * Stores which model vendor the AI designer uses and the API key for each.
 *
 * Keys live in the app's private SharedPreferences. That keeps them off other
 * apps on a healthy device, but it is NOT a secure enclave: on a rooted device,
 * or in a full device backup, the file is readable. The settings screen says so,
 * and the keys are the user's own, scoped to their own vendor account — so the
 * blast radius of a leak is their vendor quota, not their Telegram account.
 */
public final class AiSettings {

    private static final String PREFS = "ai_designer";
    private static final String KEY_PROVIDER = "provider";
    private static final String KEY_API_KEY_PREFIX = "api_key_";
    private static final String KEY_MODEL_PREFIX = "model_";

    private AiSettings() {
    }

    private static SharedPreferences prefs() {
        return ApplicationLoader.applicationContext.getSharedPreferences(PREFS, 0);
    }

    public static AiProvider provider() {
        return AiProvider.byId(prefs().getString(KEY_PROVIDER, AiProvider.GEMINI.id));
    }

    public static void setProvider(AiProvider provider) {
        prefs().edit().putString(KEY_PROVIDER, provider.id).apply();
    }

    /** The stored key for a vendor, or an empty string when none is set. */
    public static String apiKey(AiProvider provider) {
        return prefs().getString(KEY_API_KEY_PREFIX + provider.id, "");
    }

    /** Stores a key, or clears it when {@code key} is null or blank. */
    public static void setApiKey(AiProvider provider, String key) {
        final SharedPreferences.Editor editor = prefs().edit();
        if (key == null || key.trim().isEmpty()) {
            editor.remove(KEY_API_KEY_PREFIX + provider.id);
        } else {
            editor.putString(KEY_API_KEY_PREFIX + provider.id, key.trim());
        }
        editor.apply();
    }

    public static boolean hasApiKey(AiProvider provider) {
        return !apiKey(provider).isEmpty();
    }

    /** The model id to call, falling back to the vendor's default. */
    public static String model(AiProvider provider) {
        final String stored = prefs().getString(KEY_MODEL_PREFIX + provider.id, "");
        return stored.isEmpty() ? provider.defaultModel : stored;
    }

    public static void setModel(AiProvider provider, String model) {
        final SharedPreferences.Editor editor = prefs().edit();
        if (model == null || model.trim().isEmpty()) {
            editor.remove(KEY_MODEL_PREFIX + provider.id);
        } else {
            editor.putString(KEY_MODEL_PREFIX + provider.id, model.trim());
        }
        editor.apply();
    }

    /** Forgets every stored key, for a "sign out of AI" action. */
    public static void clearAllKeys() {
        final SharedPreferences.Editor editor = prefs().edit();
        for (AiProvider provider : AiProvider.values()) {
            editor.remove(KEY_API_KEY_PREFIX + provider.id);
        }
        editor.apply();
    }
}
