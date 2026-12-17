package com.radolyn.ayugram.ui;

import android.content.Context;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;

import com.radolyn.ayugram.AyuConfig;

import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Cells.HeaderCell;
import org.telegram.ui.Cells.TextCheckCell;
import org.telegram.ui.Cells.TextInfoPrivacyCell;
import org.telegram.ui.Components.LayoutHelper;

import java.util.ArrayList;
import java.util.List;

/** AyuGram's switches: ghost mode and what to keep of deleted and edited messages. */
public class AyuSettingsActivity extends BaseFragment {

    private TextCheckCell ghostCell;
    private final List<TextCheckCell> ghostDetails = new ArrayList<>();
    private final List<String> ghostKeys = new ArrayList<>();

    @Override
    public View createView(Context context) {
        AyuConfig.load();
        actionBar.setBackButtonImage(R.drawable.ic_ab_back);
        actionBar.setAllowOverlayTitle(true);
        actionBar.setTitle(LocaleController.getString(R.string.AyuSettings));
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

        // Where deleted messages stand: seen from the server, found in Telegram's cache, kept.
        final TextInfoPrivacyCell diag = new TextInfoPrivacyCell(context);
        int kept = 0;
        int edits = 0;
        try {
            kept = com.radolyn.ayugram.database.AyuStore.get().countDeleted();
            edits = com.radolyn.ayugram.database.AyuStore.get().countEdited();
        } catch (Exception ignore) {
        }
        diag.setText(LocaleController.formatString(R.string.AyuDiag,
                AyuConfig.diag("diagDeletesSeen"), AyuConfig.diag("diagDeletesFound"), kept, edits));
        content.addView(diag, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        header(context, content, R.string.AyuGhostHeader);
        ghostCell = check(context, content, LocaleController.getString(R.string.AyuGhostMode), AyuConfig.isGhostModeActive(), true);
        ghostCell.setOnClickListener(v -> {
            final boolean on = !AyuConfig.isGhostModeActive();
            AyuConfig.setGhostMode(on);
            ghostCell.setChecked(on);
            for (TextCheckCell cell : ghostDetails) {
                cell.setChecked(!on);
            }
        });
        ghostDetail(context, content, R.string.AyuSendRead, "sendReadPackets", AyuConfig.sendReadPackets, true);
        ghostDetail(context, content, R.string.AyuSendOnline, "sendOnlinePackets", AyuConfig.sendOnlinePackets, true);
        ghostDetail(context, content, R.string.AyuSendTyping, "sendUploadProgress", AyuConfig.sendUploadProgress, false);
        info(context, content, R.string.AyuGhostInfo);

        header(context, content, R.string.AyuSavingHeader);
        toggle(context, content, R.string.AyuSaveDeleted, "saveDeletedMessages", AyuConfig.saveDeletedMessages, true);
        toggle(context, content, R.string.AyuSaveEdited, "saveMessagesHistory", AyuConfig.saveMessagesHistory, true);
        toggle(context, content, R.string.AyuSaveMedia, "saveMedia", AyuConfig.saveMedia, true);
        toggle(context, content, R.string.AyuSaveReactions, "saveReactions", AyuConfig.saveReactions, true);
        toggle(context, content, R.string.AyuSaveForBots, "saveForBots", AyuConfig.saveForBots, true);
        toggle(context, content, R.string.AyuKeepOnce, "keepOnceMedia", AyuConfig.keepOnceMedia, false);
        info(context, content, R.string.AyuSavingInfo);

        header(context, content, R.string.AyuPreloadHeader);
        toggle(context, content, R.string.AyuPreload, "preloadMedia", AyuConfig.preloadMedia, true);
        toggle(context, content, R.string.AyuPreloadPhotos, "preloadPhotos", AyuConfig.preloadPhotos, true);
        toggle(context, content, R.string.AyuPreloadVideos, "preloadVideos", AyuConfig.preloadVideos, true);
        toggle(context, content, R.string.AyuPreloadRounds, "preloadRounds", AyuConfig.preloadRounds, true);
        toggle(context, content, R.string.AyuPreloadVoices, "preloadVoices", AyuConfig.preloadVoices, true);
        toggle(context, content, R.string.AyuPreloadPrivateOnly, "preloadPrivateOnly", AyuConfig.preloadPrivateOnly, true);
        toggle(context, content, R.string.AyuPreloadWifiOnly, "preloadWifiOnly", AyuConfig.preloadWifiOnly, true);
        sizeLimit(context, content);
        info(context, content, R.string.AyuPreloadInfo);

        final ScrollView scroll = new ScrollView(context);
        scroll.addView(content, LayoutHelper.createScroll(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0));
        final FrameLayout root = new FrameLayout(context);
        root.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundGray));
        root.addView(scroll, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));
        fragmentView = root;
        return fragmentView;
    }

    /** The size cap: a plain list, since a slider for five values is more UI than it is worth. */
    private void sizeLimit(Context context, LinearLayout parent) {
        final int[] options = {5, 15, 30, 50, 100};
        final org.telegram.ui.Cells.TextSettingsCell cell = new org.telegram.ui.Cells.TextSettingsCell(context);
        cell.setBackground(Theme.getSelectorDrawable(true));
        cell.setTextAndValue(LocaleController.getString(R.string.AyuPreloadLimit),
                LocaleController.formatString(R.string.AyuPreloadLimitValue, AyuConfig.preloadMaxMb), false);
        cell.setOnClickListener(v -> {
            if (getParentActivity() == null) {
                return;
            }
            final CharSequence[] items = new CharSequence[options.length];
            for (int i = 0; i < options.length; i++) {
                items[i] = LocaleController.formatString(R.string.AyuPreloadLimitValue, options[i]);
            }
            new org.telegram.ui.ActionBar.AlertDialog.Builder(getParentActivity())
                    .setTitle(LocaleController.getString(R.string.AyuPreloadLimit))
                    .setItems(items, (dialog, which) -> {
                        AyuConfig.setPreloadMaxMb(options[which]);
                        cell.setTextAndValue(LocaleController.getString(R.string.AyuPreloadLimit),
                                LocaleController.formatString(R.string.AyuPreloadLimitValue, AyuConfig.preloadMaxMb), false);
                    })
                    .show();
        });
        parent.addView(cell, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
    }

    private void ghostDetail(Context context, LinearLayout parent, int textRes, String key, boolean value, boolean divider) {
        final TextCheckCell cell = check(context, parent, LocaleController.getString(textRes), value, divider);
        ghostDetails.add(cell);
        ghostKeys.add(key);
        cell.setOnClickListener(v -> {
            final boolean next = !AyuConfig.get(key);
            AyuConfig.set(key, next);
            cell.setChecked(next);
            ghostCell.setChecked(AyuConfig.isGhostModeActive());
        });
    }

    private void toggle(Context context, LinearLayout parent, int textRes, String key, boolean value, boolean divider) {
        final TextCheckCell cell = check(context, parent, LocaleController.getString(textRes), value, divider);
        cell.setOnClickListener(v -> {
            final boolean next = !AyuConfig.get(key);
            AyuConfig.set(key, next);
            cell.setChecked(next);
        });
    }

    private static TextCheckCell check(Context context, LinearLayout parent, String text, boolean value, boolean divider) {
        final TextCheckCell cell = new TextCheckCell(context);
        cell.setBackground(Theme.getSelectorDrawable(true));
        cell.setTextAndCheck(text, value, divider);
        parent.addView(cell, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        return cell;
    }

    private static void header(Context context, LinearLayout parent, int textRes) {
        final HeaderCell cell = new HeaderCell(context);
        cell.setText(LocaleController.getString(textRes));
        cell.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundWhite));
        parent.addView(cell, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
    }

    private static void info(Context context, LinearLayout parent, int textRes) {
        final TextInfoPrivacyCell cell = new TextInfoPrivacyCell(context);
        cell.setText(LocaleController.getString(textRes));
        parent.addView(cell, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
    }
}
