package com.radolyn.ayugram.utils;

import com.radolyn.ayugram.AyuConfig;
import com.radolyn.ayugram.database.AyuStore;
import com.radolyn.ayugram.messages.AyuMessagesController;

import org.telegram.messenger.FileLog;
import org.telegram.messenger.Utilities;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * The attachments folder: how big it is, and keeping it inside its limit.
 *
 * Kept files are the one thing in this app that cannot be downloaded again, so
 * nothing here deletes anything the user did not ask for, beyond the limit they
 * set: over the limit the oldest files go, and files no kept message points at
 * any more go with them.
 */
public final class AyuStorage {

    private static volatile long lastSweep;

    private AyuStorage() {
    }

    public static long usedBytes() {
        return AyuStoragePlan.totalBytes(list());
    }

    public static String usedReadable() {
        return AyuStoragePlan.formatSize(usedBytes());
    }

    /** Every file in the attachments folder, with its size and age. */
    private static List<AyuStoragePlan.Entry> list() {
        final List<AyuStoragePlan.Entry> out = new ArrayList<>();
        try {
            final File[] files = AyuMessagesController.attachmentsPath().listFiles();
            if (files == null) {
                return out;
            }
            for (File file : files) {
                if (file != null && file.isFile()) {
                    out.add(new AyuStoragePlan.Entry(file.getAbsolutePath(), file.length(), file.lastModified()));
                }
            }
        } catch (Exception e) {
            FileLog.e("AyuGram: listing kept files", e);
        }
        return out;
    }

    /** Runs the sweep in the background, at most once a minute. */
    public static void sweepLater() {
        final long now = System.currentTimeMillis();
        if (now - lastSweep < 60_000L) {
            return;
        }
        lastSweep = now;
        Utilities.globalQueue.postRunnable(AyuStorage::sweep);
    }

    /** @return how many bytes were freed. */
    public static long sweep() {
        try {
            AyuConfig.load();
            // Rows past the keeping period go first; their files are then orphans below.
            final int cutoff = AyuStoragePlan.retentionCutoff(
                    (int) (System.currentTimeMillis() / 1000L), AyuConfig.retentionDays);
            if (cutoff > 0) {
                AyuStore.get().deleteOlderThan(cutoff);
            }
            final List<AyuStoragePlan.Entry> files = list();
            if (files.isEmpty()) {
                return 0;
            }
            final List<String> referenced = AyuStore.get().mediaPaths();
            final List<AyuStoragePlan.Entry> doomed = new ArrayList<>(AyuStoragePlan.orphans(files, referenced));
            if (AyuConfig.savedLimitGb > 0) {
                final List<AyuStoragePlan.Entry> left = new ArrayList<>(files);
                left.removeAll(doomed);
                doomed.addAll(AyuStoragePlan.filesToRemove(left, AyuConfig.savedLimitGb * 1024L * 1024L * 1024L));
            }
            return remove(doomed);
        } catch (Exception e) {
            FileLog.e("AyuGram: sweep", e);
            return 0;
        }
    }

    private static long remove(List<AyuStoragePlan.Entry> doomed) {
        long freed = 0;
        final List<String> paths = new ArrayList<>();
        for (AyuStoragePlan.Entry entry : doomed) {
            try {
                final File file = new File(entry.path);
                if (file.delete()) {
                    freed += entry.sizeBytes;
                    paths.add(entry.path);
                }
            } catch (Exception e) {
                FileLog.e("AyuGram: could not remove a kept file", e);
            }
        }
        // The rows stay, so the message is still shown with its text; only the
        // file is gone, and the cell falls back to its thumbnail.
        AyuStore.get().forgetFiles(paths);
        return freed;
    }

    /** Everything: the kept messages and their files. Only from an explicit tap. */
    public static void clearEverything() {
        try {
            AyuStore.get().deleteEverything();
            final File[] files = AyuMessagesController.attachmentsPath().listFiles();
            if (files != null) {
                for (File file : files) {
                    if (file != null && file.isFile()) {
                        file.delete();
                    }
                }
            }
        } catch (Exception e) {
            FileLog.e("AyuGram: clear", e);
        }
    }

    /** The files a chat's kept messages pointed at, once the rows are gone. */
    public static void removeFiles(List<String> paths) {
        if (paths == null) {
            return;
        }
        final String folder = AyuMessagesController.attachmentsPath().getAbsolutePath();
        for (String path : paths) {
            try {
                // Only the app's own copies: a path still inside Telegram's cache
                // belongs to Telegram, which cleans it itself.
                if (path != null && path.startsWith(folder)) {
                    new File(path).delete();
                }
            } catch (Exception e) {
                FileLog.e("AyuGram: could not remove a kept file", e);
            }
        }
    }
}
