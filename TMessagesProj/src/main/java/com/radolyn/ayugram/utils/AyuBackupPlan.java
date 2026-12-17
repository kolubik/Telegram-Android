package com.radolyn.ayugram.utils;

/**
 * The rules of AyuGram's backup file, apart from any I/O: its entry names, which names are
 * accepted back, and how kept file paths move to the folder of the phone restoring it.
 * Pure, tested on the JVM.
 */
public final class AyuBackupPlan {

    public static final int FORMAT = 1;
    public static final String MANIFEST = "manifest.json";
    public static final String DATABASE = "ayu_messages.db";
    public static final String ATTACHMENTS = "attachments/";

    private AyuBackupPlan() {
    }

    /**
     * The file name an attachments entry may be written to, or null for anything else.
     * A name with a separator or a dot-dot could write outside the folder ("zip slip").
     */
    public static String attachmentName(String entryName) {
        if (entryName == null || !entryName.startsWith(ATTACHMENTS)) {
            return null;
        }
        final String name = entryName.substring(ATTACHMENTS.length());
        if (name.isEmpty() || name.contains("/") || name.contains("\\")
                || name.equals(".") || name.equals("..") || name.contains("\0")) {
            return null;
        }
        return name;
    }

    /**
     * A kept path under {@code oldRoot} moved under {@code newRoot}; any other path, such as a
     * file in Telegram's cache, stays as it was.
     */
    public static String rebase(String path, String oldRoot, String newRoot) {
        if (path == null || oldRoot == null || newRoot == null || oldRoot.isEmpty()) {
            return path;
        }
        final String from = withSlash(oldRoot);
        if (!path.startsWith(from)) {
            return path;
        }
        return withSlash(newRoot) + path.substring(from.length());
    }

    private static String withSlash(String root) {
        return root.endsWith("/") ? root : root + "/";
    }
}
