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
    private org.telegram.ui.Cells.TextSettingsCell usedCell;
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
        content.addView(diag, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        // Counting rows is a database query: off the main thread, or opening the
        // screen waits for it.
        org.telegram.messenger.Utilities.globalQueue.postRunnable(() -> {
            int kept = 0;
            int edits = 0;
            try {
                kept = com.radolyn.ayugram.database.AyuStore.get().countDeleted();
                edits = com.radolyn.ayugram.database.AyuStore.get().countEdited();
            } catch (Exception ignore) {
            }
            final String text = LocaleController.formatString(R.string.AyuDiag,
                    AyuConfig.diag("diagDeletesSeen"), AyuConfig.diag("diagDeletesFound"), kept, edits);
            org.telegram.messenger.AndroidUtilities.runOnUIThread(() -> {
                if (!isFinishing()) {
                    diag.setText(text);
                }
            });
        });

        // The saved screen first: it is what the rest of these switches feed.
        final org.telegram.ui.Cells.TextSettingsCell savedCell = new org.telegram.ui.Cells.TextSettingsCell(context);
        savedCell.setBackground(Theme.getSelectorDrawable(true));
        savedCell.setTextAndValue(LocaleController.getString(R.string.AyuSaved),
                LocaleController.getString(R.string.AyuSavedInfo), false);
        savedCell.setOnClickListener(v -> com.radolyn.ayugram.utils.AyuArchiveLock.open(
                getParentActivity(), () -> presentFragment(new AyuSavedActivity())));
        content.addView(savedCell, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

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
        toggle(context, content, R.string.AyuKeepOnce, "keepOnceMedia", AyuConfig.keepOnceMedia, true);
        toggle(context, content, R.string.AyuShowOnce, "showOnceAsRegular", AyuConfig.showOnceAsRegular, true);
        toggle(context, content, R.string.AyuAllowScreenshots, "allowScreenshots", AyuConfig.allowScreenshots, false);
        info(context, content, R.string.AyuSavingInfo);
        info(context, content, R.string.AyuOnceInfo);

        header(context, content, R.string.AyuNotifyHeader);
        toggle(context, content, R.string.AyuNotifyDeleted, "notifyDeleted", AyuConfig.notifyDeleted, true);
        toggle(context, content, R.string.AyuNotifyEdited, "notifyEdited", AyuConfig.notifyEdited, true);
        toggle(context, content, R.string.AyuNotifyPrivateOnly, "notifyPrivateOnly", AyuConfig.notifyPrivateOnly, false);
        info(context, content, R.string.AyuNotifyInfo);

        header(context, content, R.string.AyuArchiveHeader);
        archiveSection(context, content);
        info(context, content, R.string.AyuArchiveInfo);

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

        header(context, content, R.string.AyuLookHeader);
        if (org.telegram.messenger.SharedConfig.getDevicePerformanceClass() >= org.telegram.messenger.SharedConfig.PERFORMANCE_CLASS_AVERAGE
                && android.os.Build.VERSION.SDK_INT >= 33) {
            final TextCheckCell glass = check(context, content, LocaleController.getString(R.string.AyuLiquidGlass),
                    org.telegram.messenger.LiteMode.isEnabledSetting(org.telegram.messenger.LiteMode.FLAG_LIQUID_GLASS), true);
            glass.setOnClickListener(v -> {
                final boolean on = !org.telegram.messenger.LiteMode.isEnabledSetting(org.telegram.messenger.LiteMode.FLAG_LIQUID_GLASS);
                org.telegram.messenger.LiteMode.toggleFlag(org.telegram.messenger.LiteMode.FLAG_LIQUID_GLASS, on);
                glass.setChecked(on);
            });
            info(context, content, R.string.AyuLiquidGlassInfo);
        } else {
            info(context, content, R.string.AyuLiquidGlassUnsupported);
        }

        header(context, content, R.string.AyuSpeedHeader);
        toggle(context, content, R.string.AyuMaxRefreshRate, "maxRefreshRate", AyuConfig.maxRefreshRate, false);
        info(context, content, R.string.AyuMaxRefreshRateInfo);

        header(context, content, R.string.AyuRoundHeader);
        final org.telegram.ui.Cells.TextSettingsCell roundCell = new org.telegram.ui.Cells.TextSettingsCell(context);
        roundCell.setBackground(Theme.getSelectorDrawable(true));
        roundCell.setTextAndValue(LocaleController.getString(R.string.AyuRoundQuality),
                org.telegram.utils.settings.SharedSettings.roundVideoOutputResolution.get().getSize() + "p, "
                        + org.telegram.utils.recorder.round.RoundVideoFrameRatePolicy.clamp(
                                org.telegram.utils.settings.SharedSettings.roundVideoFrameRate.get(),
                                org.telegram.utils.settings.SharedSettings.roundVideoOutputResolution.get()).getValue()
                        + " FPS", false);
        roundCell.setOnClickListener(v -> presentFragment(new org.telegram.ui.RoundVideoSettingsActivity()));
        content.addView(roundCell, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        info(context, content, R.string.AyuRoundInfo);

        header(context, content, R.string.AyuStorageHeader);
        usedCell = new org.telegram.ui.Cells.TextSettingsCell(context);
        usedCell.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundWhite));
        usedCell.setTextAndValue(LocaleController.getString(R.string.AyuStorageUsed), "\u2026", true);
        content.addView(usedCell, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        updateUsed();
        storageLimit(context, content);
        final org.telegram.ui.Cells.TextSettingsCell clearCell = new org.telegram.ui.Cells.TextSettingsCell(context);
        clearCell.setBackground(Theme.getSelectorDrawable(true));
        clearCell.setText(LocaleController.getString(R.string.AyuClearSaved), false);
        clearCell.setTextColor(Theme.getColor(Theme.key_text_RedBold));
        clearCell.setOnClickListener(v -> {
            if (getParentActivity() == null) {
                return;
            }
            new org.telegram.ui.ActionBar.AlertDialog.Builder(getParentActivity())
                    .setTitle(LocaleController.getString(R.string.AyuClearSaved))
                    .setMessage(LocaleController.getString(R.string.AyuClearSavedInfo))
                    .setPositiveButton(LocaleController.getString(R.string.Delete), (d, w) ->
                            org.telegram.messenger.Utilities.globalQueue.postRunnable(() -> {
                                com.radolyn.ayugram.utils.AyuStorage.clearEverything();
                                org.telegram.messenger.AndroidUtilities.runOnUIThread(this::updateUsed);
                            }))
                    .setNegativeButton(LocaleController.getString(R.string.Cancel), null)
                    .show();
        });
        content.addView(clearCell, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        info(context, content, R.string.AyuStorageInfo);

        final ScrollView scroll = new ScrollView(context);
        scroll.addView(content, LayoutHelper.createScroll(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0));
        final FrameLayout root = new FrameLayout(context);
        root.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundGray));
        root.addView(scroll, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));
        fragmentView = root;
        return fragmentView;
    }

    private org.telegram.ui.Cells.TextSettingsCell excludedCell;

    /** Lock, keeping period, excluded chats, backup and restore. */
    private void archiveSection(Context context, LinearLayout parent) {
        final boolean lockAvailable = com.radolyn.ayugram.utils.AyuArchiveLock.isAvailable(context);
        final TextCheckCell lock = check(context, parent, LocaleController.getString(R.string.AyuLockArchive),
                AyuConfig.lockArchive && lockAvailable, true);
        lock.setEnabled(lockAvailable || AyuConfig.lockArchive, null);
        lock.setOnClickListener(v -> {
            if (!com.radolyn.ayugram.utils.AyuArchiveLock.isAvailable(context)) {
                org.telegram.ui.Components.BulletinFactory.of(this).createErrorBulletin(
                        LocaleController.getString(R.string.AyuLockUnavailable)).show();
                return;
            }
            if (AyuConfig.lockArchive) {
                // Turning it off asks first: whoever holds the unlocked phone must not do it.
                com.radolyn.ayugram.utils.AyuArchiveLock.authenticate(getParentActivity(), () -> {
                    AyuConfig.set("lockArchive", false);
                    lock.setChecked(false);
                });
            } else {
                AyuConfig.set("lockArchive", true);
                com.radolyn.ayugram.utils.AyuArchiveLock.relock();
                lock.setChecked(true);
            }
        });

        final int[] days = {0, 7, 30, 90, 365};
        final org.telegram.ui.Cells.TextSettingsCell keep = new org.telegram.ui.Cells.TextSettingsCell(context);
        keep.setBackground(Theme.getSelectorDrawable(true));
        keep.setTextAndValue(LocaleController.getString(R.string.AyuRetention), retentionText(AyuConfig.retentionDays), true);
        keep.setOnClickListener(v -> {
            if (getParentActivity() == null) {
                return;
            }
            final CharSequence[] items = new CharSequence[days.length];
            for (int i = 0; i < days.length; i++) {
                items[i] = retentionText(days[i]);
            }
            new org.telegram.ui.ActionBar.AlertDialog.Builder(getParentActivity())
                    .setTitle(LocaleController.getString(R.string.AyuRetention))
                    .setItems(items, (dialog, which) -> {
                        AyuConfig.setRetentionDays(days[which]);
                        keep.setTextAndValue(LocaleController.getString(R.string.AyuRetention), retentionText(AyuConfig.retentionDays), true);
                        org.telegram.messenger.Utilities.globalQueue.postRunnable(() -> {
                            com.radolyn.ayugram.utils.AyuStorage.sweep();
                            org.telegram.messenger.AndroidUtilities.runOnUIThread(this::updateUsed);
                        });
                    })
                    .show();
        });
        parent.addView(keep, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        excludedCell = new org.telegram.ui.Cells.TextSettingsCell(context);
        excludedCell.setBackground(Theme.getSelectorDrawable(true));
        updateExcluded();
        excludedCell.setOnClickListener(v -> showExcluded());
        parent.addView(excludedCell, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        final org.telegram.ui.Cells.TextSettingsCell save = new org.telegram.ui.Cells.TextSettingsCell(context);
        save.setBackground(Theme.getSelectorDrawable(true));
        save.setText(LocaleController.getString(R.string.AyuBackupSave), true);
        save.setOnClickListener(v -> startActivityForResult(
                com.radolyn.ayugram.utils.AyuBackup.saveIntent(), com.radolyn.ayugram.utils.AyuBackup.REQUEST_SAVE));
        parent.addView(save, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        final org.telegram.ui.Cells.TextSettingsCell restore = new org.telegram.ui.Cells.TextSettingsCell(context);
        restore.setBackground(Theme.getSelectorDrawable(true));
        restore.setText(LocaleController.getString(R.string.AyuBackupRestore), false);
        restore.setOnClickListener(v -> {
            if (getParentActivity() == null) {
                return;
            }
            new org.telegram.ui.ActionBar.AlertDialog.Builder(getParentActivity())
                    .setTitle(LocaleController.getString(R.string.AyuBackupRestore))
                    .setMessage(LocaleController.getString(R.string.AyuBackupRestoreInfo))
                    .setPositiveButton(LocaleController.getString(R.string.AyuBackupChoose), (d, w) -> startActivityForResult(
                            com.radolyn.ayugram.utils.AyuBackup.openIntent(), com.radolyn.ayugram.utils.AyuBackup.REQUEST_OPEN))
                    .setNegativeButton(LocaleController.getString(R.string.Cancel), null)
                    .show();
        });
        parent.addView(restore, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
    }

    private static String retentionText(int days) {
        return days <= 0 ? LocaleController.getString(R.string.AyuRetentionForever)
                : LocaleController.formatPluralString("Days", days);
    }

    private void updateExcluded() {
        if (excludedCell != null) {
            excludedCell.setTextAndValue(LocaleController.getString(R.string.AyuExcludedChats),
                    String.valueOf(AyuConfig.excludedDialogs().size()), true);
        }
    }

    /** The excluded chats: tap one to keep saving it again, or add another from the chat list. */
    private void showExcluded() {
        if (getParentActivity() == null) {
            return;
        }
        final java.util.List<Long> ids = new java.util.ArrayList<>(AyuConfig.excludedDialogs());
        final CharSequence[] items = new CharSequence[ids.size() + 1];
        items[0] = LocaleController.getString(R.string.AyuExcludedAdd);
        for (int i = 0; i < ids.size(); i++) {
            items[i + 1] = dialogName(ids.get(i));
        }
        new org.telegram.ui.ActionBar.AlertDialog.Builder(getParentActivity())
                .setTitle(LocaleController.getString(R.string.AyuExcludedChats))
                .setItems(items, (dialog, which) -> {
                    if (which == 0) {
                        pickExcluded();
                    } else {
                        AyuConfig.setExcluded(ids.get(which - 1), false);
                        updateExcluded();
                    }
                })
                .setNegativeButton(LocaleController.getString(R.string.Close), null)
                .show();
    }

    private void pickExcluded() {
        final android.os.Bundle args = new android.os.Bundle();
        args.putBoolean("onlySelect", true);
        args.putBoolean("checkCanWrite", false);
        args.putBoolean("allowGlobalSearch", false);
        final org.telegram.ui.DialogsActivity picker = new org.telegram.ui.DialogsActivity(args);
        picker.setDelegate((fragment, dids, message, param, notify, scheduleDate, scheduleRepeatPeriod, topicsFragment) -> {
            for (int i = 0; i < dids.size(); i++) {
                AyuConfig.setExcluded(dids.get(i).dialogId, true);
            }
            updateExcluded();
            fragment.finishFragment();
            return true;
        });
        presentFragment(picker);
    }

    private String dialogName(long id) {
        final org.telegram.messenger.MessagesController controller = getMessagesController();
        if (id > 0) {
            final org.telegram.tgnet.TLRPC.User user = controller.getUser(id);
            if (user != null) {
                return org.telegram.messenger.UserObject.getUserName(user);
            }
        } else {
            final org.telegram.tgnet.TLRPC.Chat chat = controller.getChat(-id);
            if (chat != null) {
                return chat.title;
            }
        }
        return String.valueOf(id);
    }

    @Override
    public void onActivityResultFragment(int requestCode, int resultCode, android.content.Intent data) {
        if (requestCode != com.radolyn.ayugram.utils.AyuBackup.REQUEST_SAVE
                && requestCode != com.radolyn.ayugram.utils.AyuBackup.REQUEST_OPEN) {
            super.onActivityResultFragment(requestCode, resultCode, data);
            return;
        }
        if (resultCode != android.app.Activity.RESULT_OK || data == null || data.getData() == null
                || getParentActivity() == null) {
            return;
        }
        final android.net.Uri uri = data.getData();
        final boolean saving = requestCode == com.radolyn.ayugram.utils.AyuBackup.REQUEST_SAVE;
        final Context appContext = getParentActivity().getApplicationContext();
        final org.telegram.ui.ActionBar.AlertDialog progress = new org.telegram.ui.ActionBar.AlertDialog(
                getParentActivity(), org.telegram.ui.ActionBar.AlertDialog.ALERT_TYPE_SPINNER);
        progress.setCanCancel(false);
        progress.show();
        org.telegram.messenger.Utilities.globalQueue.postRunnable(() -> {
            String message;
            boolean ok;
            try {
                if (saving) {
                    final int files = com.radolyn.ayugram.utils.AyuBackup.write(appContext, uri);
                    message = LocaleController.formatString(R.string.AyuBackupSaved, files);
                } else {
                    final com.radolyn.ayugram.utils.AyuBackup.Restored restored =
                            com.radolyn.ayugram.utils.AyuBackup.restore(appContext, uri);
                    message = LocaleController.formatString(R.string.AyuBackupRestored, restored.files);
                }
                ok = true;
            } catch (Exception e) {
                org.telegram.messenger.FileLog.e("AyuGram: backup", e);
                message = LocaleController.formatString(R.string.AyuBackupFailed, String.valueOf(e.getMessage()));
                ok = false;
            }
            final String text = message;
            final boolean success = ok;
            org.telegram.messenger.AndroidUtilities.runOnUIThread(() -> {
                try {
                    progress.dismiss();
                } catch (Exception ignore) {
                }
                if (isFinishing()) {
                    return;
                }
                if (success) {
                    org.telegram.ui.Components.BulletinFactory.of(this).createSimpleBulletin(R.raw.done, text).show();
                } else {
                    org.telegram.ui.Components.BulletinFactory.of(this).createErrorBulletin(text).show();
                }
                updateUsed();
            });
        });
    }

    /** Reads the folder's size off the main thread; it walks the whole directory. */
    private void updateUsed() {
        if (usedCell == null) {
            return;
        }
        org.telegram.messenger.Utilities.globalQueue.postRunnable(() -> {
            final String size = com.radolyn.ayugram.utils.AyuStorage.usedReadable();
            org.telegram.messenger.AndroidUtilities.runOnUIThread(() -> {
                if (usedCell != null && !isFinishing()) {
                    usedCell.setTextAndValue(LocaleController.getString(R.string.AyuStorageUsed), size, true);
                }
            });
        });
    }

    /** How much space the kept files may take. 0 GB means no limit. */
    private void storageLimit(Context context, LinearLayout parent) {
        final int[] options = {1, 2, 5, 10, 0};
        final org.telegram.ui.Cells.TextSettingsCell cell = new org.telegram.ui.Cells.TextSettingsCell(context);
        cell.setBackground(Theme.getSelectorDrawable(true));
        cell.setTextAndValue(LocaleController.getString(R.string.AyuStorageLimit), limitText(AyuConfig.savedLimitGb), true);
        cell.setOnClickListener(v -> {
            if (getParentActivity() == null) {
                return;
            }
            final CharSequence[] items = new CharSequence[options.length];
            for (int i = 0; i < options.length; i++) {
                items[i] = limitText(options[i]);
            }
            new org.telegram.ui.ActionBar.AlertDialog.Builder(getParentActivity())
                    .setTitle(LocaleController.getString(R.string.AyuStorageLimit))
                    .setItems(items, (dialog, which) -> {
                        AyuConfig.setSavedLimitGb(options[which]);
                        cell.setTextAndValue(LocaleController.getString(R.string.AyuStorageLimit), limitText(AyuConfig.savedLimitGb), true);
                        org.telegram.messenger.Utilities.globalQueue.postRunnable(() -> {
                            com.radolyn.ayugram.utils.AyuStorage.sweep();
                            org.telegram.messenger.AndroidUtilities.runOnUIThread(this::updateUsed);
                        });
                    })
                    .show();
        });
        parent.addView(cell, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
    }

    private static String limitText(int gb) {
        return gb <= 0 ? LocaleController.getString(R.string.AyuStorageUnlimited)
                : LocaleController.formatString(R.string.AyuStorageLimitValue, gb);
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
