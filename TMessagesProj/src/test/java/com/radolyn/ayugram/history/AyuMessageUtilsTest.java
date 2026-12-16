package com.radolyn.ayugram.history;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;
import org.telegram.tgnet.TLRPC;

import java.util.ArrayList;

/** The serialized columns must round-trip through the TL classes. */
public class AyuMessageUtilsTest {

    @Test
    public void entitiesRoundTrip() {
        final ArrayList<TLRPC.MessageEntity> entities = new ArrayList<>();
        final TLRPC.TL_messageEntityBold bold = new TLRPC.TL_messageEntityBold();
        bold.offset = 2;
        bold.length = 5;
        entities.add(bold);
        final TLRPC.TL_messageEntityTextUrl link = new TLRPC.TL_messageEntityTextUrl();
        link.offset = 8;
        link.length = 4;
        link.url = "https://example.org";
        entities.add(link);

        final byte[] bytes = AyuMessageUtils.serializeVector(entities);
        final ArrayList<TLRPC.MessageEntity> back = AyuMessageUtils.deserializeVector(bytes,
                (data, constructor) -> TLRPC.MessageEntity.TLdeserialize(data, constructor, false));

        assertEquals(2, back.size());
        assertTrue(back.get(0) instanceof TLRPC.TL_messageEntityBold);
        assertEquals(2, back.get(0).offset);
        assertEquals(5, back.get(0).length);
        assertTrue(back.get(1) instanceof TLRPC.TL_messageEntityTextUrl);
        assertEquals("https://example.org", back.get(1).url);
    }

    @Test
    public void documentRoundTrips() {
        final TLRPC.TL_document doc = new TLRPC.TL_document();
        doc.id = 123456789L;
        doc.access_hash = 42L;
        doc.file_reference = new byte[]{1, 2, 3};
        doc.date = 1_700_000_000;
        doc.mime_type = "video/mp4";
        doc.size = 2048;
        doc.dc_id = 2;
        final TLRPC.TL_documentAttributeVideo video = new TLRPC.TL_documentAttributeVideo();
        video.duration = 12;
        video.w = 640;
        video.h = 360;
        doc.attributes.add(video);

        final TLRPC.Document back = AyuMessageUtils.deserialize(AyuMessageUtils.serialize(doc),
                (data, constructor) -> TLRPC.Document.TLdeserialize(data, constructor, false));

        assertEquals(123456789L, back.id);
        assertEquals("video/mp4", back.mime_type);
        assertEquals(1, back.attributes.size());
        assertEquals(640, back.attributes.get(0).w);
    }

    @Test
    public void emptyInputsStayEmpty() {
        assertNull(AyuMessageUtils.serializeVector(new ArrayList<TLRPC.MessageEntity>()));
        assertNull(AyuMessageUtils.serialize(null));
        assertEquals(0, AyuMessageUtils.deserializeVector(null,
                (data, constructor) -> TLRPC.MessageEntity.TLdeserialize(data, constructor, false)).size());
        assertNull(AyuMessageUtils.deserialize(new byte[]{1},
                (data, constructor) -> TLRPC.Document.TLdeserialize(data, constructor, false)));
    }
}
