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

import org.telegram.ai.AiModels;
import org.telegram.ai.AiMotionTuning;
import org.telegram.ai.AiProvider;
import org.telegram.ai.AiSettings;
import org.telegram.ai.AiThemeDesigner;
import org.telegram.ai.AiThemeFile;
import org.telegram.ai.AiThemeInstaller;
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
import org.telegram.ui.Components.Motion;
import org.telegram.ui.Stories.recorder.ButtonWithCounterView;

import java.util.ArrayList;
import java.util.List;

/**
 * The AI module: connect a vendor with your own key (or Google sign-in for
 * Gemini), let the app find a model that actually answers, then describe a theme
 * or how animations should feel.
 *
 * Nothing is sent anywhere until the user presses a button, and the only thing
 * sent is the text they typed. Chats, contacts and messages never leave the app.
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
    private TextSettingsCell findModelCell;
    private TextSettingsCell pickModelCell;
    private TextSettingsCell themeModeCell;
    private EditTextBoldCursor motionField;
    private ButtonWithCounterView motionButton;
    private TextSettingsCell motionStateCell;
    private TextView motionStatus;

    /** Full .attheme file (true) or a quick accent on Day/Night (false). */
    private boolean fullTheme = true;
    private List<String> discovered = new ArrayList<>();

    private boolean generating;
    private boolean tuning;
    private boolean searching;

    @Override
    public boolean onFragmentCreate() {
        provider = AiSettings.provider();
        return super.onFragmentCreate();
    }

    @Override
    public View createView(Context context) {
        actionBar.setBackButtonImage(R.drawable.ic_ab_back);
        actionBar.setAllowOverlayTitle(true);
        actionBar.setTitle("ИИ-модуль");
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
        providerHeader.setText("Подключение");
        content.addView(providerHeader, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        providerCell = new TextSettingsCell(context);
        providerCell.setBackground(Theme.getSelectorDrawable(false));
        providerCell.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundWhite));
        providerCell.setOnClickListener(v -> showProviderPicker());
        content.addView(providerCell, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        googleCell = new TextSettingsCell(context);
        googleCell.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundWhite));
        googleCell.setOnClickListener(v -> toggleGoogleSignIn());
        content.addView(googleCell, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        apiKeyField = addField(context, content, "API-ключ", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);
        modelField = addField(context, content, "ID модели (заполнится сам)", InputType.TYPE_CLASS_TEXT);

        findModelCell = new TextSettingsCell(context);
        findModelCell.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundWhite));
        findModelCell.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlueText4));
        findModelCell.setText("Найти рабочую модель автоматически", true);
        findModelCell.setOnClickListener(v -> findModel());
        content.addView(findModelCell, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        pickModelCell = new TextSettingsCell(context);
        pickModelCell.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundWhite));
        pickModelCell.setOnClickListener(v -> pickModel());
        content.addView(pickModelCell, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        final TextInfoPrivacyCell keyInfo = new TextInfoPrivacyCell(context);
        keyInfo.setText("Ключ ваш и хранится только на этом устройстве, в закрытом хранилище приложения "
                + "(без шифрования: root или полный бэкап могут его раскрыть). Нажмите, чтобы получить ключ. "
                + "OpenRouter: один ключ — много моделей, есть бесплатные; поиск выбирает бесплатную и проверяет, что она отвечает.");
        keyInfo.setOnClickListener(v -> Browser.openUrl(getParentActivity(), provider.keyPageUrl()));
        content.addView(keyInfo, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        // ---- Theme
        final HeaderCell promptHeader = new HeaderCell(context);
        promptHeader.setText("Тема");
        content.addView(promptHeader, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        themeModeCell = new TextSettingsCell(context);
        themeModeCell.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundWhite));
        themeModeCell.setOnClickListener(v -> {
            fullTheme = !fullTheme;
            bindThemeMode();
        });
        content.addView(themeModeCell, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        promptField = addField(context, content,
                "Например: глубокий фиолетовый, хромовые пузыри, мягкий розовый акцент",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        promptField.setMinLines(3);
        promptField.setMaxLines(6);
        // A multi-line field must not swallow the return key as "done".
        promptField.setSingleLine(false);

        generateButton = new ButtonWithCounterView(context, getResourceProvider());
        generateButton.setText("Создать тему", false);
        generateButton.setOnClickListener(v -> generate());
        content.addView(generateButton, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 48, 16, 16, 16, 4));

        statusView = statusText(context, content);

        final TextInfoPrivacyCell themeInfo = new TextInfoPrivacyCell(context);
        themeInfo.setText("Полная тема — настоящий файл .attheme: модель задаёт палитру, приложение строит все цвета "
                + "и само поправляет текст до читаемого контраста. Тема появится в Настройки → Оформление, "
                + "её можно переключить, изменить в редакторе тем или отправить другу.");
        content.addView(themeInfo, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        // ---- Motion
        final HeaderCell motionHeader = new HeaderCell(context);
        motionHeader.setText("Анимации");
        content.addView(motionHeader, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        motionStateCell = new TextSettingsCell(context);
        motionStateCell.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundWhite));
        motionStateCell.setOnClickListener(v -> showMotionPresets());
        content.addView(motionStateCell, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        motionField = addField(context, content, "Например: быстрее и без пружинки, как в iOS",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);

        motionButton = new ButtonWithCounterView(context, getResourceProvider());
        motionButton.setText("Настроить анимации с ИИ", false);
        motionButton.setOnClickListener(v -> tuneMotion());
        content.addView(motionButton, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 48, 16, 16, 16, 4));

        motionStatus = statusText(context, content);

        final TextInfoPrivacyCell motionInfo = new TextInfoPrivacyCell(context);
        motionInfo.setText("ИИ подбирает жёсткость и затухание трёх пружин: нажатия, жесты, перестроения. "
                + "Значения всегда в безопасных пределах. Свайп-ответ меняется сразу, список сообщений — после перезапуска.");
        content.addView(motionInfo, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        final TextInfoPrivacyCell footer = new TextInfoPrivacyCell(context);
        footer.setText("Поставщику модели уходит только текст, который вы ввели. "
                + "Чаты, контакты и сообщения не отправляются никогда.");
        content.addView(footer, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        final ScrollView scrollView = new ScrollView(context);
        scrollView.setFillViewport(true);
        scrollView.addView(content, LayoutHelper.createScroll(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.TOP));

        final FrameLayout root = new FrameLayout(context);
        root.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundGray));
        root.addView(scrollView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));
        fragmentView = root;

        bindProvider();
        bindThemeMode();
        bindMotionState();
        return fragmentView;
    }

    private TextView statusText(Context context, LinearLayout parent) {
        final TextView view = new TextView(context);
        view.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
        view.setGravity(Gravity.CENTER_HORIZONTAL);
        view.setPadding(dp(16), 0, dp(16), dp(12));
        view.setVisibility(View.GONE);
        parent.addView(view, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        return view;
    }

    private void bindThemeMode() {
        themeModeCell.setTextAndValue("Что создавать", fullTheme ? "Полная тема" : "Только акцент", true);
    }

    private void bindModelCell() {
        final String current = AiSettings.model(provider);
        pickModelCell.setTextAndValue("Выбрать из списка", discovered.isEmpty() ? current : discovered.size() + " шт.", false);
    }

    // ---------------------------------------------------------------- models

    private void findModel() {
        if (searching) {
            return;
        }
        persistFields();
        if (!AiSettings.hasApiKey(provider)) {
            showStatus("Сначала вставьте ключ " + provider.displayName, true);
            AndroidUtilities.shakeView(apiKeyField);
            return;
        }
        searching = true;
        findModelCell.setText("Ищу и проверяю модели…", true);
        final AiProvider p = provider;
        new Thread(() -> {
            try {
                final AiModels.Found found = AiModels.findWorking(p, 4);
                AndroidUtilities.runOnUIThread(() -> {
                    searching = false;
                    if (isFinishing()) {
                        return;
                    }
                    discovered = found.ranked;
                    findModelCell.setText("Найти рабочую модель автоматически", true);
                    if (p == provider) {
                        modelField.setText(found.working);
                    }
                    bindModelCell();
                    showStatus("Работает: " + found.working + " (из " + found.ranked.size() + " доступных)", false);
                });
            } catch (Exception e) {
                AndroidUtilities.runOnUIThread(() -> {
                    searching = false;
                    if (isFinishing()) {
                        return;
                    }
                    findModelCell.setText("Найти рабочую модель автоматически", true);
                    showStatus(e.getMessage(), true);
                });
            }
        }, "AiModelSearch").start();
    }

    private void pickModel() {
        if (getParentActivity() == null) {
            return;
        }
        if (discovered.isEmpty()) {
            findModel();
            return;
        }
        final int n = Math.min(discovered.size(), 40);
        final CharSequence[] items = new CharSequence[n];
        for (int i = 0; i < n; i++) {
            items[i] = discovered.get(i);
        }
        new AlertDialog.Builder(getParentActivity())
                .setTitle("Модель")
                .setItems(items, (d, which) -> {
                    modelField.setText(discovered.get(which));
                    persistFields();
                    bindModelCell();
                })
                .show();
    }

    // ---------------------------------------------------------------- motion

    private void bindMotionState() {
        final Motion m = Motion.SNAPPY;
        final String value = m.isTuned()
                ? Math.round(m.currentStiffness()) + " / " + String.format(java.util.Locale.US, "%.2f", m.currentDampingRatio())
                : "По спецификации";
        motionStateCell.setTextAndValue("Пресеты", value, true);
    }

    private void showMotionPresets() {
        if (getParentActivity() == null) {
            return;
        }
        final String[] ids = {"fast", "soft", "bouncy", "spec"};
        final CharSequence[] names = {"Быстро", "Мягко", "Пружинисто", "По спецификации (сброс)"};
        new AlertDialog.Builder(getParentActivity())
                .setTitle("Анимации")
                .setItems(names, (d, which) -> {
                    if ("spec".equals(ids[which])) {
                        Motion.resetTuning();
                    } else {
                        AiMotionTuning.preset(ids[which]).applyToMotion();
                    }
                    bindMotionState();
                    showMotionStatus("Готово: " + names[which], false);
                })
                .show();
    }

    private void tuneMotion() {
        if (tuning) {
            return;
        }
        persistFields();
        final String request = motionField.getText().toString().trim();
        if (TextUtils.isEmpty(request)) {
            showMotionStatus("Опишите, какими должны быть анимации", true);
            AndroidUtilities.shakeView(motionField);
            return;
        }
        tuning = true;
        motionButton.setLoading(true);
        AndroidUtilities.hideKeyboard(motionField);
        AiMotionTuning.generateAndApply(request, new AiMotionTuning.Callback() {
            @Override
            public void onTuned(AiMotionTuning.Tuning t) {
                tuning = false;
                if (isFinishing()) {
                    return;
                }
                motionButton.setLoading(false);
                bindMotionState();
                showMotionStatus(TextUtils.isEmpty(t.summary) ? "Анимации настроены" : t.summary, false);
            }

            @Override
            public void onError(String message) {
                tuning = false;
                if (isFinishing()) {
                    return;
                }
                motionButton.setLoading(false);
                showMotionStatus(message, true);
            }
        });
    }

    private void showMotionStatus(String message, boolean error) {
        motionStatus.setVisibility(View.VISIBLE);
        motionStatus.setText(message);
        motionStatus.setTypeface(error ? AndroidUtilities.bold() : Typeface.DEFAULT);
        motionStatus.setTextColor(Theme.getColor(error ? Theme.key_text_RedBold : Theme.key_windowBackgroundWhiteGrayText));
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
                .setTitle("Поставщик")
                .setItems(names, (dialog, which) -> {
                    // Save the key typed for the old vendor before switching, or
                    // it is lost when the fields are rebound.
                    persistFields();
                    provider = providers[which];
                    AiSettings.setProvider(provider);
                    discovered = new ArrayList<>();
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
                signedIn ? "Выйти из Google" : "Войти через Google",
                signedIn ? "Вместо ключа" : "Без ключа",
                true);
    }

    private void toggleGoogleSignIn() {
        if (AiSettings.usesGeminiOAuth()) {
            AiSettings.clearGeminiOAuth();
            bindGoogleCell();
            showStatus("Вы вышли из Google", false);
            return;
        }
        signInWithGoogle(null);
    }

    /**
     * Runs Google's sign-in, then calls {@code then} (may be null) once a token is
     * stored. Failures are shown on the status line and {@code then} is skipped.
     */
    private void signInWithGoogle(Runnable then) {
        showStatus("Открываю вход Google\u2026", false);
        GoogleAiAuth.authorize(this, new GoogleAiAuth.Callback() {
            @Override
            public void onToken(String accessToken) {
                if (isFinishing()) {
                    return;
                }
                bindGoogleCell();
                showStatus("Вход через Google выполнен", false);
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
        providerCell.setTextAndValue("Поставщик", provider.displayName, true);
        apiKeyField.setText(AiSettings.apiKey(provider));
        modelField.setText(AiSettings.model(provider));
        bindModelCell();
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
            showStatus("Опишите тему", true);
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
        showStatus("Спрашиваю " + provider.displayName + "…", false);
        AndroidUtilities.hideKeyboard(promptField);

        if (fullTheme) {
            AiThemeInstaller.generateAndInstall(prompt, new AiThemeInstaller.Callback() {
                @Override
                public void onInstalled(String themeName, AiThemeFile.Palette palette) {
                    generating = false;
                    if (isFinishing()) {
                        return;
                    }
                    generateButton.setLoading(false);
                    showStatus("Установлена тема «" + themeName + "»", false);
                }

                @Override
                public void onError(String message) {
                    generating = false;
                    if (isFinishing()) {
                        return;
                    }
                    generateButton.setLoading(false);
                    showStatus(message, true);
                }
            });
            return;
        }
        AiThemeDesigner.generateAndApply(prompt, new AiThemeDesigner.Callback() {
            @Override
            public void onThemeReady(AiThemeDesigner.Result result) {
                if (isFinishing()) {
                    return;
                }
                generating = false;
                generateButton.setLoading(false);
                showStatus("Применён акцент «" + result.spec.name + "»", false);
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
