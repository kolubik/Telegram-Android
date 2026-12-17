package com.radolyn.ayugram.utils;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Decides which kept files to let go of when the folder outgrows its limit.
 *
 * The rule is the obvious one — the oldest go first — but it is written as a
 * pure function so it can be tested: getting this wrong deletes the user's own
 * saved media, which cannot be downloaded again.
 */
public final class AyuStoragePlan {

    private AyuStoragePlan() {
    }

    /** One file in the attachments folder. */
    public static final class Entry {
        public final String path;
        public final long sizeBytes;
        public final long modifiedMs;

        public Entry(String path, long sizeBytes, long modifiedMs) {
            this.path = path;
            this.sizeBytes = sizeBytes;
            this.modifiedMs = modifiedMs;
        }
    }

    public static long totalBytes(List<Entry> files) {
        long total = 0;
        if (files != null) {
            for (Entry e : files) {
                if (e != null) {
                    total += Math.max(0, e.sizeBytes);
                }
            }
        }
        return total;
    }

    /**
     * The files to remove so that the rest fits in {@code limitBytes}, oldest
     * first. A limit of 0 or less means no limit and removes nothing.
     */
    public static List<Entry> filesToRemove(List<Entry> files, long limitBytes) {
        final List<Entry> doomed = new ArrayList<>();
        if (files == null || files.isEmpty() || limitBytes <= 0) {
            return doomed;
        }
        long total = totalBytes(files);
        if (total <= limitBytes) {
            return doomed;
        }
        final List<Entry> byAge = new ArrayList<>(files);
        // Oldest first; the path breaks ties so the result does not depend on
        // the order the file system happened to list them in.
        Collections.sort(byAge, (a, b) -> {
            final int byTime = Long.compare(a.modifiedMs, b.modifiedMs);
            return byTime != 0 ? byTime : String.valueOf(a.path).compareTo(String.valueOf(b.path));
        });
        for (Entry e : byAge) {
            if (total <= limitBytes) {
                break;
            }
            doomed.add(e);
            total -= Math.max(0, e.sizeBytes);
        }
        return doomed;
    }

    /** Files in the folder that no kept message points at any more. */
    public static List<Entry> orphans(List<Entry> files, List<String> referenced) {
        final List<Entry> out = new ArrayList<>();
        if (files == null) {
            return out;
        }
        final java.util.HashSet<String> keep = new java.util.HashSet<>();
        if (referenced != null) {
            for (String path : referenced) {
                if (path != null) {
                    keep.add(path);
                }
            }
        }
        for (Entry e : files) {
            if (e != null && !keep.contains(e.path)) {
                out.add(e);
            }
        }
        return out;
    }

    /** "1.4 GB", "730 MB": a size a person can read, without pulling in Android. */
    public static String formatSize(long bytes) {
        if (bytes < 1024) {
            return bytes + " B";
        }
        final String[] units = {"KB", "MB", "GB", "TB"};
        double value = bytes / 1024.0;
        int unit = 0;
        while (value >= 1024 && unit < units.length - 1) {
            value /= 1024;
            unit++;
        }
        return (value < 10 ? String.format(java.util.Locale.US, "%.1f", value)
                : String.valueOf(Math.round(value))) + " " + units[unit];
    }

    /**
     * The time before which kept rows are forgotten, in unix seconds, for a keeping period of
     * {@code days}; 0 when they are kept forever.
     */
    public static int retentionCutoff(int nowSeconds, int days) {
        if (days <= 0) {
            return 0;
        }
        return (int) Math.max(1L, nowSeconds - days * 86_400L);
    }
}
