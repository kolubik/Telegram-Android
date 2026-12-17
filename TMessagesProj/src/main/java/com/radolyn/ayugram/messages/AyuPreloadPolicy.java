package com.radolyn.ayugram.messages;

import com.radolyn.ayugram.AyuConfig;

/**
 * Decides whether an incoming file is fetched before anyone asks for it.
 *
 * This matters for kept messages: when a message is deleted its file reference
 * dies with it, so a file that was never downloaded can never be downloaded
 * again. Keeping a deleted photo or voice message therefore only works when the
 * file was already on disk. Telegram's own auto-download rules are about saving
 * traffic, not about keeping things, so this makes its own decision.
 *
 * Pure Java, so the rules are unit-tested; {@link AyuMediaPreloader} does the
 * Android part.
 */
public final class AyuPreloadPolicy {

    private AyuPreloadPolicy() {
    }

    public enum Kind {
        PHOTO, VIDEO, ROUND, VOICE, OTHER
    }

    /** A snapshot of the switches, so the rules can be tested without Android. */
    public static final class Settings {
        public boolean enabled = true;
        public boolean photos = true;
        public boolean videos = true;
        public boolean rounds = true;
        public boolean voices = true;
        public boolean privateOnly = true;
        public boolean wifiOnly;
        public int maxMb = 30;
    }

    public static Settings current() {
        AyuConfig.load();
        final Settings s = new Settings();
        s.enabled = AyuConfig.preloadMedia;
        s.photos = AyuConfig.preloadPhotos;
        s.videos = AyuConfig.preloadVideos;
        s.rounds = AyuConfig.preloadRounds;
        s.voices = AyuConfig.preloadVoices;
        s.privateOnly = AyuConfig.preloadPrivateOnly;
        s.wifiOnly = AyuConfig.preloadWifiOnly;
        s.maxMb = AyuConfig.preloadMaxMb;
        return s;
    }

    /**
     * @param sizeBytes  the file's size, or 0 when the server did not say.
     * @param outgoing   the user's own message: its file is already on this device.
     * @param privateChat a one-to-one chat, as opposed to a group or a channel.
     * @param onWifi     an unmetered connection.
     */
    public static boolean shouldPreload(Kind kind, long sizeBytes, boolean outgoing,
                                        boolean privateChat, boolean onWifi, Settings s) {
        if (s == null || !s.enabled || outgoing || kind == null || kind == Kind.OTHER) {
            return false;
        }
        if (!kindEnabled(kind, s)) {
            return false;
        }
        if (s.privateOnly && !privateChat) {
            return false;
        }
        if (s.wifiOnly && !onWifi) {
            return false;
        }
        // A size the server did not give is unknown, not zero: only voice and
        // round videos, which are always small, are fetched blind.
        if (sizeBytes <= 0) {
            return kind == Kind.VOICE || kind == Kind.ROUND;
        }
        return sizeBytes <= Math.max(1, s.maxMb) * 1024L * 1024L;
    }

    private static boolean kindEnabled(Kind kind, Settings s) {
        switch (kind) {
            case PHOTO:
                return s.photos;
            case VIDEO:
                return s.videos;
            case ROUND:
                return s.rounds;
            case VOICE:
                return s.voices;
            default:
                return false;
        }
    }
}
