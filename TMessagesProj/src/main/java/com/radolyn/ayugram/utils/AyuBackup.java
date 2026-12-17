package com.radolyn.ayugram.utils;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;

import com.radolyn.ayugram.database.AyuStore;
import com.radolyn.ayugram.messages.AyuMessagesController;

import org.json.JSONObject;
import org.telegram.messenger.FileLog;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.zip.Deflater;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/**
 * The whole archive in one file and back: the database and every kept attachment, with a
 * manifest saying where the attachments lived, so a restore on another phone or after a
 * reinstall points the rows at the new folder. A restore replaces what is kept now.
 */
public final class AyuBackup {

    public static final int REQUEST_SAVE = 0x4179;
    public static final int REQUEST_OPEN = 0x417a;

    /** What a restore brought back. */
    public static final class Restored {
        public final int files;

        Restored(int files) {
            this.files = files;
        }
    }

    private AyuBackup() {
    }

    /** Asks the system where to save the backup: the device, a drive, a memory card. */
    public static Intent saveIntent() {
        final Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("application/zip");
        intent.putExtra(Intent.EXTRA_TITLE, "ayugram-archive-"
                + new SimpleDateFormat("yyyyMMdd", Locale.US).format(new Date()) + ".zip");
        return intent;
    }

    public static Intent openIntent() {
        final Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        // Zip files arrive with several types depending on where they come from.
        intent.setType("*/*");
        intent.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{
                "application/zip", "application/x-zip-compressed", "application/octet-stream"});
        return intent;
    }

    /** Writes the backup into {@code target}. Off the main thread: it copies every file. */
    public static int write(Context context, Uri target) throws IOException {
        final File attachments = AyuMessagesController.attachmentsPath();
        final File db = new File(context.getCacheDir(), "ayu_backup.db");
        int files = 0;
        try (OutputStream raw = context.getContentResolver().openOutputStream(target, "w")) {
            if (raw == null) {
                throw new IOException("cannot write " + target);
            }
            try (ZipOutputStream out = new ZipOutputStream(new BufferedOutputStream(raw))) {
                // Photos and videos are compressed already: the fastest level saves time, not space.
                out.setLevel(Deflater.BEST_SPEED);
                final JSONObject manifest = new JSONObject();
                manifest.put("format", AyuBackupPlan.FORMAT);
                manifest.put("created", System.currentTimeMillis() / 1000L);
                manifest.put("attachmentsRoot", attachments.getAbsolutePath());
                out.putNextEntry(new ZipEntry(AyuBackupPlan.MANIFEST));
                out.write(manifest.toString().getBytes(StandardCharsets.UTF_8));
                out.closeEntry();

                AyuStore.get().copyTo(db);
                AyuFiles.addToZip(out, db, AyuBackupPlan.DATABASE);

                final File[] list = attachments.listFiles();
                if (list != null) {
                    for (File file : list) {
                        if (file.isFile()) {
                            AyuFiles.addToZip(out, file, AyuBackupPlan.ATTACHMENTS + file.getName());
                            files++;
                        }
                    }
                }
            }
        } catch (org.json.JSONException e) {
            throw new IOException(e);
        } finally {
            db.delete();
        }
        return files;
    }

    /**
     * Replaces the archive with the one in {@code source}. Nothing is touched until the
     * manifest and the database have been read and checked; files go to a staging folder first.
     */
    public static Restored restore(Context context, Uri source) throws IOException {
        final File db = new File(context.getCacheDir(), "ayu_restore.db");
        final File staging = new File(context.getFilesDir(), "ayu_restore_staging");
        deleteTree(staging);
        staging.mkdirs();
        String oldRoot = null;
        boolean manifestSeen = false;
        boolean databaseSeen = false;
        int staged = 0;
        try {
            try (InputStream raw = context.getContentResolver().openInputStream(source)) {
                if (raw == null) {
                    throw new IOException("cannot read " + source);
                }
                try (ZipInputStream in = new ZipInputStream(new BufferedInputStream(raw))) {
                    ZipEntry entry;
                    while ((entry = in.getNextEntry()) != null) {
                        final String name = entry.getName();
                        if (AyuBackupPlan.MANIFEST.equals(name)) {
                            final JSONObject manifest = new JSONObject(readSmall(in, 64 * 1024));
                            if (manifest.optInt("format", -1) > AyuBackupPlan.FORMAT) {
                                throw new IOException("backup from a newer version");
                            }
                            oldRoot = manifest.optString("attachmentsRoot", null);
                            manifestSeen = true;
                        } else if (AyuBackupPlan.DATABASE.equals(name)) {
                            try (OutputStream out = new BufferedOutputStream(new FileOutputStream(db))) {
                                AyuFiles.copy(in, out);
                            }
                            if (!AyuStore.looksLikeStore(db)) {
                                throw new IOException("not an AyuGram archive");
                            }
                            databaseSeen = true;
                        } else {
                            final String file = AyuBackupPlan.attachmentName(name);
                            if (file == null) {
                                continue; // Unknown or unsafe entry: skipped, never written.
                            }
                            try (OutputStream out = new BufferedOutputStream(new FileOutputStream(new File(staging, file)))) {
                                AyuFiles.copy(in, out);
                            }
                            staged++;
                        }
                    }
                }
            } catch (org.json.JSONException e) {
                throw new IOException("broken manifest", e);
            }
            if (!manifestSeen || !databaseSeen) {
                throw new IOException("not an AyuGram archive");
            }

            // Checked: now replace. Kept files of the current archive that the backup lacks
            // become orphans, which the sweep removes.
            AyuStore.replaceWith(db);
            final File attachments = AyuMessagesController.attachmentsPath();
            final File[] files = staging.listFiles();
            if (files != null) {
                for (File file : files) {
                    final File target = new File(attachments, file.getName());
                    if (target.exists()) {
                        target.delete();
                    }
                    if (!file.renameTo(target)) {
                        try (InputStream in = new BufferedInputStream(new java.io.FileInputStream(file));
                             OutputStream out = new BufferedOutputStream(new FileOutputStream(target))) {
                            AyuFiles.copy(in, out);
                        }
                    }
                }
            }
            AyuStore.get().rebaseMediaPaths(oldRoot, attachments.getAbsolutePath());
            AyuStorage.sweepLater();
            return new Restored(staged);
        } finally {
            db.delete();
            deleteTree(staging);
        }
    }

    private static String readSmall(InputStream in, int max) throws IOException {
        final ByteArrayOutputStream out = new ByteArrayOutputStream();
        final byte[] buffer = new byte[4096];
        int n;
        while ((n = in.read(buffer)) > 0) {
            out.write(buffer, 0, n);
            if (out.size() > max) {
                throw new IOException("manifest too large");
            }
        }
        return out.toString("UTF-8");
    }

    private static void deleteTree(File dir) {
        final File[] files = dir.listFiles();
        if (files != null) {
            for (File file : files) {
                if (file.isDirectory()) {
                    deleteTree(file);
                } else if (!file.delete()) {
                    FileLog.e("AyuGram: could not remove " + file);
                }
            }
        }
        dir.delete();
    }
}
