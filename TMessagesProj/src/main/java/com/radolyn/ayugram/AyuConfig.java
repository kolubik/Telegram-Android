package com.radolyn.ayugram;

import android.content.SharedPreferences;

import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.MessagesController;
import org.telegram.tgnet.TLRPC;

/**
 * AyuGram's switches: what to keep, and what the ghost mode stops sending.
 * Read from the main thread and the storage queue, so the fields are volatile.
 */
public final class AyuConfig {

    private static final String PREFS = "ayuconfig";

    // Keeping messages.
    public static volatile boolean saveDeletedMessages;
    public static volatile boolean saveMessagesHistory;
    public static volatile boolean saveMedia;
    public static volatile boolean saveReactions;
    public static volatile boolean saveForBots;

    // Ghost mode: each is what Telegram normally sends; ghost mode turns all three off.
    public static volatile boolean sendReadPackets;
    public static volatile boolean sendOnlinePackets;
    public static volatile boolean sendUploadProgress;

    private static boolean loaded;

    private AyuConfig() {
    }

    private static SharedPreferences prefs() {
        return ApplicationLoader.applicationContext.getSharedPreferences(PREFS, 0);
    }

    public static synchronized void load() {
        if (loaded) {
            return;
        }
        final SharedPreferences p = prefs();
        saveDeletedMessages = p.getBoolean("saveDeletedMessages", true);
        saveMessagesHistory = p.getBoolean("saveMessagesHistory", true);
        saveMedia = p.getBoolean("saveMedia", true);
        saveReactions = p.getBoolean("saveReactions", true);
        saveForBots = p.getBoolean("saveForBots", false);
        sendReadPackets = p.getBoolean("sendReadPackets", true);
        sendOnlinePackets = p.getBoolean("sendOnlinePackets", true);
        sendUploadProgress = p.getBoolean("sendUploadProgress", true);
        loaded = true;
    }

    public static void set(String key, boolean value) {
        load();
        prefs().edit().putBoolean(key, value).apply();
        switch (key) {
            case "saveDeletedMessages": saveDeletedMessages = value; break;
            case "saveMessagesHistory": saveMessagesHistory = value; break;
            case "saveMedia": saveMedia = value; break;
            case "saveReactions": saveReactions = value; break;
            case "saveForBots": saveForBots = value; break;
            case "sendReadPackets": sendReadPackets = value; break;
            case "sendOnlinePackets": sendOnlinePackets = value; break;
            case "sendUploadProgress": sendUploadProgress = value; break;
            default: throw new IllegalArgumentException(key);
        }
    }

    /** The current value, defaults included (an unset key is not "off"). */
    public static boolean get(String key) {
        load();
        switch (key) {
            case "saveDeletedMessages": return saveDeletedMessages;
            case "saveMessagesHistory": return saveMessagesHistory;
            case "saveMedia": return saveMedia;
            case "saveReactions": return saveReactions;
            case "saveForBots": return saveForBots;
            case "sendReadPackets": return sendReadPackets;
            case "sendOnlinePackets": return sendOnlinePackets;
            case "sendUploadProgress": return sendUploadProgress;
            default: throw new IllegalArgumentException(key);
        }
    }

    // Diagnostics shown in AyuGram settings: where in the chain deleted messages stop.
    public static void countDeletesSeen(int n) { bump("diagDeletesSeen", n); }
    public static void countDeletesFound(int n) { bump("diagDeletesFound", n); }

    private static synchronized void bump(String key, int n) {
        if (n <= 0) {
            return;
        }
        final SharedPreferences p = prefs();
        p.edit().putInt(key, p.getInt(key, 0) + n).apply();
    }

    public static int diag(String key) {
        return prefs().getInt(key, 0);
    }

    public static boolean isGhostModeActive() {
        load();
        return !sendReadPackets && !sendOnlinePackets && !sendUploadProgress;
    }

    public static void setGhostMode(boolean on) {
        set("sendReadPackets", !on);
        set("sendOnlinePackets", !on);
        set("sendUploadProgress", !on);
    }

    public static boolean saveDeletedMessageFor(int accountId, long dialogId) {
        load();
        return saveDeletedMessages && notABot(accountId, dialogId);
    }

    public static boolean saveEditedMessageFor(int accountId, long dialogId) {
        load();
        return saveMessagesHistory && notABot(accountId, dialogId);
    }

    private static boolean notABot(int accountId, long dialogId) {
        if (saveForBots || dialogId <= 0) {
            return true;
        }
        final TLRPC.User user = MessagesController.getInstance(accountId).getUser(dialogId);
        return user == null || !user.bot;
    }
}
