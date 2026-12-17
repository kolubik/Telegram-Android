package com.radolyn.ayugram.utils;

/**
 * When AyuGram tells about a deleted or edited message, and how the text is cut for a
 * notification line. Pure logic, tested on the JVM.
 */
public final class AyuNotifyPolicy {

    /** Lines one chat's notification keeps, newest last. */
    public static final int MAX_LINES = 6;
    /** Characters of a message shown in one line. */
    public static final int PREVIEW_CHARS = 80;
    /** Events further apart than this start a fresh notification for the chat. */
    public static final long BURST_MS = 10 * 60 * 1000L;

    private AyuNotifyPolicy() {
    }

    /**
     * @param enabled    the switch for this kind of event (deleted or edited)
     * @param muted      the chat is muted for AyuGram notifications
     * @param privateOnly notify only for private chats
     * @param userDialog the chat is a private chat with a user
     * @param bot        that user is a bot
     * @param own        the account wrote the message, so it deleted or edited it itself
     */
    public static boolean shouldNotify(boolean enabled, boolean muted, boolean privateOnly,
                                       boolean userDialog, boolean bot, boolean own) {
        if (!enabled || muted || own || bot) {
            return false;
        }
        return !privateOnly || userDialog;
    }

    /** One line of text: whitespace collapsed, cut with an ellipsis past {@code max} chars. */
    public static String preview(String text, int max) {
        if (text == null) {
            return "";
        }
        final String flat = text.replaceAll("\\s+", " ").trim();
        if (flat.length() <= max) {
            return flat;
        }
        return flat.substring(0, Math.max(0, max - 1)).trim() + "…";
    }
}
