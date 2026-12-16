package com.radolyn.ayugram.ui;

import android.text.SpannableStringBuilder;
import android.text.TextUtils;
import android.text.style.StyleSpan;

import com.radolyn.ayugram.AyuConstants;
import com.radolyn.ayugram.database.AyuStore;
import com.radolyn.ayugram.database.EditedMessage;

import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.R;
import org.telegram.messenger.UserConfig;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;

import java.util.List;

/**
 * Shows the kept earlier versions of a message, oldest first, then the current
 * one. A plain dialog on purpose: it works for every message type and does not
 * depend on the chat cell's internals.
 */
public final class AyuEditHistoryDialog {

    private AyuEditHistoryDialog() {
    }

    public static void show(BaseFragment fragment, MessageObject message) {
        if (fragment == null || fragment.getParentActivity() == null || message == null) {
            return;
        }
        final long userId = UserConfig.getInstance(message.currentAccount).getClientUserId();
        final List<EditedMessage> revisions = AyuStore.get().getRevisions(userId, message.getDialogId(), message.getId());

        final SpannableStringBuilder text = new SpannableStringBuilder();
        if (revisions.isEmpty()) {
            text.append(LocaleController.getString(R.string.AyuEditHistoryEmpty));
        }
        for (EditedMessage revision : revisions) {
            appendVersion(text, LocaleController.formatString(R.string.AyuWas, formatDate(revision.entityCreateDate)),
                    describe(revision.text, revision.documentType));
        }
        if (!revisions.isEmpty()) {
            appendVersion(text, LocaleController.getString(R.string.EditedMessage),
                    describe(message.messageOwner != null ? message.messageOwner.message : null,
                            message.messageOwner != null && message.messageOwner.media != null ? AyuConstants.DOCUMENT_TYPE_FILE : AyuConstants.DOCUMENT_TYPE_NONE));
        }

        new AlertDialog.Builder(fragment.getParentActivity(), fragment.getResourceProvider())
                .setTitle(LocaleController.getString(R.string.AyuEditHistory))
                .setMessage(text)
                .setPositiveButton(LocaleController.getString(R.string.OK), null)
                .show();
    }

    private static void appendVersion(SpannableStringBuilder out, String heading, CharSequence body) {
        if (out.length() > 0) {
            out.append("\n\n");
        }
        final int start = out.length();
        out.append(heading);
        out.setSpan(new StyleSpan(android.graphics.Typeface.BOLD), start, out.length(), 0);
        out.append("\n").append(body);
    }

    private static CharSequence describe(String text, int documentType) {
        if (!TextUtils.isEmpty(text)) {
            return text;
        }
        switch (documentType) {
            case AyuConstants.DOCUMENT_TYPE_PHOTO:
                return LocaleController.getString(R.string.AttachPhoto);
            case AyuConstants.DOCUMENT_TYPE_STICKER:
                return LocaleController.getString(R.string.AttachSticker);
            case AyuConstants.DOCUMENT_TYPE_FILE:
                return LocaleController.getString(R.string.AttachDocument);
            default:
                return "—";
        }
    }

    private static String formatDate(int unixSeconds) {
        return LocaleController.formatDateAudio(unixSeconds, true);
    }
}
