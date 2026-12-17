package com.radolyn.ayugram.utils;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

public class AyuHtmlExportTest {

    @Test
    public void escapesMarkupInEveryField() {
        List<AyuHtmlExport.Entry> entries = new ArrayList<>();
        entries.add(AyuHtmlExport.Entry.day("<b>Today</b>"));
        entries.add(AyuHtmlExport.Entry.bubble(false, "Eve <script>", "Forwarded from \"x\"",
                "1 < 2 & 3 > 2 <img src=x onerror=alert(1)>", null, false, null, "12:00", false));
        String html = AyuHtmlExport.build("Chat & co", null, entries);

        assertFalse(html.contains("<script>"));
        assertFalse(html.contains("<img src=x"));
        assertFalse(html.contains("<b>Today"));
        assertTrue(html.contains("Eve &lt;script&gt;"));
        assertTrue(html.contains("1 &lt; 2 &amp; 3 &gt; 2"));
        assertTrue(html.contains("<title>Chat &amp; co</title>"));
        assertTrue(html.contains("Forwarded from &quot;x&quot;"));
    }

    @Test
    public void placesBubblesOnTheirSidesAndLinksMedia() {
        List<AyuHtmlExport.Entry> entries = new ArrayList<>();
        entries.add(AyuHtmlExport.Entry.bubble(true, null, null, "mine", "a b.jpg", true, "Photo", "10:00", false));
        entries.add(AyuHtmlExport.Entry.bubble(false, "Anna", null, "", "v.ogg", false, "Voice message", null, true));
        String html = AyuHtmlExport.build("Anna", "deleted: 2", entries);

        assertTrue(html.contains("<div class=\"row out\">"));
        assertTrue(html.contains("<img src=\"media/a%20b.jpg\""));
        assertTrue(html.contains("<a href=\"media/v.ogg\">▶ Voice message</a>"));
        assertTrue(html.contains("class=\"b faded\""));
        assertTrue(html.contains("<p>deleted: 2</p>"));
    }

    @Test
    public void fileNamesLoseCharactersFileSystemsReject() {
        assertEquals("a_b_c", AyuHtmlExport.safeFileName("a/b:c"));
        assertEquals("chat", AyuHtmlExport.safeFileName("  "));
        StringBuilder longName = new StringBuilder();
        for (int i = 0; i < 100; i++) {
            longName.append('x');
        }
        assertEquals(60, AyuHtmlExport.safeFileName(longName.toString()).length());
    }
}
