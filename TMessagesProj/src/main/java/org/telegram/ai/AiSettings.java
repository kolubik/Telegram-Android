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
    private static final String KEY_GEMINI_OAUTH_TOKEN = "gemini_oauth_token";
    private static final String KEY_GEMINI_OAUTH_EXPIRES = "gemini_oauth_expires";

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

    /** True when the vendor can be called: a key, or for Gemini a Google sign-in. */
    public static boolean hasApiKey(AiProvider provider) {
        return !apiKey(provider).isEmpty() || provider == AiProvider.GEMINI && usesGeminiOAuth();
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

    /** Stores the Google access token used for Gemini, with its expiry time. */
    public static void setGeminiOAuthToken(String token, long expiresAtMs) {
        prefs().edit()
                .putString(KEY_GEMINI_OAUTH_TOKEN, token)
                .putLong(KEY_GEMINI_OAUTH_EXPIRES, expiresAtMs)
                .apply();
    }

    /** The stored Google token, or null when signed out. May be expired. */
    public static String geminiOAuthToken() {
        final String token = prefs().getString(KEY_GEMINI_OAUTH_TOKEN, null);
        return token == null || token.isEmpty() ? null : token;
    }

    /** True when a Google token is stored and still usable at {@code nowMs}. */
    public static boolean hasFreshGeminiOAuthToken(long nowMs) {
        return geminiOAuthToken() != null
                && GoogleAiAuth.isFresh(prefs().getLong(KEY_GEMINI_OAUTH_EXPIRES, 0), nowMs);
    }

    /** True when Gemini should be called with the Google account, not an API key. */
    public static boolean usesGeminiOAuth() {
        return geminiOAuthToken() != null;
    }

    public static void clearGeminiOAuth() {
        prefs().edit().remove(KEY_GEMINI_OAUTH_TOKEN).remove(KEY_GEMINI_OAUTH_EXPIRES).apply();
    }

    /** Forgets every stored key and the Google sign-in, for a "sign out of AI" action. */
    public static void clearAllKeys() {
        final SharedPreferences.Editor editor = prefs().edit();
        for (AiProvider provider : AiProvider.values()) {
            editor.remove(KEY_API_KEY_PREFIX + provider.id);
        }
        editor.remove(KEY_GEMINI_OAUTH_TOKEN).remove(KEY_GEMINI_OAUTH_EXPIRES);
        editor.apply();
    }
}
