/*
 * Ghost mode, after AyuGram for Android's request hook (Copyright @Radolyn, 2023).
 * Ported to Telegram 13.4.6 for the kolubik fork, with replies of the right type.
 */
package com.radolyn.ayugram.utils;

import com.radolyn.ayugram.AyuConfig;

import org.telegram.messenger.FileLog;
import org.telegram.tgnet.RequestDelegate;
import org.telegram.tgnet.RequestDelegateTimestamp;
import org.telegram.tgnet.TLObject;
import org.telegram.tgnet.TLRPC;
import org.telegram.tgnet.tl.TL_account;
import org.telegram.tgnet.tl.TL_stories;

/**
 * Filters outgoing requests for ghost mode, at the one place every request goes
 * through. What it holds back is answered locally with a reply of the type the
 * caller expects, so the rest of the app carries on as if the server agreed.
 */
public final class AyuGhost {

    private AyuGhost() {
    }

    /** @return true when the request must not be sent. */
    public static boolean intercept(TLObject object, RequestDelegate onComplete, RequestDelegateTimestamp onCompleteTimestamp) {
        AyuConfig.load();

        // Typing and upload progress: dropped; nobody waits on a reply.
        if (!AyuConfig.sendUploadProgress
                && (object instanceof TLRPC.TL_messages_setTyping || object instanceof TLRPC.TL_messages_setEncryptedTyping)) {
            return true;
        }

        // Online status: still sent, but always as offline, so the session stays alive.
        if (!AyuConfig.sendOnlinePackets && object instanceof TL_account.updateStatus) {
            ((TL_account.updateStatus) object).offline = true;
            return false;
        }

        if (AyuConfig.sendReadPackets) {
            return false;
        }

        // Read receipts. readHistory and readMessageContents return affected
        // messages; pts -1 is Telegram's own "no pts", which processNewDifferenceParams skips.
        if (object instanceof TLRPC.TL_messages_readHistory || object instanceof TLRPC.TL_messages_readMessageContents) {
            final TLRPC.TL_messages_affectedMessages fake = new TLRPC.TL_messages_affectedMessages();
            fake.pts = -1;
            fake.pts_count = 0;
            reply(fake, onComplete, onCompleteTimestamp);
            return true;
        }
        // These return Bool.
        if (object instanceof TLRPC.TL_channels_readHistory || object instanceof TLRPC.TL_channels_readMessageContents
                || object instanceof TLRPC.TL_messages_readDiscussion || object instanceof TLRPC.TL_messages_readEncryptedHistory
                || object instanceof TL_stories.TL_stories_incrementStoryViews) {
            reply(new TLRPC.TL_boolTrue(), onComplete, onCompleteTimestamp);
            return true;
        }
        // Marking stories seen returns a vector of ids nobody reads back: hold it back silently.
        if (object instanceof TL_stories.TL_stories_readStories) {
            return true;
        }
        return false;
    }

    /**
     * True when the other side must not be told about a screenshot. Telegram
     * sends that notice for a secret chat and for one-time media in a private
     * chat; ghost mode, which already holds back read receipts, holds this back
     * too. {@link org.telegram.messenger.MediaController} asks before sending.
     */
    public static boolean suppressScreenshotNotice() {
        AyuConfig.load();
        return !AyuConfig.sendReadPackets;
    }

    private static void reply(TLObject response, RequestDelegate onComplete, RequestDelegateTimestamp onCompleteTimestamp) {
        try {
            if (onComplete != null) {
                onComplete.run(response, null);
            }
            if (onCompleteTimestamp != null) {
                onCompleteTimestamp.run(response, null, 0);
            }
        } catch (Exception e) {
            FileLog.e(e);
        }
    }
}
