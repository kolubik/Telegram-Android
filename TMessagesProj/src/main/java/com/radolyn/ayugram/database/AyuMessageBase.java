/*
 * This is the source code of AyuGram for Android.
 *
 * We do not and cannot prevent the use of our code,
 * but be respectful and credit the original author.
 *
 * Copyright @Radolyn, 2023
 *
 * Ported to plain SQLite (no Room) for the kolubik fork.
 */
package com.radolyn.ayugram.database;

/** A saved copy of a message: one row of the deleted or edited table. */
public abstract class AyuMessageBase {
    public long fakeId;
    public long userId;
    public long dialogId;
    public long groupedId;
    public long peerId;
    public long fromId;
    public long topicId;
    public int messageId;
    public int date;
    public int flags;
    public int editDate;
    public int views;
    public int fwdFlags;
    public long fwdFromId;
    public String fwdName;
    public int fwdDate;
    public String fwdPostAuthor;
    public String postAuthor; // signature of a signed channel post
    public int replyFlags;
    public int replyMessageId;
    public long replyPeerId;
    public int replyTopId;
    public boolean replyForumTopic;
    public int entityCreateDate;
    public String text; // plain text
    public byte[] textEntities; // TL serialized
    public String mediaPath; // full path
    public String hqThumbPath; // full path
    public int documentType; // see AyuConstants.DOCUMENT_TYPE_*
    public byte[] documentSerialized; // TL serialized
    public byte[] thumbsSerialized; // TL serialized
    public byte[] documentAttributesSerialized; // TL serialized
    public String mimeType;
}
