package com.radolyn.ayugram.utils;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class AyuNotifyPolicyTest {

    @Test
    public void notifiesForSomeoneElsesMessageInAPrivateChat() {
        assertTrue(AyuNotifyPolicy.shouldNotify(true, false, true, true, false, false));
    }

    @Test
    public void staysQuietWhenOffMutedOwnOrBot() {
        assertFalse("switch off", AyuNotifyPolicy.shouldNotify(false, false, true, true, false, false));
        assertFalse("chat muted", AyuNotifyPolicy.shouldNotify(true, true, true, true, false, false));
        assertFalse("own message", AyuNotifyPolicy.shouldNotify(true, false, true, true, false, true));
        assertFalse("bot", AyuNotifyPolicy.shouldNotify(true, false, false, true, true, false));
    }

    @Test
    public void groupsOnlyWhenNotLimitedToPrivateChats() {
        assertFalse(AyuNotifyPolicy.shouldNotify(true, false, true, false, false, false));
        assertTrue(AyuNotifyPolicy.shouldNotify(true, false, false, false, false, false));
    }

    @Test
    public void previewFlattensAndCuts() {
        assertEquals("a b c", AyuNotifyPolicy.preview("  a\n b\t\tc ", 80));
        assertEquals("", AyuNotifyPolicy.preview(null, 80));
        assertEquals("abcd…", AyuNotifyPolicy.preview("abcdefghij", 5));
        assertEquals("abcde", AyuNotifyPolicy.preview("abcde", 5));
    }
}
