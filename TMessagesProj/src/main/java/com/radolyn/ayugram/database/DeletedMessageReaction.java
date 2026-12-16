package com.radolyn.ayugram.database;

/** A reaction a deleted message had, so it can be shown again. */
public class DeletedMessageReaction {
    public long fakeReactionId;
    public long deletedMessageId;
    public String emoticon;
    public long documentId;
    public boolean isCustom;
    public int count;
    public boolean selfSelected;
}
