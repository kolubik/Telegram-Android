package com.radolyn.ayugram.messages;

import static com.radolyn.ayugram.messages.AyuPreloadPolicy.Kind.OTHER;
import static com.radolyn.ayugram.messages.AyuPreloadPolicy.Kind.PHOTO;
import static com.radolyn.ayugram.messages.AyuPreloadPolicy.Kind.ROUND;
import static com.radolyn.ayugram.messages.AyuPreloadPolicy.Kind.VIDEO;
import static com.radolyn.ayugram.messages.AyuPreloadPolicy.Kind.VOICE;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class AyuPreloadPolicyTest {

    private static final long MB = 1024L * 1024L;

    private static AyuPreloadPolicy.Settings settings() {
        return new AyuPreloadPolicy.Settings();
    }

    private static boolean should(AyuPreloadPolicy.Kind kind, long size, AyuPreloadPolicy.Settings s) {
        return AyuPreloadPolicy.shouldPreload(kind, size, false, true, true, s);
    }

    @Test
    public void fetchesIncomingMediaInAPrivateChat() {
        final AyuPreloadPolicy.Settings s = settings();
        assertTrue(should(PHOTO, 2 * MB, s));
        assertTrue(should(VIDEO, 8 * MB, s));
        assertTrue(should(ROUND, MB, s));
        assertTrue(should(VOICE, 300 * 1024, s));
    }

    @Test
    public void leavesOurOwnMessagesAndUnknownKinds() {
        final AyuPreloadPolicy.Settings s = settings();
        assertFalse(AyuPreloadPolicy.shouldPreload(PHOTO, MB, true, true, true, s));
        assertFalse(should(OTHER, MB, s));
        assertFalse(AyuPreloadPolicy.shouldPreload(null, MB, false, true, true, s));
    }

    @Test
    public void respectsTheMasterSwitchAndPerKindSwitches() {
        AyuPreloadPolicy.Settings s = settings();
        s.enabled = false;
        assertFalse(should(PHOTO, MB, s));

        s = settings();
        s.videos = false;
        assertFalse(should(VIDEO, MB, s));
        assertTrue(should(PHOTO, MB, s));
    }

    @Test
    public void honoursTheSizeCap() {
        final AyuPreloadPolicy.Settings s = settings();
        s.maxMb = 10;
        assertTrue(should(VIDEO, 10 * MB, s));
        assertFalse(should(VIDEO, 10 * MB + 1, s));
    }

    @Test
    public void anUnknownSizeIsOnlyFetchedForSmallKinds() {
        final AyuPreloadPolicy.Settings s = settings();
        assertTrue(should(VOICE, 0, s));
        assertTrue(should(ROUND, 0, s));
        assertFalse(should(VIDEO, 0, s));
        assertFalse(should(PHOTO, 0, s));
    }

    @Test
    public void skipsGroupsAndChannelsUntilTheUserAsksForThem() {
        final AyuPreloadPolicy.Settings s = settings();
        assertFalse(AyuPreloadPolicy.shouldPreload(VIDEO, MB, false, false, true, s));
        s.privateOnly = false;
        assertTrue(AyuPreloadPolicy.shouldPreload(VIDEO, MB, false, false, true, s));
    }

    @Test
    public void wifiOnlyStopsTheFetchOnMobileData() {
        final AyuPreloadPolicy.Settings s = settings();
        assertTrue(AyuPreloadPolicy.shouldPreload(PHOTO, MB, false, true, false, s));
        s.wifiOnly = true;
        assertFalse(AyuPreloadPolicy.shouldPreload(PHOTO, MB, false, true, false, s));
        assertTrue(AyuPreloadPolicy.shouldPreload(PHOTO, MB, false, true, true, s));
    }
}
