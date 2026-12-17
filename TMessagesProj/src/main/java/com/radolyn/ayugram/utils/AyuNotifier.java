package com.radolyn.ayugram.utils;

import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.text.TextUtils;

import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;

import com.radolyn.ayugram.AyuConfig;
import com.radolyn.ayugram.database.AyuMessageBase;
import com.radolyn.ayugram.history.AyuMessageUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.ContactsController;
import org.telegram.messenger.DialogObject;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.R;
import org.telegram.messenger.UserConfig;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.LaunchActivity;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

/**
 * Tells, with a notification of its own, that someone deleted or edited a message. Events of
 * one chat are gathered into one notification with the latest lines, so a burst of deletions
 * does not ring once per message. Tapping it opens the chat.
 */
public final class AyuNotifier {

    private static final String CHANNEL = "ayu_events";

    /** What one chat's notification shows: its latest lines and the totals. */
    private static final class Burst {
        final List<String> lines = new ArrayList<>();
        int deleted;
        int edited;
        long lastEventMs;
    }

    private static final HashMap<Long, Burst> bursts = new HashMap<>();
    private static boolean channelReady;

    private AyuNotifier() {
    }

    /** A message someone deleted was kept. Called from the storage queue. */
    public static void onDeleted(int account, AyuMessageBase row) {
        if (row == null || !allowed(account, row, AyuConfig.notifyDeleted)) {
            return;
        }
        final String line = LocaleController.formatString(R.string.AyuNotifyDeletedLine, body(row));
        post(account, row.dialogId, line, true);
    }

    /** A message was edited and its earlier version kept. */
    public static void onEdited(int account, AyuMessageBase before, TLRPC.Message after) {
        if (before == null || after == null || !allowed(account, before, AyuConfig.notifyEdited)) {
            return;
        }
        final String line = LocaleController.formatString(R.string.AyuNotifyEditedLine,
                body(before), AyuNotifyPolicy.preview(after.message, AyuNotifyPolicy.PREVIEW_CHARS / 2));
        post(account, before.dialogId, line, false);
    }

    private static boolean allowed(int account, AyuMessageBase row, boolean enabled) {
        AyuConfig.load();
        final long dialogId = row.dialogId;
        final long self = UserConfig.getInstance(account).getClientUserId();
        final boolean userDialog = DialogObject.isUserDialog(dialogId);
        boolean bot = false;
        if (userDialog) {
            final TLRPC.User user = MessagesController.getInstance(account).getUser(dialogId);
            bot = user != null && user.bot;
        }
        final boolean own = AyuArchiveLayout.isOutgoing(row.flags, row.fromId, self) || dialogId == self;
        return AyuNotifyPolicy.shouldNotify(enabled, AyuConfig.isNotifyMuted(dialogId),
                AyuConfig.notifyPrivateOnly, userDialog, bot, own);
    }

    private static String body(AyuMessageBase row) {
        if (!TextUtils.isEmpty(row.text)) {
            return "«" + AyuNotifyPolicy.preview(row.text, AyuNotifyPolicy.PREVIEW_CHARS) + "»";
        }
        switch (AyuMessageUtils.mediaKind(row)) {
            case AyuMessageUtils.MEDIA_PHOTO: return LocaleController.getString(R.string.AttachPhoto);
            case AyuMessageUtils.MEDIA_VIDEO: return LocaleController.getString(R.string.AttachVideo);
            case AyuMessageUtils.MEDIA_ROUND: return LocaleController.getString(R.string.AttachRound);
            case AyuMessageUtils.MEDIA_VOICE: return LocaleController.getString(R.string.AttachAudio);
            case AyuMessageUtils.MEDIA_AUDIO: return LocaleController.getString(R.string.AttachMusic);
            case AyuMessageUtils.MEDIA_GIF: return LocaleController.getString(R.string.AttachGif);
            case AyuMessageUtils.MEDIA_STICKER: return LocaleController.getString(R.string.AttachSticker);
            case AyuMessageUtils.MEDIA_FILE: return LocaleController.getString(R.string.AttachDocument);
            default: return "—";
        }
    }

    private static void post(int account, long dialogId, String line, boolean deleted) {
        // Shown from the main thread: names come from the caches there, and the map stays simple.
        AndroidUtilities.runOnUIThread(() -> {
            try {
                final long now = System.currentTimeMillis();
                Burst burst = bursts.get(dialogId);
                if (burst == null || now - burst.lastEventMs > AyuNotifyPolicy.BURST_MS) {
                    burst = new Burst();
                    bursts.put(dialogId, burst);
                }
                burst.lastEventMs = now;
                if (deleted) {
                    burst.deleted++;
                } else {
                    burst.edited++;
                }
                burst.lines.add(line);
                while (burst.lines.size() > AyuNotifyPolicy.MAX_LINES) {
                    burst.lines.remove(0);
                }
                show(account, dialogId, burst);
            } catch (Exception e) {
                FileLog.e("AyuGram: notify", e);
            }
        });
    }

    private static void show(int account, long dialogId, Burst burst) {
        final Context context = ApplicationLoader.applicationContext;
        ensureChannel(context);

        final String title = chatName(account, dialogId);
        final StringBuilder summary = new StringBuilder();
        if (burst.deleted > 0) {
            summary.append(LocaleController.formatString(R.string.AyuDeletedCount, burst.deleted));
        }
        if (burst.edited > 0) {
            if (summary.length() > 0) {
                summary.append(" · ");
            }
            summary.append(LocaleController.formatString(R.string.AyuEditedCount, burst.edited));
        }
        final NotificationCompat.InboxStyle style = new NotificationCompat.InboxStyle()
                .setSummaryText(summary.toString());
        for (String line : burst.lines) {
            style.addLine(line);
        }

        final Intent intent = new Intent(context, LaunchActivity.class);
        intent.setAction("com.tmessages.openchat" + Math.random() + Integer.MAX_VALUE);
        if (DialogObject.isUserDialog(dialogId)) {
            intent.putExtra("userId", dialogId);
        } else {
            intent.putExtra("chatId", -dialogId);
        }
        intent.putExtra("currentAccount", account);
        intent.setFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP);
        final PendingIntent open = PendingIntent.getActivity(context, notificationId(dialogId), intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        final NotificationCompat.Builder builder = new NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.notification)
                .setContentTitle(title)
                .setContentText(burst.lines.get(burst.lines.size() - 1))
                .setSubText(LocaleController.getString(R.string.AyuNotifySource))
                .setStyle(style)
                .setNumber(burst.deleted + burst.edited)
                .setAutoCancel(true)
                .setOnlyAlertOnce(false)
                .setCategory(NotificationCompat.CATEGORY_MESSAGE)
                .setContentIntent(open);
        try {
            NotificationManagerCompat.from(context).notify(notificationId(dialogId), builder.build());
        } catch (SecurityException e) {
            // Notifications not allowed on Android 13+: nothing to show, nothing to fix here.
            FileLog.e("AyuGram: notification permission missing", e);
        }
    }

    private static int notificationId(long dialogId) {
        // Away from Telegram's own ids, which are small numbers and dialog hashes.
        return 0x41590000 ^ (int) (dialogId ^ (dialogId >>> 32));
    }

    private static String chatName(int account, long dialogId) {
        final MessagesController controller = MessagesController.getInstance(account);
        if (DialogObject.isUserDialog(dialogId)) {
            final TLRPC.User user = controller.getUser(dialogId);
            if (user != null) {
                return ContactsController.formatName(user.first_name, user.last_name);
            }
        } else {
            final TLRPC.Chat chat = controller.getChat(-dialogId);
            if (chat != null) {
                return chat.title;
            }
        }
        return LocaleController.getString(R.string.AyuSaved);
    }

    private static void ensureChannel(Context context) {
        if (channelReady || Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            channelReady = true;
            return;
        }
        final NotificationManager manager = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager != null && manager.getNotificationChannel(CHANNEL) == null) {
            final NotificationChannel channel = new NotificationChannel(CHANNEL,
                    LocaleController.getString(R.string.AyuNotifyChannel), NotificationManager.IMPORTANCE_DEFAULT);
            channel.setDescription(LocaleController.getString(R.string.AyuNotifyChannelInfo));
            manager.createNotificationChannel(channel);
        }
        channelReady = true;
    }
}
