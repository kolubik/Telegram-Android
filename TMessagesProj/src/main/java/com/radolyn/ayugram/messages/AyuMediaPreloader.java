package com.radolyn.ayugram.messages;

import com.radolyn.ayugram.AyuConfig;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.ImageLocation;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.UserConfig;
import org.telegram.tgnet.TLRPC;

import java.util.ArrayList;

/**
 * Downloads incoming photos, videos, round videos and voice messages as they
 * arrive, so that a message deleted later still has its file on disk.
 *
 * Why it is needed: Telegram can only download a file while the message that
 * carries it exists, so once the message is gone the file is gone too unless it
 * was already fetched. {@link AyuPreloadPolicy} holds the rules; this class is
 * only the plumbing: it listens for new messages and asks the file loader for
 * the file, at low priority so it never competes with what the user is looking
 * at. It works while the app runs, foreground or background; nothing downloads
 * while the app is force-stopped.
 */
public final class AyuMediaPreloader implements NotificationCenter.NotificationCenterDelegate {

    private static volatile AyuMediaPreloader instance;
    private boolean registered;

    private AyuMediaPreloader() {
    }

    /** Called once at app start. Registering touches the main thread only. */
    public static void start() {
        // Read the switches off the main thread, before the first message makes
        // the main thread wait for the preferences file.
        org.telegram.messenger.Utilities.globalQueue.postRunnable(AyuConfig::load);
        AndroidUtilities.runOnUIThread(() -> {
            try {
                get().register();
            } catch (Exception e) {
                FileLog.e("AyuGram: preloader start", e);
            }
        });
        // Reclaim space once per launch, well after the app is up: it opens the
        // database and walks a folder, which has no business near the first frame.
        AndroidUtilities.runOnUIThread(() ->
                org.telegram.messenger.Utilities.globalQueue.postRunnable(
                        com.radolyn.ayugram.utils.AyuStorage::sweep), 15_000);
    }

    private static AyuMediaPreloader get() {
        if (instance == null) {
            synchronized (AyuMediaPreloader.class) {
                if (instance == null) {
                    instance = new AyuMediaPreloader();
                }
            }
        }
        return instance;
    }

    private void register() {
        if (registered) {
            return;
        }
        registered = true;
        for (int account = 0; account < UserConfig.MAX_ACCOUNT_COUNT; account++) {
            NotificationCenter.getInstance(account).addObserver(this, NotificationCenter.didReceiveNewMessages);
        }
    }

    @Override
    public void didReceivedNotification(int id, int account, Object... args) {
        if (id != NotificationCenter.didReceiveNewMessages || args == null || args.length < 2) {
            return;
        }
        if (args.length > 2 && Boolean.TRUE.equals(args[2])) {
            return; // scheduled messages have not been sent yet
        }
        AyuConfig.load();
        if (!AyuConfig.preloadMedia) {
            return;
        }
        final Object list = args[1];
        if (!(list instanceof ArrayList)) {
            return;
        }
        final AyuPreloadPolicy.Settings settings = AyuPreloadPolicy.current();
        final boolean onWifi = ApplicationLoader.isConnectedToWiFi();
        int asked = 0;
        for (Object item : (ArrayList<?>) list) {
            if (item instanceof MessageObject && preload(account, (MessageObject) item, settings, onWifi)) {
                asked++;
            }
        }
        AyuConfig.countPreloaded(asked);
    }

    /** @return true when a download was requested. */
    private boolean preload(int account, MessageObject message, AyuPreloadPolicy.Settings settings, boolean onWifi) {
        try {
            if (message == null || message.messageOwner == null || message.isSecretMedia() && message.isOut()) {
                return false;
            }
            // Nothing is kept from an excluded chat, so its files are not worth the traffic.
            if (com.radolyn.ayugram.AyuConfig.isExcluded(message.getDialogId())) {
                return false;
            }
            final AyuPreloadPolicy.Kind kind = kindOf(message);
            if (!AyuPreloadPolicy.shouldPreload(kind, sizeOf(message, kind), message.isOut(),
                    message.getDialogId() > 0, onWifi, settings)) {
                return false;
            }
            final TLRPC.Document document = message.getDocument();
            if (document != null) {
                // Mirrors ChatMessageCell: one-time and secret media live in the encrypted cache.
                final int cacheType = (MessageObject.isVideoDocument(document) || message.isVoiceOnce() || message.isRoundOnce())
                        && message.shouldEncryptPhotoOrVideo() ? 2 : 0;
                FileLoader.getInstance(account).loadFile(document, message, FileLoader.PRIORITY_LOW, cacheType);
                return true;
            }
            final TLRPC.PhotoSize photo = FileLoader.getClosestPhotoSizeWithSize(
                    message.photoThumbs, AndroidUtilities.getPhotoSize(), false, null, true);
            if (photo == null) {
                return false;
            }
            FileLoader.getInstance(account).loadFile(ImageLocation.getForObject(photo, message.photoThumbsObject),
                    message, null, FileLoader.PRIORITY_LOW, message.shouldEncryptPhotoOrVideo() ? 2 : 0);
            return true;
        } catch (Exception e) {
            FileLog.e("AyuGram: preload", e);
            return false;
        }
    }

    static AyuPreloadPolicy.Kind kindOf(MessageObject message) {
        if (message.isVoice()) {
            return AyuPreloadPolicy.Kind.VOICE;
        }
        if (message.isRoundVideo()) {
            return AyuPreloadPolicy.Kind.ROUND;
        }
        if (message.isVideo() || message.isGif()) {
            return AyuPreloadPolicy.Kind.VIDEO;
        }
        if (message.isPhoto() && !message.isWebpage()) {
            return AyuPreloadPolicy.Kind.PHOTO;
        }
        return AyuPreloadPolicy.Kind.OTHER;
    }

    private static long sizeOf(MessageObject message, AyuPreloadPolicy.Kind kind) {
        final TLRPC.Document document = message.getDocument();
        if (document != null) {
            return document.size;
        }
        if (kind != AyuPreloadPolicy.Kind.PHOTO) {
            return 0;
        }
        final TLRPC.PhotoSize photo = FileLoader.getClosestPhotoSizeWithSize(
                message.photoThumbs, AndroidUtilities.getPhotoSize(), false, null, true);
        return photo != null ? photo.size : 0;
    }
}
