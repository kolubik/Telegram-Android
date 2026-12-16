package org.telegram.ui;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.content.Context;
import android.graphics.Typeface;
import android.text.InputType;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import android.content.Intent;

import org.telegram.ai.AiProvider;
import org.telegram.ai.AiSettings;
import org.telegram.ai.AiThemeDesigner;
import org.telegram.ai.GoogleAiAuth;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.R;
import org.telegram.messenger.browser.Browser;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Cells.HeaderCell;
import org.telegram.ui.Cells.TextInfoPrivacyCell;
import org.telegram.ui.Cells.TextSettingsCell;
import org.telegram.ui.Components.EditTextBoldCursor;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Stories.recorder.ButtonWithCounterView;

/**
 * Describe a theme in words, get a theme.
 *
 * The screen holds the user's own API key for a model vendor and sends the
 * description to that vendor. Nothing is sent anywhere until the user presses
 * the button, and the only thing sent is the description they typed.
 */
public class AiDesignerActivity extends BaseFragment {

    private AiProvider provider;
    private EditTextBoldCursor apiKeyField;
    private EditTextBoldCursor modelField;
    private EditTextBoldCursor promptField;
    private TextSettingsCell providerCell;
    private ButtonWithCounterView generateButton;
    private TextSettingsCell googleCell;
    private TextView statusView;

    private boolean generating;

    @Override
    public boolean onFragmentCreate() {
        provider = AiSettings.provider();
        return super.onFragmentCreate();
    }

    @Override
    public View createView(Context context) {
        actionBar.setBackButtonImage(R.drawable.ic_ab_back);
        actionBar.setAllowOverlayTitle(true);
        actionBar.setTitle("AI designer");
        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override
            public void onItemClick(int id) {
                if (id == -1) {
                    finishFragment();
                }
            }
        });

        final LinearLayout content = new LinearLayout(context);
        content.setOrientation(LinearLayout.VERTICAL);

        final HeaderCell providerHeader = new HeaderCell(context);
        providerHeader.setText("Model");
        content.addView(providerHeader, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        providerCell = new TextSettingsCell(context);
        providerCell.setBackground(Theme.getSelectorDrawable(false));
        providerCell.setOnClickListener(v -> showProviderPicker());
        content.addView(providerCell, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        googleCell = new TextSettingsCell(context);
        googleCell.setBackground(Theme.getSelectorDrawable(false));
        googleCell.setOnClickListener(v -> toggleGoogleSignIn());
        content.addView(googleCell, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        apiKeyField = addField(context, content, "API key", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);
        modelField = addField(context, content, "Model id", InputType.TYPE_CLASS_TEXT);

        final TextInfoPrivacyCell keyInfo = new TextInfoPrivacyCell(context);
        keyInfo.setText("The key is your own and is stored only on this device, in this app's private storage. "
                + "It is not encrypted, so a rooted device or a full backup can expose it. Tap to get a key.");
        keyInfo.setOnClickListener(v -> Browser.openUrl(getParentActivity(), provider.keyPageUrl()));
        content.addView(keyInfo, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        final HeaderCell promptHeader = new HeaderCell(context);
        promptHeader.setText("Describe the theme");
        content.addView(promptHeader, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        promptField = addField(context, content,
                "A calm dark theme in deep indigo, bubbles a touch lighter than the background",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        promptField.setMinLines(3);
        promptField.setMaxLines(6);
        // A multi-line field must not swallow the return key as "done".
        promptField.setSingleLine(false);

        generateButton = new ButtonWithCounterView(context, getResourceProvider());
        generateButton.setText("Generate theme", false);
        generateButton.setOnClickListener(v -> generate());
        content.addView(generateButton, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 48, 16, 16, 16, 4));

        statusView = new TextView(context);
        statusView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
        statusView.setGravity(Gravity.CENTER_HORIZONTAL);
        statusView.setPadding(dp(16), 0, dp(16), dp(16));
        statusView.setVisibility(View.GONE);
        content.addView(statusView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        final TextInfoPrivacyCell footer = new TextInfoPrivacyCell(context);
        footer.setText("Only the description you type is sent to the model vendor. "
                + "Your chats, contacts and messages are never sent.");
        content.addView(footer, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        final ScrollView scrollView = new ScrollView(context);
        scrollView.setFillViewport(true);
        scrollView.addView(content, LayoutHelper.createScroll(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.TOP));

        final FrameLayout root = new FrameLayout(context);
        root.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundGray));
        root.addView(scrollView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));
        fragmentView = root;

        bindProvider();
        return fragmentView;
    }

    private EditTextBoldCursor addField(Context context, LinearLayout parent, String hint, int inputType) {
        final EditTextBoldCursor field = new EditTextBoldCursor(context);
        field.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 16);
        field.setHintText(hint);
        field.setInputType(inputType);
        field.setBackground(null);
        field.setPadding(dp(21), dp(12), dp(21), dp(12));
        field.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText));
        field.setHintColor(Theme.getColor(Theme.key_windowBackgroundWhiteHintText));
        field.setCursorColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText));
        field.setCursorWidth(1.5f);
        field.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundWhite));
        parent.addView(field, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        return field;
    }

    private void showProviderPicker() {
        if (getParentActivity() == null) {
            return;
        }
        final AiProvider[] providers = AiProvider.values();
        final CharSequence[] names = new CharSequence[providers.length];
        for (int i = 0; i < providers.length; i++) {
            names[i] = providers[i].displayName;
        }
        new AlertDialog.Builder(getParentActivity())
                .setTitle("Model vendor")
                .setItems(names, (dialog, which) -> {
                    // Save the key typed for the old vendor before switching, or
                    // it is lost when the fields are rebound.
                    persistFields();
                    provider = providers[which];
                    AiSettings.setProvider(provider);
                    bindProvider();
                })
                .show();
    }

    /** Google sign-in is offered only for Gemini, the one vendor that accepts it. */
    private void bindGoogleCell() {
        if (googleCell == null) {
            return;
        }
        final boolean gemini = provider == AiProvider.GEMINI;
        googleCell.setVisibility(gemini ? View.VISIBLE : View.GONE);
        if (!gemini) {
            return;
        }
        final boolean signedIn = AiSettings.usesGeminiOAuth();
        googleCell.setTextAndValue(
                signedIn ? "Sign out of Google" : "Sign in with Google",
                signedIn ? "Billed to your Google Cloud project" : "Uses your Google account instead of an API key",
                true);
    }

    private void toggleGoogleSignIn() {
        if (AiSettings.usesGeminiOAuth()) {
            AiSettings.clearGeminiOAuth();
            bindGoogleCell();
            showStatus("Signed out of Google", false);
            return;
        }
        signInWithGoogle(null);
    }

    /**
     * Runs Google's sign-in, then calls {@code then} (may be null) once a token is
     * stored. Failures are shown on the status line and {@code then} is skipped.
     */
    private void signInWithGoogle(Runnable then) {
        showStatus("Opening Google sign-in\u2026", false);
        GoogleAiAuth.authorize(this, new GoogleAiAuth.Callback() {
            @Override
            public void onToken(String accessToken) {
                if (isFinishing()) {
                    return;
                }
                bindGoogleCell();
                showStatus("Signed in with Google", false);
                if (then != null) {
                    then.run();
                }
            }

            @Override
            public void onError(String message) {
                if (isFinishing()) {
                    return;
                }
                showStatus(message, true);
            }
        });
    }

    @Override
    public void onActivityResultFragment(int requestCode, int resultCode, Intent data) {
        super.onActivityResultFragment(requestCode, resultCode, data);
        GoogleAiAuth.onActivityResult(getParentActivity(), requestCode, data);
    }

    /** Fills the fields from what is stored for the selected vendor. */
    private void bindProvider() {
        bindGoogleCell();
        providerCell.setTextAndValue("Vendor", provider.displayName, true);
        apiKeyField.setText(AiSettings.apiKey(provider));
        modelField.setText(AiSettings.model(provider));
    }

    private void persistFields() {
        if (apiKeyField == null || modelField == null) {
            return;
        }
        AiSettings.setApiKey(provider, apiKeyField.getText().toString());
        AiSettings.setModel(provider, modelField.getText().toString());
    }

    private void generate() {
        if (generating) {
            return;
        }
        persistFields();

        final String prompt = promptField.getText().toString().trim();
        if (TextUtils.isEmpty(prompt)) {
            showStatus("Describe the theme you want first", true);
            AndroidUtilities.shakeView(promptField);
            return;
        }

        // A Google token expires after about an hour; get a fresh one before the call.
        if (provider == AiProvider.GEMINI && AiSettings.usesGeminiOAuth()
                && !AiSettings.hasFreshGeminiOAuthToken(System.currentTimeMillis())) {
            signInWithGoogle(() -> startGeneration(prompt));
            return;
        }
        startGeneration(prompt);
    }

    private void startGeneration(String prompt) {
        generating = true;
        generateButton.setLoading(true);
        showStatus("Asking " + provider.displayName + "…", false);
        AndroidUtilities.hideKeyboard(promptField);

        AiThemeDesigner.generateAndApply(prompt, new AiThemeDesigner.Callback() {
            @Override
            public void onThemeReady(AiThemeDesigner.Result result) {
                if (isFinishing()) {
                    return;
                }
                generating = false;
                generateButton.setLoading(false);
                showStatus("Applied “" + result.spec.name + "”", false);
            }

            @Override
            public void onError(String message) {
                if (isFinishing()) {
                    return;
                }
                generating = false;
                generateButton.setLoading(false);
                showStatus(message, true);
            }
        });
    }

    private void showStatus(String message, boolean error) {
        statusView.setVisibility(View.VISIBLE);
        statusView.setText(message);
        statusView.setTypeface(error ? AndroidUtilities.bold() : Typeface.DEFAULT);
        statusView.setTextColor(Theme.getColor(error ? Theme.key_text_RedBold : Theme.key_windowBackgroundWhiteGrayText));
    }

    @Override
    public void onPause() {
        super.onPause();
        // Keep a key the user typed but never pressed Generate with.
        persistFields();
    }
}
