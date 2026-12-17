package com.radolyn.ayugram.history;

import android.text.TextUtils;
import android.util.Log;

import com.radolyn.ayugram.AyuConstants;
import com.radolyn.ayugram.database.AyuMessageBase;
import com.radolyn.ayugram.messages.AyuMessagesController;
import com.radolyn.ayugram.messages.AyuSavePreferences;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.FileLoader;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesController;
import org.telegram.tgnet.AbstractSerializedData;
import org.telegram.tgnet.SerializedData;
import org.telegram.tgnet.TLObject;
import org.telegram.tgnet.TLRPC;

import java.io.File;
import java.util.ArrayList;

/**
 * Converts between a live Telegram message and the row AyuGram keeps for it
 * once it is edited or deleted.
 *
 * This is an independent implementation of the interface the closed-source
 * AyuGram4A_proprietary module provided, written so that this fork builds
 * without it. Its byte format for the serialized columns is its own, so a
 * database written by the official build is not readable here, and the
 * reverse; this fork has its own package and its own database anyway.
 *
 * Serialized columns hold a vector: an int32 count followed by each object's
 * own TL serialization, so they round-trip through the TL classes' own
 * {@code TLdeserialize}.
 */
public final class AyuMessageUtils {

    private static final String TAG = "AyuGram";

    private AyuMessageUtils() {
    }

    // ---------------------------------------------------------------- save side

    /** Copies the message's text, author, reply and forward data into {@code target}. */
    public static void map(AyuSavePreferences prefs, AyuMessageBase target) {
        final TLRPC.Message msg = prefs.getMessage();
        target.userId = prefs.getUserId();
        target.dialogId = prefs.getDialogId();
        target.messageId = prefs.getMessageId();
        target.topicId = prefs.getTopicId();
        target.entityCreateDate = prefs.getRequestCatchTime();
        if (msg == null) {
            return;
        }

        target.groupedId = msg.grouped_id;
        target.peerId = MessageObject.getPeerId(msg.peer_id);
        // A message with no explicit author was sent by the peer itself (channels, PMs).
        target.fromId = msg.from_id != null ? MessageObject.getPeerId(msg.from_id) : target.peerId;
        target.date = msg.date;
        target.flags = msg.flags;
        target.editDate = msg.edit_date;
        target.views = msg.views;
        target.postAuthor = msg.post_author;

        if (msg.fwd_from != null) {
            target.fwdFlags = msg.fwd_from.flags;
            target.fwdFromId = msg.fwd_from.from_id != null ? MessageObject.getPeerId(msg.fwd_from.from_id) : 0;
            target.fwdName = msg.fwd_from.from_name;
            target.fwdDate = msg.fwd_from.date;
            target.fwdPostAuthor = msg.fwd_from.post_author;
        }

        if (msg.reply_to != null) {
            target.replyFlags = msg.reply_to.flags;
            target.replyMessageId = msg.reply_to.reply_to_msg_id;
            target.replyPeerId = msg.reply_to.reply_to_peer_id != null ? MessageObject.getPeerId(msg.reply_to.reply_to_peer_id) : 0;
            target.replyTopId = msg.reply_to.reply_to_top_id;
            target.replyForumTopic = msg.reply_to.forum_topic;
        }

        target.text = msg.message;
        target.textEntities = serializeVector(msg.entities);
    }

    /**
     * Records the message's media in {@code target}.
     *
     * @param saveMedia when true and the file is on disk, copy it into AyuGram's
     *                  attachments folder: Telegram's cache may delete it, and a
     *                  deleted message's file can no longer be downloaded, since
     *                  its file reference dies with the message.
     */
    public static void mapMedia(AyuSavePreferences prefs, AyuMessageBase target, boolean saveMedia) {
        final TLRPC.Message msg = prefs.getMessage();
        target.documentType = AyuConstants.DOCUMENT_TYPE_NONE;
        if (msg == null) {
            return;
        }
        final TLRPC.MessageMedia media = MessageObject.getMedia(msg);
        if (media == null || media instanceof TLRPC.TL_messageMediaEmpty) {
            return;
        }

        if (media instanceof TLRPC.TL_messageMediaPhoto && media.photo != null) {
            target.documentType = AyuConstants.DOCUMENT_TYPE_PHOTO;
            // The whole photo record, so it can be rebuilt with its sizes and thumbs.
            target.documentSerialized = serialize(media.photo);
            target.mediaPath = keepFile(prefs, msg, saveMedia);
            return;
        }

        if (media instanceof TLRPC.TL_messageMediaDocument && media.document != null) {
            final TLRPC.Document document = media.document;
            target.mimeType = document.mime_type;
            target.documentSerialized = serialize(document);
            target.thumbsSerialized = serializeVector(document.thumbs);
            target.documentAttributesSerialized = serializeVector(document.attributes);
            if (MessageObject.isStickerMessage(msg) || MessageObject.isAnimatedStickerMessage(msg)) {
                // Stickers stay downloadable from their set; no copy needed.
                target.documentType = AyuConstants.DOCUMENT_TYPE_STICKER;
                return;
            }
            target.documentType = AyuConstants.DOCUMENT_TYPE_FILE;
            target.mediaPath = keepFile(prefs, msg, saveMedia);
        }
        // Other media (polls, locations, contacts, web pages) keep their text only.
    }

    /**
     * Returns the path the saved copy lives at: a copy in the attachments folder
     * when {@code saveMedia} is set and the file exists, otherwise the cache path,
     * which is still right while the cache keeps the file.
     */
    private static String keepFile(AyuSavePreferences prefs, TLRPC.Message msg, boolean saveMedia) {
        final File source = FileLoader.getInstance(prefs.getAccountId()).getPathToMessage(msg);
        if (!saveMedia || source == null || !source.exists()) {
            return source != null ? source.getAbsolutePath() : null;
        }
        try {
            final File folder = AyuMessagesController.attachmentsPath();
            if (!folder.exists()) {
                return source.getAbsolutePath();
            }
            // Dialog and message ids keep names unique; the original name keeps the extension.
            final File copy = new File(folder, prefs.getDialogId() + "_" + prefs.getMessageId() + "_"
                    + System.currentTimeMillis() + "_" + source.getName());
            if (AndroidUtilities.copyFile(source, copy)) {
                return copy.getAbsolutePath();
            }
        } catch (Exception e) {
            Log.e(TAG, "could not keep attachment", e);
        }
        return source.getAbsolutePath();
    }

    // ------------------------------------------------------------- restore side

    /** Rebuilds a message's text, author, reply and forward data from a saved row. */
    public static void map(AyuMessageBase source, TLRPC.Message msg, int account) {
        final MessagesController controller = MessagesController.getInstance(account);
        msg.id = source.messageId;
        msg.dialog_id = source.dialogId;
        msg.peer_id = controller.getPeer(source.peerId != 0 ? source.peerId : source.dialogId);
        msg.from_id = controller.getPeer(source.fromId != 0 ? source.fromId : source.peerId);
        msg.date = source.date;
        msg.flags = source.flags;
        msg.edit_date = source.editDate;
        msg.views = source.views;
        msg.post_author = source.postAuthor;
        msg.grouped_id = source.groupedId;
        msg.out = source.fromId == source.userId;
        msg.unread = false;
        msg.media_unread = false;
        msg.message = source.text != null ? source.text : "";
        msg.entities = deserializeVector(source.textEntities, (data, constructor) ->
                TLRPC.MessageEntity.TLdeserialize(data, constructor, false));

        if (source.fwdFlags != 0 || source.fwdFromId != 0 || source.fwdName != null) {
            final TLRPC.TL_messageFwdHeader fwd = new TLRPC.TL_messageFwdHeader();
            fwd.flags = source.fwdFlags;
            fwd.from_id = source.fwdFromId != 0 ? controller.getPeer(source.fwdFromId) : null;
            fwd.from_name = source.fwdName;
            fwd.date = source.fwdDate;
            fwd.post_author = source.fwdPostAuthor;
            msg.fwd_from = fwd;
        }

        if (source.replyMessageId != 0) {
            final TLRPC.TL_messageReplyHeader reply = new TLRPC.TL_messageReplyHeader();
            reply.flags = source.replyFlags;
            reply.reply_to_msg_id = source.replyMessageId;
            reply.reply_to_peer_id = source.replyPeerId != 0 ? controller.getPeer(source.replyPeerId) : null;
            reply.reply_to_top_id = source.replyTopId;
            reply.forum_topic = source.replyForumTopic;
            msg.reply_to = reply;
        }
    }

    /** Rebuilds a message's media from a saved row. */
    public static void mapMedia(AyuMessageBase source, TLRPC.Message msg) {
        msg.media = new TLRPC.TL_messageMediaEmpty();
        switch (source.documentType) {
            case AyuConstants.DOCUMENT_TYPE_PHOTO: {
                final TLRPC.Photo photo = deserialize(source.documentSerialized, (data, constructor) ->
                        TLRPC.Photo.TLdeserialize(data, constructor, false));
                if (photo == null) {
                    return;
                }
                final TLRPC.TL_messageMediaPhoto media = new TLRPC.TL_messageMediaPhoto();
                media.photo = photo;
                media.flags |= 1;
                msg.media = media;
                msg.flags |= TLRPC.MESSAGE_FLAG_HAS_MEDIA;
                restorePhotoToCache(source, photo);
                return;
            }
            case AyuConstants.DOCUMENT_TYPE_STICKER:
            case AyuConstants.DOCUMENT_TYPE_FILE: {
                final TLRPC.Document document = deserialize(source.documentSerialized, (data, constructor) ->
                        TLRPC.Document.TLdeserialize(data, constructor, false));
                if (document == null) {
                    return;
                }
                final TLRPC.TL_messageMediaDocument media = new TLRPC.TL_messageMediaDocument();
                media.document = document;
                media.flags |= 1;
                msg.media = media;
                msg.flags |= TLRPC.MESSAGE_FLAG_HAS_MEDIA;
                // Telegram's cells play video, voice, GIFs and files from attachPath when it exists.
                if (!TextUtils.isEmpty(source.mediaPath)) {
                    msg.attachPath = source.mediaPath;
                }
                return;
            }
            default:
                // Text-only row.
        }
    }

    /**
     * Telegram draws photos only from its own cache path, not from attachPath.
     * When the cache copy is gone but AyuGram kept one, put it back so the
     * normal photo cell can draw it.
     */
    private static void restorePhotoToCache(AyuMessageBase source, TLRPC.Photo photo) {
        if (TextUtils.isEmpty(source.mediaPath)) {
            return;
        }
        try {
            final File saved = new File(source.mediaPath);
            if (!saved.exists()) {
                return;
            }
            final TLRPC.PhotoSize size = FileLoader.getClosestPhotoSizeWithSize(photo.sizes, AndroidUtilities.getPhotoSize());
            if (size == null) {
                return;
            }
            final File cache = FileLoader.getInstance(org.telegram.messenger.UserConfig.selectedAccount).getPathToAttach(size);
            if (cache != null && !cache.exists() && !cache.getAbsolutePath().equals(saved.getAbsolutePath())) {
                AndroidUtilities.copyFile(saved, cache);
            }
        } catch (Exception e) {
            Log.e(TAG, "could not restore saved photo", e);
        }
    }

    // ------------------------------------------------------------ serialization

    public static final int MEDIA_NONE = 0;
    public static final int MEDIA_PHOTO = 1;
    public static final int MEDIA_STICKER = 2;
    public static final int MEDIA_VIDEO = 3;
    public static final int MEDIA_ROUND = 4;
    public static final int MEDIA_VOICE = 5;
    public static final int MEDIA_AUDIO = 6;
    public static final int MEDIA_GIF = 7;
    public static final int MEDIA_FILE = 8;

    /** What kind of media a kept row holds, read from its saved document attributes. */
    public static int mediaKind(AyuMessageBase m) {
        if (m == null) {
            return MEDIA_NONE;
        }
        if (m.documentType == AyuConstants.DOCUMENT_TYPE_PHOTO) {
            return MEDIA_PHOTO;
        }
        if (m.documentType == AyuConstants.DOCUMENT_TYPE_STICKER) {
            return MEDIA_STICKER;
        }
        if (m.documentType != AyuConstants.DOCUMENT_TYPE_FILE) {
            return MEDIA_NONE;
        }
        boolean video = false;
        boolean animated = false;
        for (TLRPC.DocumentAttribute attribute : deserializeVector(m.documentAttributesSerialized,
                (data, constructor) -> TLRPC.DocumentAttribute.TLdeserialize(data, constructor, false))) {
            if (attribute instanceof TLRPC.TL_documentAttributeVideo) {
                if (attribute.round_message) {
                    return MEDIA_ROUND;
                }
                video = true;
            } else if (attribute instanceof TLRPC.TL_documentAttributeAudio) {
                return attribute.voice ? MEDIA_VOICE : MEDIA_AUDIO;
            } else if (attribute instanceof TLRPC.TL_documentAttributeAnimated) {
                animated = true;
            }
        }
        if (animated) {
            return MEDIA_GIF;
        }
        final String mime = m.mimeType;
        if (video || mime != null && mime.startsWith("video")) {
            return MEDIA_VIDEO;
        }
        if (mime != null && mime.startsWith("audio")) {
            return MEDIA_AUDIO;
        }
        return MEDIA_FILE;
    }

    interface Reader<T> {
        T read(AbstractSerializedData data, int constructor);
    }

    static byte[] serialize(TLObject object) {
        if (object == null) {
            return null;
        }
        try {
            final SerializedData data = new SerializedData(object.getObjectSize());
            object.serializeToStream(data);
            final byte[] bytes = data.toByteArray();
            data.cleanup();
            return bytes;
        } catch (Exception e) {
            Log.e(TAG, "serialize failed", e);
            return null;
        }
    }

    static <T extends TLObject> byte[] serializeVector(ArrayList<T> objects) {
        if (objects == null || objects.isEmpty()) {
            return null;
        }
        try {
            int size = 4;
            for (T object : objects) {
                size += object.getObjectSize();
            }
            final SerializedData data = new SerializedData(size);
            data.writeInt32(objects.size());
            for (T object : objects) {
                object.serializeToStream(data);
            }
            final byte[] bytes = data.toByteArray();
            data.cleanup();
            return bytes;
        } catch (Exception e) {
            Log.e(TAG, "serializeVector failed", e);
            return null;
        }
    }

    static <T> T deserialize(byte[] bytes, Reader<T> reader) {
        if (bytes == null || bytes.length < 4) {
            return null;
        }
        try {
            final SerializedData data = new SerializedData(bytes);
            final T result = reader.read(data, data.readInt32(false));
            data.cleanup();
            return result;
        } catch (Exception e) {
            Log.e(TAG, "deserialize failed", e);
            return null;
        }
    }

    static <T> ArrayList<T> deserializeVector(byte[] bytes, Reader<T> reader) {
        final ArrayList<T> out = new ArrayList<>();
        if (bytes == null || bytes.length < 4) {
            return out;
        }
        try {
            final SerializedData data = new SerializedData(bytes);
            final int count = data.readInt32(false);
            for (int i = 0; i < count; i++) {
                final T item = reader.read(data, data.readInt32(false));
                if (item != null) {
                    out.add(item);
                }
            }
            data.cleanup();
        } catch (Exception e) {
            Log.e(TAG, "deserializeVector failed", e);
        }
        return out;
    }
}
