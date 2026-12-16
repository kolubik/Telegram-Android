package com.radolyn.ayugram.utils;

import java.util.HashSet;
import java.util.Set;

/**
 * Deletions the user made themselves. Those are not copies to keep: when the
 * server echoes them back as deleted, they are let through.
 */
public final class AyuState {

    private static final Set<String> deletePermitted = new HashSet<>();
    /** Ids the server reported deleted, until the open chat has marked them. */
    private static final Set<String> serverDeleted = new HashSet<>();

    private AyuState() {
    }

    private static String key(long dialogId, int messageId) {
        return dialogId + ":" + messageId;
    }

    public static synchronized void permitDeleteMessage(long dialogId, int messageId) {
        deletePermitted.add(key(dialogId, messageId));
    }

    public static synchronized boolean isDeletePermitted(long dialogId, int messageId) {
        return deletePermitted.contains(key(dialogId, messageId));
    }

    /** Server deletes of private chats arrive without the dialog: check by id alone. */
    public static synchronized boolean isDeletePermittedAnyDialog(int messageId) {
        final String suffix = ":" + messageId;
        for (String k : deletePermitted) {
            if (k.endsWith(suffix)) {
                return true;
            }
        }
        return false;
    }

    /** Records ids the server deleted; dialogId is 0 when the server gave none. */
    public static synchronized void markServerDeleted(long dialogId, java.util.List<Integer> ids) {
        if (ids == null) {
            return;
        }
        for (Integer id : ids) {
            serverDeleted.add(key(dialogId, id));
        }
    }

    /**
     * True, once, if the server deleted this message: the open chat then shows it
     * as deleted instead of removing it. Checks the dialog and the no-dialog key.
     */
    public static synchronized boolean consumeServerDeleted(long dialogId, int messageId) {
        final boolean inDialog = serverDeleted.remove(key(dialogId, messageId));
        final boolean anyDialog = serverDeleted.remove(key(0, messageId));
        return inDialog || anyDialog;
    }
}
