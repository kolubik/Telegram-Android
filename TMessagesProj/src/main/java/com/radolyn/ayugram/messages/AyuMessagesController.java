/*
 * Based on AyuGram for Android's AyuMessagesController.
 * Copyright @Radolyn, 2023. Credit to the original author.
 * Ported to the kolubik fork: plain SQLite store, app-private attachments.
 */
package com.radolyn.ayugram.messages;

import android.text.TextUtils;

import com.radolyn.ayugram.AyuConfig;
import com.radolyn.ayugram.database.AyuStore;
import com.radolyn.ayugram.database.DeletedMessage;
import com.radolyn.ayugram.database.DeletedMessageReaction;
import com.radolyn.ayugram.database.EditedMessage;
import com.radolyn.ayugram.history.AyuMessageUtils;

import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLog;
import org.telegram.tgnet.TLRPC;

import java.io.File;

/**
 * Keeps a copy of a message when it is deleted, and the previous version when
 * it is edited. Called from Telegram's storage queue, off the main thread.
 */
public final class AyuMessagesController {

    private static volatile AyuMessagesController instance;

    public static AyuMessagesController getInstance() {
        if (instance == null) {
            synchronized (AyuMessagesController.class) {
                if (instance == null) {
                    instance = new AyuMessagesController();
                }
            }
        }
        return instance;
    }

    /**
     * Where kept attachments go: the app's own external files folder, which
     * needs no storage permission on any Android version and is not touched by
     * Telegram's cache cleaner.
     */
    public static File attachmentsPath() {
        File base = ApplicationLoader.applicationContext.getExternalFilesDir("SavedAttachments");
        if (base == null) {
            base = new File(ApplicationLoader.applicationContext.getFilesDir(), "SavedAttachments");
        }
        if (!base.exists()) {
            base.mkdirs();
        }
        return base;
    }

    public void onMessageEdited(AyuSavePreferences prefs, TLRPC.Message newMessage) {
        try {
            if (prefs.getMessage() == null || newMessage == null
                    || !AyuConfig.saveEditedMessageFor(prefs.getAccountId(), prefs.getDialogId())) {
                return;
            }
            final TLRPC.Message oldMessage = prefs.getMessage();
            final boolean sameMedia = sameMedia(oldMessage, newMessage);
            if (sameMedia && TextUtils.equals(oldMessage.message, newMessage.message)) {
                return; // reactions or views changed, not the content
            }
            final EditedMessage revision = new EditedMessage();
            AyuMessageUtils.map(prefs, revision);
            AyuMessageUtils.mapMedia(prefs, revision, !sameMedia && AyuConfig.saveMedia);

            final AyuStore store = AyuStore.get();
            if (!sameMedia && !TextUtils.isEmpty(revision.mediaPath)) {
                final EditedMessage last = store.getLastRevision(prefs.getUserId(), prefs.getDialogId(), prefs.getMessageId());
                if (last != null && last.mediaPath != null && !TextUtils.equals(revision.mediaPath, last.mediaPath)
                        && !last.mediaPath.startsWith(attachmentsPath().getAbsolutePath())) {
                    // Earlier revisions pointed at Telegram's cache copy; point them at the kept one.
                    store.replaceRevisionAttachment(prefs.getUserId(), prefs.getDialogId(), prefs.getMessageId(), last.mediaPath, revision.mediaPath);
                }
            }
            store.insertEdited(revision);
            com.radolyn.ayugram.utils.AyuNotifier.onEdited(prefs.getAccountId(), revision, newMessage);
        } catch (Exception e) {
            FileLog.e("AyuGram: onMessageEdited", e);
        }
    }

    public void onMessageDeleted(AyuSavePreferences prefs) {
        onMessageDeleted(prefs, false);
    }

    /**
     * @param force keep the message even when "save deleted messages" is off:
     *              used for one-time media, which has its own switch.
     */
    public void onMessageDeleted(AyuSavePreferences prefs, boolean force) {
        try {
            if (prefs.getMessage() == null
                    || !force && !AyuConfig.saveDeletedMessageFor(prefs.getAccountId(), prefs.getDialogId())) {
                return;
            }
            final AyuStore store = AyuStore.get();
            if (store.existsDeleted(prefs.getUserId(), prefs.getDialogId(), prefs.getTopicId(), prefs.getMessageId())) {
                return;
            }
            final DeletedMessage deleted = new DeletedMessage();
            AyuMessageUtils.map(prefs, deleted);
            AyuMessageUtils.mapMedia(prefs, deleted, AyuConfig.saveMedia);
            final long fakeId = store.insertDeleted(deleted);

            final TLRPC.Message msg = prefs.getMessage();
            if (fakeId > 0 && AyuConfig.saveReactions && msg.reactions != null && msg.reactions.results != null) {
                for (TLRPC.ReactionCount count : msg.reactions.results) {
                    final DeletedMessageReaction r = new DeletedMessageReaction();
                    r.deletedMessageId = fakeId;
                    r.count = count.count;
                    r.selfSelected = count.chosen;
                    if (count.reaction instanceof TLRPC.TL_reactionEmoji) {
                        r.emoticon = ((TLRPC.TL_reactionEmoji) count.reaction).emoticon;
                    } else if (count.reaction instanceof TLRPC.TL_reactionCustomEmoji) {
                        r.documentId = ((TLRPC.TL_reactionCustomEmoji) count.reaction).document_id;
                        r.isCustom = true;
                    } else {
                        continue; // paid or empty reactions: nothing to show again
                    }
                    store.insertReaction(r);
                }
            }
            // One-time media the account viewed was not deleted by anyone: nothing to tell.
            if (!force && fakeId > 0) {
                com.radolyn.ayugram.utils.AyuNotifier.onDeleted(prefs.getAccountId(), deleted);
            }
            // Keep the folder inside its limit; throttled, so this is cheap.
            com.radolyn.ayugram.utils.AyuStorage.sweepLater();
        } catch (Exception e) {
            FileLog.e("AyuGram: onMessageDeleted", e);
        }
    }

    public boolean hasRevisions(long userId, long dialogId, int messageId) {
        try {
            return AyuStore.get().hasRevisions(userId, dialogId, messageId);
        } catch (Exception e) {
            FileLog.e(e);
            return false;
        }
    }

    private static boolean sameMedia(TLRPC.Message a, TLRPC.Message b) {
        if (a.media == b.media) {
            return true;
        }
        if (a.media == null || b.media == null || a.media.getClass() != b.media.getClass()) {
            return false;
        }
        if (a.media instanceof TLRPC.TL_messageMediaPhoto && a.media.photo != null && b.media.photo != null) {
            return a.media.photo.id == b.media.photo.id;
        }
        if (a.media instanceof TLRPC.TL_messageMediaDocument && a.media.document != null && b.media.document != null) {
            return a.media.document.id == b.media.document.id;
        }
        return true;
    }
}
