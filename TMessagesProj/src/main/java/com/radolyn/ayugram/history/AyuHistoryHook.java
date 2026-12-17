package com.radolyn.ayugram.history;

import android.util.Log;
import android.util.Pair;
import android.util.SparseArray;

import com.radolyn.ayugram.AyuConfig;
import com.radolyn.ayugram.database.AyuStore;
import com.radolyn.ayugram.database.DeletedMessageFull;
import com.radolyn.ayugram.database.DeletedMessageReaction;

import org.telegram.messenger.MessageObject;
import org.telegram.messenger.UserConfig;
import org.telegram.tgnet.TLRPC;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Puts messages that were deleted, and that AyuGram saved, back into a chat's
 * history as it loads, so they show up where they were with a "deleted" mark.
 *
 * Independent implementation of the interface the closed-source
 * AyuGram4A_proprietary module provided; ChatActivity computes the id range,
 * this class fills it.
 */
public final class AyuHistoryHook {

    private static final String TAG = "AyuGram";

    private AyuHistoryHook() {
    }

    /**
     * Returns the smallest and largest ids in a loaded batch, as (first =
     * smaller, second = bigger). Secret chats use negative ids, so this is plain
     * numeric order. An empty batch yields (0, 0); the caller checks emptiness
     * before using it.
     */
    public static Pair<Integer, Integer> getMinAndMaxIds(ArrayList<MessageObject> messages) {
        if (messages == null || messages.isEmpty()) {
            return new Pair<>(0, 0);
        }
        int min = Integer.MAX_VALUE;
        int max = Integer.MIN_VALUE;
        for (MessageObject message : messages) {
            final int id = message.getId();
            if (id == 0) {
                continue;
            }
            min = Math.min(min, id);
            max = Math.max(max, id);
        }
        if (min == Integer.MAX_VALUE) {
            return new Pair<>(0, 0);
        }
        return new Pair<>(min, max);
    }

    /**
     * Adds the saved deleted messages whose ids fall in [startId, endId] to
     * {@code messArr} and to {@code messagesDict[0]}, keeping the batch in the
     * order ChatActivity expects: newest first.
     */
    /**
     * The id range to fill for a loaded batch, or null for none. Opens the range
     * upward when the batch reaches the dialog's newest message (so a deleted last
     * message shows), and downward when the start of history was reached.
     */
    public static int[] rangeFor(ArrayList<MessageObject> batch, ArrayList<MessageObject> shown, TLRPC.Dialog dialog,
                                 int loadType, boolean isEnd, boolean isCache) {
        if (batch.isEmpty()) {
            // Paging past the oldest shown message found nothing more: anything kept below it.
            if (isCache || shown == null || shown.isEmpty()) {
                return null;
            }
            int minShown = Integer.MAX_VALUE;
            for (MessageObject m : shown) {
                if (m.getId() > 0 && !m.ayuDeleted) {
                    minShown = Math.min(minShown, m.getId());
                }
            }
            return minShown == Integer.MAX_VALUE ? null : new int[]{1, minShown - 1};
        }
        final Pair<Integer, Integer> ids = getMinAndMaxIds(batch);
        if (ids.first <= 0) {
            return null;
        }
        int start = ids.first;
        int end = ids.second;
        if (dialog != null && dialog.top_message <= end) {
            end = Integer.MAX_VALUE;
        }
        if (isEnd && loadType != 1) {
            start = 1;
        }
        return new int[]{start, end};
    }

    public static void doHook(int account, ArrayList<MessageObject> messArr, SparseArray<MessageObject>[] messagesDict,
                              int startId, int endId, long dialogId, int limit, long topicId, boolean ascending) {
        if (!AyuConfig.saveDeletedMessageFor(account, dialogId)) {
            return;
        }
        final List<DeletedMessageFull> saved;
        try {
            final long userId = UserConfig.getInstance(account).getClientUserId();
            saved = AyuStore.get().getDeleted(userId, dialogId, topicId, startId, endId, limit);
        } catch (Exception e) {
            Log.e(TAG, "could not read deleted messages", e);
            return;
        }
        if (saved == null || saved.isEmpty()) {
            return;
        }

        final SparseArray<MessageObject> shown = messagesDict != null && messagesDict.length > 0 ? messagesDict[0] : null;
        boolean added = false;
        for (DeletedMessageFull full : saved) {
            if (full == null || full.message == null) {
                continue;
            }
            final int id = full.message.messageId;
            // Already on screen, or already in this batch: Telegram still has it.
            if (shown != null && shown.get(id) != null || containsId(messArr, id)) {
                continue;
            }
            final MessageObject restored = toMessageObject(account, full);
            if (restored == null) {
                continue;
            }
            messArr.add(restored);
            added = true;
        }
        if (!added) {
            return;
        }

        // Keep the batch's own direction: newest first as the server sends it, or
        // oldest first when ChatActivity reversed it (loading newer messages).
        Collections.sort(messArr, (a, b) -> ascending
                ? Integer.compare(a.getId(), b.getId())
                : Integer.compare(b.getId(), a.getId()));
    }

    private static boolean containsId(ArrayList<MessageObject> messages, int id) {
        for (MessageObject message : messages) {
            if (message.getId() == id) {
                return true;
            }
        }
        return false;
    }

    /** Rebuilds a displayable message from a saved deleted row. */
    static MessageObject toMessageObject(int account, DeletedMessageFull full) {
        try {
            final TLRPC.TL_message msg = new TLRPC.TL_message();
            AyuMessageUtils.map(full.message, msg, account);
            AyuMessageUtils.mapMedia(full.message, msg);
            msg.reactions = toReactions(full.reactions);
            final MessageObject restored = new MessageObject(account, msg, true, true);
            restored.ayuDeleted = true;
            return restored;
        } catch (Exception e) {
            Log.e(TAG, "could not restore deleted message " + full.message.messageId, e);
            return null;
        }
    }

    /**
     * Rebuilds a message from any kept row, a deleted one or an earlier version, to open its
     * media in Telegram's own viewer and player. Copies a kept photo back into the cache, so
     * call it off the main thread.
     */
    public static MessageObject toViewableMessage(int account, com.radolyn.ayugram.database.AyuMessageBase row) {
        try {
            final TLRPC.TL_message msg = new TLRPC.TL_message();
            AyuMessageUtils.map(row, msg, account);
            AyuMessageUtils.mapMedia(row, msg);
            final MessageObject restored = new MessageObject(account, msg, false, true);
            restored.ayuDeleted = row instanceof com.radolyn.ayugram.database.DeletedMessage;
            return restored;
        } catch (Exception e) {
            Log.e(TAG, "could not rebuild kept message " + row.messageId, e);
            return null;
        }
    }

    private static TLRPC.TL_messageReactions toReactions(List<DeletedMessageReaction> saved) {
        if (saved == null || saved.isEmpty()) {
            return null;
        }
        final TLRPC.TL_messageReactions reactions = new TLRPC.TL_messageReactions();
        for (DeletedMessageReaction item : saved) {
            final TLRPC.ReactionCount count = new TLRPC.TL_reactionCount();
            count.count = item.count;
            count.chosen = item.selfSelected;
            if (item.isCustom) {
                final TLRPC.TL_reactionCustomEmoji custom = new TLRPC.TL_reactionCustomEmoji();
                custom.document_id = item.documentId;
                count.reaction = custom;
            } else if (item.emoticon != null) {
                final TLRPC.TL_reactionEmoji emoji = new TLRPC.TL_reactionEmoji();
                emoji.emoticon = item.emoticon;
                count.reaction = emoji;
            } else {
                continue;
            }
            reactions.results.add(count);
        }
        return reactions.results.isEmpty() ? null : reactions;
    }
}
