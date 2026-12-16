package org.telegram.ai;

import android.app.Activity;
import android.content.Intent;
import android.content.IntentSender;

import com.google.android.gms.auth.api.identity.AuthorizationRequest;
import com.google.android.gms.auth.api.identity.AuthorizationResult;
import com.google.android.gms.auth.api.identity.Identity;
import com.google.android.gms.common.api.Scope;

import org.telegram.ui.ActionBar.BaseFragment;

import java.util.Collections;

/**
 * Signs the user in with their Google account to call the Gemini API.
 *
 * This is Google's supported Android path: Google Identity Services returns an
 * OAuth access token for the requested scope. The API then bills and limits
 * the request to the Google Cloud project that the OAuth client belongs to, the
 * same as an API key would. It does not use the user's consumer Gemini app
 * subscription.
 *
 * Setup, outside this code: in Google Cloud, enable the Generative Language
 * API, configure the OAuth consent screen, and create an Android OAuth client
 * for package {@code org.telegram.messenger.beta} with the SHA-1 of the signing
 * key. No client secret or redirect URI lives in the app.
 */
public final class GoogleAiAuth {

    /** Scope that lets the Gemini API accept the token. */
    static final String SCOPE = "https://www.googleapis.com/auth/cloud-platform";

    /** Google access tokens last one hour; refresh a little early. */
    static final long TOKEN_LIFETIME_MS = 50L * 60L * 1000L;

    static final int REQUEST_CODE = 0x6a61; // "ja", arbitrary, unique within the fragment routing

    private GoogleAiAuth() {
    }

    public interface Callback {
        void onToken(String accessToken);

        /** {@code message} is already fit to show the user. */
        void onError(String message);
    }

    /** Callback waiting for the consent screen to return, if one is open. */
    private static Callback pending;

    /** True while a stored token is still usable at {@code nowMs}. */
    static boolean isFresh(long expiresAtMs, long nowMs) {
        return expiresAtMs > nowMs;
    }

    /**
     * Gets an access token for Gemini, showing Google's consent screen only when
     * the user has not already granted access. Call on the main thread.
     */
    public static void authorize(BaseFragment fragment, Callback callback) {
        final Activity activity = fragment.getParentActivity();
        if (activity == null) {
            callback.onError("No activity to sign in from");
            return;
        }
        final AuthorizationRequest request = AuthorizationRequest.builder()
                .setRequestedScopes(Collections.singletonList(new Scope(SCOPE)))
                .build();
        pending = callback;
        Identity.getAuthorizationClient(activity)
                .authorize(request)
                .addOnSuccessListener(result -> {
                    if (result.hasResolution()) {
                        launchConsent(activity, result);
                    } else {
                        finish(result);
                    }
                })
                .addOnFailureListener(e -> fail("Google sign-in failed: " + e.getMessage()));
    }

    private static void launchConsent(Activity activity, AuthorizationResult result) {
        try {
            final IntentSender sender = result.getPendingIntent().getIntentSender();
            activity.startIntentSenderForResult(sender, REQUEST_CODE, null, 0, 0, 0);
        } catch (IntentSender.SendIntentException e) {
            fail("Could not open Google sign-in");
        }
    }

    /**
     * Called by the owning fragment's {@code onActivityResultFragment}. Returns
     * true when the result belonged to this sign-in and was handled.
     */
    public static boolean onActivityResult(Activity activity, int requestCode, Intent data) {
        if (requestCode != REQUEST_CODE || pending == null) {
            return false;
        }
        try {
            final AuthorizationResult result = Identity.getAuthorizationClient(activity)
                    .getAuthorizationResultFromIntent(data);
            finish(result);
        } catch (Exception e) {
            fail("Google sign-in was cancelled or failed");
        }
        return true;
    }

    private static void finish(AuthorizationResult result) {
        final String token = result.getAccessToken();
        if (token == null || token.isEmpty()) {
            fail("Google did not return an access token");
            return;
        }
        AiSettings.setGeminiOAuthToken(token, System.currentTimeMillis() + TOKEN_LIFETIME_MS);
        final Callback callback = pending;
        pending = null;
        if (callback != null) {
            callback.onToken(token);
        }
    }

    private static void fail(String message) {
        final Callback callback = pending;
        pending = null;
        if (callback != null) {
            callback.onError(message);
        }
    }
}
