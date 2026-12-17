package com.radolyn.ayugram.utils;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

public class AyuBackupPlanTest {

    @Test
    public void acceptsPlainAttachmentNames() {
        assertEquals("777_12_photo.jpg", AyuBackupPlan.attachmentName("attachments/777_12_photo.jpg"));
    }

    @Test
    public void rejectsNamesThatCouldEscapeTheFolder() {
        assertNull(AyuBackupPlan.attachmentName("attachments/../../shared_prefs/x.xml"));
        assertNull(AyuBackupPlan.attachmentName("attachments/sub/x.jpg"));
        assertNull(AyuBackupPlan.attachmentName("attachments/.."));
        assertNull(AyuBackupPlan.attachmentName("attachments/"));
        assertNull(AyuBackupPlan.attachmentName("attachments\\..\\x"));
        assertNull(AyuBackupPlan.attachmentName("other/x.jpg"));
        assertNull(AyuBackupPlan.attachmentName(null));
    }

    @Test
    public void rebasesKeptPathsOnly() {
        String old = "/storage/emulated/0/Android/data/a/files/SavedAttachments";
        String now = "/storage/emulated/10/Android/data/a/files/SavedAttachments/";
        assertEquals(now + "1_2_x.jpg", AyuBackupPlan.rebase(old + "/1_2_x.jpg", old, now));
        assertEquals("/data/cache/x.jpg", AyuBackupPlan.rebase("/data/cache/x.jpg", old, now));
        assertEquals("a folder merely starting with the root is not inside it",
                old + "Other/x.jpg", AyuBackupPlan.rebase(old + "Other/x.jpg", old, now));
        assertNull(AyuBackupPlan.rebase(null, old, now));
    }
}
