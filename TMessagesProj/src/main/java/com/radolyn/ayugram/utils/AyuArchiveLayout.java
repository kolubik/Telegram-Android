package com.radolyn.ayugram.utils;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.TimeZone;

/**
 * How the archive of one chat is laid out as a conversation: whose side each kept message goes
 * on, where the day headers fall, and which bubbles carry the author's name.
 *
 * Pure logic, no Android or Telegram classes, so it is tested on the JVM.
 */
public final class AyuArchiveLayout {

    /** The out bit of a Telegram message's flags: the account sent it. */
    public static final int FLAG_OUT = 2;

    /** Which side of the conversation to show. */
    public enum Filter {
        ALL,
        MINE,
        THEIRS
    }

    /** One kept message, as far as the layout cares. */
    public static final class Entry {
        public final long fromId;
        public final boolean out;
        public final int date;
        /**
         * Bubbles of one group belong together, such as the versions of one edited message:
         * a new group always shows its author. 0 puts every entry in a group of its own kind,
         * runs then form by author alone.
         */
        public final long group;

        public Entry(long fromId, boolean out, int date) {
            this(fromId, out, date, 0);
        }

        public Entry(long fromId, boolean out, int date, long group) {
            this.fromId = fromId;
            this.out = out;
            this.date = date;
            this.group = group;
        }
    }

    /** A line of the conversation: a day header or a message bubble. */
    public static final class Row {
        public static final int DAY = 0;
        public static final int MESSAGE = 1;

        public final int type;
        /** For a bubble, the message's index in the input list; -1 for a day header. */
        public final int index;
        /** For a day header, a date of that day in unix seconds; the message's date otherwise. */
        public final int date;
        /** The bubble opens a run of messages by one author, so it shows who wrote it. */
        public final boolean showAuthor;

        Row(int type, int index, int date, boolean showAuthor) {
            this.type = type;
            this.index = index;
            this.date = date;
            this.showAuthor = showAuthor;
        }
    }

    private AyuArchiveLayout() {
    }

    /** Whether the account sent the message: its out bit, or the account as the author. */
    public static boolean isOutgoing(int flags, long fromId, long selfId) {
        return (flags & FLAG_OUT) != 0 || (selfId != 0 && fromId == selfId);
    }

    public static boolean passes(Filter filter, boolean out) {
        if (filter == Filter.MINE) return out;
        if (filter == Filter.THEIRS) return !out;
        return true;
    }

    /**
     * The author line under the name: the display name and @username, and the signature of a
     * signed channel post. Empty parts are left out; null when nothing is known.
     */
    public static String authorLine(String name, String username, String signature) {
        StringBuilder line = new StringBuilder();
        if (!isEmpty(name)) line.append(name.trim());
        if (!isEmpty(username)) {
            if (line.length() > 0) line.append(" · ");
            line.append('@').append(username.trim());
        }
        if (!isEmpty(signature)) {
            if (line.length() > 0) line.append(" · ");
            line.append(signature.trim());
        }
        return line.length() == 0 ? null : line.toString();
    }

    /**
     * Rows for messages already in time order, oldest first: a header before each new day, and
     * the author on the first bubble of each run by one author within a day.
     */
    public static List<Row> layout(List<Entry> entries, TimeZone zone) {
        List<Row> rows = new ArrayList<>(entries.size() + 8);
        Calendar calendar = Calendar.getInstance(zone);
        int previousDay = Integer.MIN_VALUE;
        long previousAuthor = 0;
        long previousGroup = 0;
        boolean previousOut = false;
        boolean hasPrevious = false;
        for (int i = 0; i < entries.size(); i++) {
            Entry entry = entries.get(i);
            int day = dayKey(calendar, entry.date);
            boolean newDay = day != previousDay;
            if (newDay) {
                rows.add(new Row(Row.DAY, -1, entry.date, false));
                previousDay = day;
            }
            boolean sameAuthor = hasPrevious
                    && entry.out == previousOut
                    && (entry.out || entry.fromId == previousAuthor)
                    && entry.group == previousGroup;
            rows.add(new Row(Row.MESSAGE, i, entry.date, newDay || !sameAuthor));
            previousAuthor = entry.fromId;
            previousGroup = entry.group;
            previousOut = entry.out;
            hasPrevious = true;
        }
        return rows;
    }

    private static int dayKey(Calendar calendar, int unixSeconds) {
        calendar.setTimeInMillis(unixSeconds * 1000L);
        return calendar.get(Calendar.YEAR) * 1000 + calendar.get(Calendar.DAY_OF_YEAR);
    }

    private static boolean isEmpty(String value) {
        return value == null || value.trim().isEmpty();
    }
}
