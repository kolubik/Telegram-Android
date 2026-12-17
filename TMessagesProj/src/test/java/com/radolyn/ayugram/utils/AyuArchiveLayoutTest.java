package com.radolyn.ayugram.utils;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.TimeZone;

public class AyuArchiveLayoutTest {

    private static final TimeZone UTC = TimeZone.getTimeZone("UTC");
    /** 2026-12-17 10:00 UTC. */
    private static final int DAY1 = 1_797_501_600;
    private static final int HOUR = 3600;
    private static final int DAY = 24 * HOUR;

    private static AyuArchiveLayout.Entry mine(int date) {
        return new AyuArchiveLayout.Entry(1, true, date);
    }

    private static AyuArchiveLayout.Entry from(long id, int date) {
        return new AyuArchiveLayout.Entry(id, false, date);
    }

    @Test
    public void outgoingByFlagOrByAuthor() {
        assertTrue(AyuArchiveLayout.isOutgoing(AyuArchiveLayout.FLAG_OUT, 5, 1));
        assertTrue(AyuArchiveLayout.isOutgoing(0, 1, 1));
        assertFalse(AyuArchiveLayout.isOutgoing(0, 5, 1));
        assertFalse("unknown account never matches", AyuArchiveLayout.isOutgoing(0, 0, 0));
    }

    @Test
    public void filterKeepsOneSide() {
        assertTrue(AyuArchiveLayout.passes(AyuArchiveLayout.Filter.ALL, true));
        assertTrue(AyuArchiveLayout.passes(AyuArchiveLayout.Filter.ALL, false));
        assertTrue(AyuArchiveLayout.passes(AyuArchiveLayout.Filter.MINE, true));
        assertFalse(AyuArchiveLayout.passes(AyuArchiveLayout.Filter.MINE, false));
        assertTrue(AyuArchiveLayout.passes(AyuArchiveLayout.Filter.THEIRS, false));
        assertFalse(AyuArchiveLayout.passes(AyuArchiveLayout.Filter.THEIRS, true));
    }

    @Test
    public void authorLineJoinsWhatIsKnown() {
        assertEquals("Anna · @anna", AyuArchiveLayout.authorLine("Anna", "anna", null));
        assertEquals("News · Ivan", AyuArchiveLayout.authorLine("News", null, "Ivan"));
        assertEquals("@anna", AyuArchiveLayout.authorLine(null, "anna", " "));
        assertEquals("Anna", AyuArchiveLayout.authorLine(" Anna ", "", null));
        assertNull(AyuArchiveLayout.authorLine(null, null, null));
    }

    @Test
    public void dayHeadersAndAuthorRuns() {
        List<AyuArchiveLayout.Entry> entries = new ArrayList<>();
        entries.add(from(7, DAY1));              // 0: new day, them
        entries.add(from(7, DAY1 + 60));         // 1: same author, no name
        entries.add(mine(DAY1 + 120));           // 2: me
        entries.add(mine(DAY1 + 180));           // 3: still me
        entries.add(from(8, DAY1 + 240));        // 4: another member of a group
        entries.add(from(8, DAY1 + DAY));        // 5: next day, same author, name again

        List<AyuArchiveLayout.Row> rows = AyuArchiveLayout.layout(entries, UTC);

        assertEquals(8, rows.size());
        assertEquals(AyuArchiveLayout.Row.DAY, rows.get(0).type);
        assertMessage(rows.get(1), 0, true);
        assertMessage(rows.get(2), 1, false);
        assertMessage(rows.get(3), 2, true);
        assertMessage(rows.get(4), 3, false);
        assertMessage(rows.get(5), 4, true);
        assertEquals(AyuArchiveLayout.Row.DAY, rows.get(6).type);
        assertEquals(DAY1 + DAY, rows.get(6).date);
        assertMessage(rows.get(7), 5, true);
    }

    @Test
    public void eachGroupOpensWithItsAuthor() {
        List<AyuArchiveLayout.Entry> entries = new ArrayList<>();
        entries.add(new AyuArchiveLayout.Entry(7, false, DAY1, 100));      // message 100, v1
        entries.add(new AyuArchiveLayout.Entry(7, false, DAY1, 100));      // message 100, v2
        entries.add(new AyuArchiveLayout.Entry(7, false, DAY1 + 60, 101)); // same author, next message
        List<AyuArchiveLayout.Row> rows = AyuArchiveLayout.layout(entries, UTC);
        assertEquals(4, rows.size());
        assertMessage(rows.get(1), 0, true);
        assertMessage(rows.get(2), 1, false);
        assertMessage(rows.get(3), 2, true);
    }

    @Test
    public void emptyArchiveHasNoRows() {
        assertTrue(AyuArchiveLayout.layout(new ArrayList<>(), UTC).isEmpty());
    }

    private static void assertMessage(AyuArchiveLayout.Row row, int index, boolean showAuthor) {
        assertEquals(AyuArchiveLayout.Row.MESSAGE, row.type);
        assertEquals(index, row.index);
        assertEquals("author shown on row for message " + index, showAuthor, row.showAuthor);
    }
}
