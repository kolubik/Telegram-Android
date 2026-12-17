package com.radolyn.ayugram;

import com.radolyn.ayugram.messages.AyuMessagesController;
import com.radolyn.ayugram.messages.AyuSavePreferences;
import com.radolyn.ayugram.utils.AyuState;

import org.telegram.messenger.FileLog;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.MessagesStorage;
import org.telegram.tgnet.TLRPC;

import java.util.ArrayList;

/**
 * The few calls Telegram's own code makes into AyuGram. Kept here so each hook in
 * Telegram is one line and the logic stays out of Telegram's classes.
 */
public final class AyuHooks {

    private AyuHooks() {
    }

    /** The user deleted these: let the server's echo through, keep no copy. */
    public static void onUserDelete(int account, long dialogId, ArrayList<Integer> ids) {
        if (ids == null) {
            return;
        }
        for (Integer id : ids) {
            if (id != null) {
                AyuState.permitDeleteMessage(dialogId, id);
            }
        }
    }

    /**
     * On the storage queue, before Telegram removes server-deleted messages from
     * its cache: keep a copy of each. {@code key} is the dialog, or 0 when the
     * server did not say (private chats and basic groups).
     */
    public static void beforeServerDelete(int account, long key, ArrayList<Integer> ids) {
        try {
            AyuConfig.load();
            if (!AyuConfig.saveDeletedMessages || ids == null || ids.isEmpty()) {
                return;
            }
            final ArrayList<TLRPC.Message> messages = MessagesStorage.getInstance(account).getMessagesForAyuOnQueue(key, ids);
            AyuConfig.countDeletesSeen(ids.size());
            AyuConfig.countDeletesFound(messages.size());
            final MessagesController controller = MessagesController.getInstance(account);
            final int now = (int) (System.currentTimeMillis() / 1000);
            for (TLRPC.Message message : messages) {
                final long dialogId = message.dialog_id != 0 ? message.dialog_id : MessageObject.getDialogId(message);
                if (AyuState.isDeletePermitted(dialogId, message.id)) {
                    continue;
                }
                final long topicId = MessageObject.getTopicId(account, message, controller.isForum(dialogId));
                AyuMessagesController.getInstance().onMessageDeleted(
                        new AyuSavePreferences(message, account, dialogId, topicId, message.id, now));
            }
        } catch (Exception e) {
            FileLog.e("AyuGram: beforeServerDelete", e);
        }
    }

    /**
     * On the storage queue, before Telegram strips a message's media: one-time
     * media that was viewed, and secret-chat media whose timer ran out. Keeps a
     * copy, including the file, so the message comes back with a "deleted" mark.
     */
    public static void beforeMediaWiped(int account, long dialogId, int messageId, TLRPC.Message message) {
        try {
            if (message == null || !AyuConfig.keepOnceMedia()) {
                return;
            }
            final long dialog = dialogId != 0 ? dialogId : MessageObject.getDialogId(message);
            final long topicId = MessageObject.getTopicId(account, message, MessagesController.getInstance(account).isForum(dialog));
            final int now = (int) (System.currentTimeMillis() / 1000);
            AyuMessagesController.getInstance().onMessageDeleted(
                    new AyuSavePreferences(message, account, dialog, topicId, messageId, now), true);
        } catch (Exception e) {
            FileLog.e("AyuGram: beforeMediaWiped", e);
        }
    }

    /**
     * From the main thread, when one-time media has just been viewed and Telegram
     * is about to expire it. Copies the file out of Telegram's cache, which is
     * cleaned behind the app's back, and keeps the message as a saved copy.
     */
    public static void onOnceMediaViewed(int account, long dialogId, int messageId) {
        try {
            if (!AyuConfig.keepOnceMedia()) {
                return;
            }
            final MessagesStorage storage = MessagesStorage.getInstance(account);
            final ArrayList<Integer> ids = new ArrayList<>(1);
            ids.add(messageId);
            storage.getStorageQueue().postRunnable(() -> {
                for (TLRPC.Message message : storage.getMessagesForAyuOnQueue(dialogId, ids)) {
                    beforeMediaWiped(account, dialogId, messageId, message);
                }
            });
        } catch (Exception e) {
            FileLog.e("AyuGram: onOnceMediaViewed", e);
        }
    }

    /** True when one-time media must stay in the chat after it is viewed. */
    public static boolean keepOnceMedia() {
        return AyuConfig.keepOnceMedia();
    }

    /** On the storage queue, before Telegram overwrites a message with its edited version. */
    public static void onMessageEdited(int account, long dialogId, TLRPC.Message oldMessage, TLRPC.Message newMessage, boolean sameMedia) {
        try {
            if (oldMessage == null || newMessage == null) {
                return;
            }
            if (sameMedia && android.text.TextUtils.equals(oldMessage.message, newMessage.message)) {
                return; // a reaction, view count or similar changed, not the message
            }
            final AyuSavePreferences prefs = new AyuSavePreferences(oldMessage, account);
            prefs.setDialogId(dialogId);
            AyuMessagesController.getInstance().onMessageEdited(prefs, newMessage);
        } catch (Exception e) {
            FileLog.e("AyuGram: onMessageEdited", e);
        }
    }
}
