package com.radolyn.ayugram.database;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import org.telegram.messenger.ApplicationLoader;

import java.util.ArrayList;
import java.util.List;

/**
 * AyuGram's own store for deleted messages and earlier versions of edited ones.
 *
 * Plain SQLiteOpenHelper rather than Room: the client has no Room dependency,
 * and three tables do not need one. Kept apart from Telegram's own database on
 * purpose: Telegram deletes rows from its cache as the server tells it to, this
 * store is the copy that survives.
 */
public final class AyuStore extends SQLiteOpenHelper {

    private static final String NAME = "ayu_messages.db";
    private static final int VERSION = 2;

    private static final String DELETED = "deleted_message";
    private static final String EDITED = "edited_message";
    private static final String REACTION = "deleted_reaction";

    /** Columns shared by the deleted and edited tables, in AyuMessageBase order. */
    private static final String BASE_COLUMNS =
            "userId INTEGER, dialogId INTEGER, groupedId INTEGER, peerId INTEGER, fromId INTEGER, topicId INTEGER, " +
            "messageId INTEGER, date INTEGER, flags INTEGER, editDate INTEGER, views INTEGER, " +
            "fwdFlags INTEGER, fwdFromId INTEGER, fwdName TEXT, fwdDate INTEGER, fwdPostAuthor TEXT, " +
            "replyFlags INTEGER, replyMessageId INTEGER, replyPeerId INTEGER, replyTopId INTEGER, replyForumTopic INTEGER, " +
            "entityCreateDate INTEGER, text TEXT, textEntities BLOB, mediaPath TEXT, hqThumbPath TEXT, " +
            "documentType INTEGER, documentSerialized BLOB, thumbsSerialized BLOB, documentAttributesSerialized BLOB, mimeType TEXT, " +
            "postAuthor TEXT";

    private static volatile AyuStore instance;

    public static AyuStore get() {
        if (instance == null) {
            synchronized (AyuStore.class) {
                if (instance == null) {
                    instance = new AyuStore(ApplicationLoader.applicationContext);
                }
            }
        }
        return instance;
    }

    private AyuStore(Context context) {
        super(context, NAME, null, VERSION);
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE " + DELETED + " (fakeId INTEGER PRIMARY KEY AUTOINCREMENT, " + BASE_COLUMNS + ")");
        db.execSQL("CREATE INDEX deleted_lookup ON " + DELETED + " (userId, dialogId, topicId, messageId)");
        db.execSQL("CREATE TABLE " + EDITED + " (fakeId INTEGER PRIMARY KEY AUTOINCREMENT, " + BASE_COLUMNS + ")");
        db.execSQL("CREATE INDEX edited_lookup ON " + EDITED + " (userId, dialogId, messageId)");
        db.execSQL("CREATE TABLE " + REACTION + " (fakeReactionId INTEGER PRIMARY KEY AUTOINCREMENT, deletedMessageId INTEGER, " +
                "emoticon TEXT, documentId INTEGER, isCustom INTEGER, count INTEGER, selfSelected INTEGER)");
        db.execSQL("CREATE INDEX reaction_lookup ON " + REACTION + " (deletedMessageId)");
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        // Each step only adds; nothing kept is ever dropped by an upgrade.
        if (oldVersion < 2) {
            // 2: the signature of a signed channel post, to show who wrote it.
            db.execSQL("ALTER TABLE " + DELETED + " ADD COLUMN postAuthor TEXT");
            db.execSQL("ALTER TABLE " + EDITED + " ADD COLUMN postAuthor TEXT");
        }
    }

    // ------------------------------------------------------------- deleted

    public synchronized long insertDeleted(DeletedMessage message) {
        return getWritableDatabase().insert(DELETED, null, values(message));
    }

    public synchronized void insertReaction(DeletedMessageReaction reaction) {
        final ContentValues v = new ContentValues();
        v.put("deletedMessageId", reaction.deletedMessageId);
        v.put("emoticon", reaction.emoticon);
        v.put("documentId", reaction.documentId);
        v.put("isCustom", reaction.isCustom ? 1 : 0);
        v.put("count", reaction.count);
        v.put("selfSelected", reaction.selfSelected ? 1 : 0);
        getWritableDatabase().insert(REACTION, null, v);
    }

    public synchronized boolean existsDeleted(long userId, long dialogId, long topicId, int messageId) {
        try (Cursor c = getReadableDatabase().rawQuery("SELECT 1 FROM " + DELETED +
                " WHERE userId = ? AND dialogId = ? AND topicId = ? AND messageId = ? LIMIT 1",
                args(userId, dialogId, topicId, messageId))) {
            return c.moveToFirst();
        }
    }

    /** Deleted messages with ids in [startId, endId], oldest first, with their reactions. */
    public synchronized List<DeletedMessageFull> getDeleted(long userId, long dialogId, long topicId, int startId, int endId, int limit) {
        final List<DeletedMessageFull> out = new ArrayList<>();
        try (Cursor c = getReadableDatabase().rawQuery("SELECT * FROM " + DELETED +
                " WHERE userId = ? AND dialogId = ? AND topicId = ? AND messageId >= ? AND messageId <= ? ORDER BY messageId LIMIT ?",
                args(userId, dialogId, topicId, startId, endId, limit))) {
            while (c.moveToNext()) {
                final DeletedMessageFull full = new DeletedMessageFull();
                full.message = read(c, new DeletedMessage());
                out.add(full);
            }
        }
        for (DeletedMessageFull full : out) {
            full.reactions = getReactions(full.message.fakeId);
        }
        return out;
    }

    private List<DeletedMessageReaction> getReactions(long deletedMessageId) {
        final List<DeletedMessageReaction> out = new ArrayList<>();
        try (Cursor c = getReadableDatabase().rawQuery("SELECT * FROM " + REACTION + " WHERE deletedMessageId = ?",
                args(deletedMessageId))) {
            while (c.moveToNext()) {
                final DeletedMessageReaction r = new DeletedMessageReaction();
                r.fakeReactionId = c.getLong(c.getColumnIndexOrThrow("fakeReactionId"));
                r.deletedMessageId = deletedMessageId;
                r.emoticon = c.getString(c.getColumnIndexOrThrow("emoticon"));
                r.documentId = c.getLong(c.getColumnIndexOrThrow("documentId"));
                r.isCustom = c.getInt(c.getColumnIndexOrThrow("isCustom")) != 0;
                r.count = c.getInt(c.getColumnIndexOrThrow("count"));
                r.selfSelected = c.getInt(c.getColumnIndexOrThrow("selfSelected")) != 0;
                out.add(r);
            }
        }
        return out;
    }

    /** Forgets a saved deleted message, for when the user deletes the copy itself. */
    public synchronized void deleteDeleted(long userId, long dialogId, int messageId) {
        final SQLiteDatabase db = getWritableDatabase();
        db.execSQL("DELETE FROM " + REACTION + " WHERE deletedMessageId IN (SELECT fakeId FROM " + DELETED +
                " WHERE userId = ? AND dialogId = ? AND messageId = ?)", new Object[]{userId, dialogId, messageId});
        db.delete(DELETED, "userId = ? AND dialogId = ? AND messageId = ?", args(userId, dialogId, messageId));
    }

    public synchronized int countDeleted() {
        return count(DELETED);
    }

    public synchronized int countEdited() {
        return count(EDITED);
    }

    private int count(String table) {
        try (Cursor c = getReadableDatabase().rawQuery("SELECT COUNT(*) FROM " + table, null)) {
            return c.moveToFirst() ? c.getInt(0) : 0;
        }
    }

    // -------------------------------------------------------------- edited

    public synchronized void insertEdited(EditedMessage message) {
        getWritableDatabase().insert(EDITED, null, values(message));
    }

    /** Earlier versions of a message, oldest first. */
    public synchronized List<EditedMessage> getRevisions(long userId, long dialogId, int messageId) {
        final List<EditedMessage> out = new ArrayList<>();
        try (Cursor c = getReadableDatabase().rawQuery("SELECT * FROM " + EDITED +
                " WHERE userId = ? AND dialogId = ? AND messageId = ? ORDER BY entityCreateDate, fakeId",
                args(userId, dialogId, messageId))) {
            while (c.moveToNext()) {
                out.add(read(c, new EditedMessage()));
            }
        }
        return out;
    }

    public synchronized EditedMessage getLastRevision(long userId, long dialogId, int messageId) {
        try (Cursor c = getReadableDatabase().rawQuery("SELECT * FROM " + EDITED +
                " WHERE userId = ? AND dialogId = ? AND messageId = ? ORDER BY entityCreateDate DESC, fakeId DESC LIMIT 1",
                args(userId, dialogId, messageId))) {
            return c.moveToFirst() ? read(c, new EditedMessage()) : null;
        }
    }

    public synchronized boolean hasRevisions(long userId, long dialogId, int messageId) {
        try (Cursor c = getReadableDatabase().rawQuery("SELECT 1 FROM " + EDITED +
                " WHERE userId = ? AND dialogId = ? AND messageId = ? LIMIT 1", args(userId, dialogId, messageId))) {
            return c.moveToFirst();
        }
    }

    /** Points earlier revisions at a kept copy of a file that Telegram's cache may remove. */
    public synchronized void replaceRevisionAttachment(long userId, long dialogId, int messageId, String oldPath, String newPath) {
        final ContentValues v = new ContentValues();
        v.put("mediaPath", newPath);
        getWritableDatabase().update(EDITED, v, "userId = ? AND dialogId = ? AND messageId = ? AND mediaPath = ?",
                new String[]{String.valueOf(userId), String.valueOf(dialogId), String.valueOf(messageId), oldPath});
    }


    // ----------------------------------------------------- the saved screen

    /** One chat's line in the saved list. */
    public static final class SavedDialog {
        public long dialogId;
        /** Deleted messages kept. */
        public int count;
        /** Messages with at least one earlier version kept. */
        public int editedCount;
        public int lastDate;
        public String lastText;
        public int lastDocumentType;
    }

    /** Every chat that has something kept, deleted or edited, the most recent first. */
    public synchronized List<SavedDialog> getSavedDialogs(long userId) {
        final java.util.LinkedHashMap<Long, SavedDialog> byId = new java.util.LinkedHashMap<>();
        try (Cursor c = getReadableDatabase().rawQuery(
                "SELECT dialogId, COUNT(*) AS n, MAX(entityCreateDate) AS last FROM " + DELETED +
                " WHERE userId = ? GROUP BY dialogId", args(userId))) {
            while (c.moveToNext()) {
                final SavedDialog d = new SavedDialog();
                d.dialogId = c.getLong(0);
                d.count = c.getInt(1);
                d.lastDate = c.getInt(2);
                byId.put(d.dialogId, d);
            }
        }
        try (Cursor c = getReadableDatabase().rawQuery(
                "SELECT dialogId, COUNT(DISTINCT messageId) AS n, MAX(entityCreateDate) AS last FROM " + EDITED +
                " WHERE userId = ? GROUP BY dialogId", args(userId))) {
            while (c.moveToNext()) {
                final long dialogId = c.getLong(0);
                SavedDialog d = byId.get(dialogId);
                if (d == null) {
                    d = new SavedDialog();
                    d.dialogId = dialogId;
                    byId.put(dialogId, d);
                }
                d.editedCount = c.getInt(1);
                d.lastDate = Math.max(d.lastDate, c.getInt(2));
            }
        }
        final List<SavedDialog> out = new ArrayList<>(byId.values());
        java.util.Collections.sort(out, (a, b) -> Integer.compare(b.lastDate, a.lastDate));
        // The newest kept message of each chat, for the preview line.
        for (SavedDialog d : out) {
            final String table = d.count > 0 ? DELETED : EDITED;
            try (Cursor c = getReadableDatabase().rawQuery("SELECT text, documentType FROM " + table +
                    " WHERE userId = ? AND dialogId = ? ORDER BY entityCreateDate DESC, fakeId DESC LIMIT 1",
                    args(userId, d.dialogId))) {
                if (c.moveToFirst()) {
                    d.lastText = c.getString(0);
                    d.lastDocumentType = c.getInt(1);
                }
            }
        }
        return out;
    }

    /**
     * Ids of a chat's messages that have earlier versions kept, the most recently sent first,
     * a page at a time. {@code query} matches the text of any kept version.
     */
    public synchronized List<Integer> getEditedMessageIds(long userId, long dialogId, String query, int limit, int offset) {
        final List<Integer> out = new ArrayList<>();
        final StringBuilder sql = new StringBuilder("SELECT messageId, MAX(date) AS d FROM " + EDITED +
                " WHERE userId = ? AND dialogId = ?");
        final List<Object> params = new ArrayList<>();
        params.add(userId);
        params.add(dialogId);
        if (query != null && !query.trim().isEmpty()) {
            sql.append(" AND text LIKE ? ESCAPE '\\'");
            params.add("%" + escapeLike(query.trim()) + "%");
        }
        sql.append(" GROUP BY messageId ORDER BY d DESC, messageId DESC LIMIT ? OFFSET ?");
        params.add(limit);
        params.add(offset);
        try (Cursor c = getReadableDatabase().rawQuery(sql.toString(), args(params.toArray()))) {
            while (c.moveToNext()) {
                out.add(c.getInt(0));
            }
        }
        return out;
    }

    /**
     * Kept messages of one chat, newest first. {@code query} filters by text when
     * it is not empty; {@code dialogId} of 0 searches every chat.
     */
    public synchronized List<DeletedMessageFull> getSaved(long userId, long dialogId, String query, int limit, int offset) {
        final List<DeletedMessageFull> out = new ArrayList<>();
        final StringBuilder sql = new StringBuilder("SELECT * FROM " + DELETED + " WHERE userId = ?");
        final List<Object> params = new ArrayList<>();
        params.add(userId);
        if (dialogId != 0) {
            sql.append(" AND dialogId = ?");
            params.add(dialogId);
        }
        if (query != null && !query.trim().isEmpty()) {
            // ESCAPE keeps a typed % or _ from matching everything.
            sql.append(" AND text LIKE ? ESCAPE '\\'");
            params.add("%" + escapeLike(query.trim()) + "%");
        }
        sql.append(" ORDER BY entityCreateDate DESC, fakeId DESC LIMIT ? OFFSET ?");
        params.add(limit);
        params.add(offset);
        try (Cursor c = getReadableDatabase().rawQuery(sql.toString(), args(params.toArray()))) {
            while (c.moveToNext()) {
                final DeletedMessageFull full = new DeletedMessageFull();
                full.message = read(c, new DeletedMessage());
                out.add(full);
            }
        }
        for (DeletedMessageFull full : out) {
            full.reactions = getReactions(full.message.fakeId);
        }
        return out;
    }

    static String escapeLike(String value) {
        return value.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }

    /** Paths of kept files, so the store and the attachments folder can be reconciled. */
    public synchronized List<String> mediaPaths() {
        final List<String> out = new ArrayList<>();
        for (String table : new String[]{DELETED, EDITED}) {
            try (Cursor c = getReadableDatabase().rawQuery(
                    "SELECT mediaPath FROM " + table + " WHERE mediaPath IS NOT NULL AND mediaPath != ''", null)) {
                while (c.moveToNext()) {
                    out.add(c.getString(0));
                }
            }
        }
        return out;
    }

    /** Forgets everything kept for one chat. Returns the files that were pointed at. */
    public synchronized List<String> deleteDialog(long userId, long dialogId) {
        final List<String> files = new ArrayList<>();
        // Revisions keep files of their own (a replaced photo), so both tables are swept.
        for (String table : new String[]{DELETED, EDITED}) {
            try (Cursor c = getReadableDatabase().rawQuery("SELECT DISTINCT mediaPath FROM " + table +
                    " WHERE userId = ? AND dialogId = ? AND mediaPath IS NOT NULL AND mediaPath != ''",
                    args(userId, dialogId))) {
                while (c.moveToNext()) {
                    if (!files.contains(c.getString(0))) {
                        files.add(c.getString(0));
                    }
                }
            }
        }
        final SQLiteDatabase db = getWritableDatabase();
        db.execSQL("DELETE FROM " + REACTION + " WHERE deletedMessageId IN (SELECT fakeId FROM " + DELETED +
                " WHERE userId = ? AND dialogId = ?)", new Object[]{userId, dialogId});
        db.delete(DELETED, "userId = ? AND dialogId = ?", args(userId, dialogId));
        db.delete(EDITED, "userId = ? AND dialogId = ?", args(userId, dialogId));
        return files;
    }

    /**
     * Forgets rows caught before {@code cutoff} (unix seconds): the keeping period. Their
     * files are left to the sweep, which removes what no row points at.
     */
    public synchronized int deleteOlderThan(int cutoff) {
        final SQLiteDatabase db = getWritableDatabase();
        final String[] where = {String.valueOf(cutoff)};
        db.execSQL("DELETE FROM " + REACTION + " WHERE deletedMessageId IN (SELECT fakeId FROM " + DELETED +
                " WHERE entityCreateDate > 0 AND entityCreateDate < ?)", new Object[]{cutoff});
        int removed = db.delete(DELETED, "entityCreateDate > 0 AND entityCreateDate < ?", where);
        removed += db.delete(EDITED, "entityCreateDate > 0 AND entityCreateDate < ?", where);
        return removed;
    }

    // ----------------------------------------------------------- backup

    /**
     * Copies the database file to {@code target}. Holds the store's lock, so no write lands
     * half-way, and folds the write-ahead log into the main file first.
     */
    public synchronized void copyTo(java.io.File target) throws java.io.IOException {
        final SQLiteDatabase db = getWritableDatabase();
        try (Cursor c = db.rawQuery("PRAGMA wal_checkpoint(TRUNCATE)", null)) {
            c.moveToFirst();
        } catch (Exception ignore) {
            // Not in WAL mode: the main file is already whole.
        }
        final java.io.File source = ApplicationLoader.applicationContext.getDatabasePath(NAME);
        if (!org.telegram.messenger.AndroidUtilities.copyFile(source, target)) {
            throw new java.io.IOException("could not copy " + source);
        }
    }

    /** True when the file opens as a store of this app: both message tables are there. */
    public static boolean looksLikeStore(java.io.File file) {
        try (SQLiteDatabase db = SQLiteDatabase.openDatabase(file.getAbsolutePath(), null, SQLiteDatabase.OPEN_READONLY);
             Cursor c = db.rawQuery("SELECT name FROM sqlite_master WHERE type = 'table' AND name IN (?, ?)",
                     new String[]{DELETED, EDITED})) {
            return c.getCount() == 2;
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * Puts {@code source} in place of the database. The open store is closed first, under its
     * lock, and the next {@link #get()} opens the new file, upgrading it when it is older.
     */
    public static void replaceWith(java.io.File source) throws java.io.IOException {
        synchronized (AyuStore.class) {
            final AyuStore old = instance;
            if (old != null) {
                synchronized (old) {
                    old.close();
                }
            }
            instance = null;
            final java.io.File target = ApplicationLoader.applicationContext.getDatabasePath(NAME);
            for (String suffix : new String[]{"-wal", "-shm", "-journal"}) {
                new java.io.File(target.getPath() + suffix).delete();
            }
            if (!org.telegram.messenger.AndroidUtilities.copyFile(source, target)) {
                throw new java.io.IOException("could not write " + target);
            }
        }
    }

    /** Moves kept file paths from the backed-up phone's folder to this one's. */
    public synchronized void rebaseMediaPaths(String oldRoot, String newRoot) {
        if (oldRoot == null || oldRoot.isEmpty() || oldRoot.equals(newRoot)) {
            return;
        }
        final SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            for (String table : new String[]{DELETED, EDITED}) {
                for (String column : new String[]{"mediaPath", "hqThumbPath"}) {
                    final List<long[]> ids = new ArrayList<>();
                    final List<String> paths = new ArrayList<>();
                    try (Cursor c = db.rawQuery("SELECT fakeId, " + column + " FROM " + table +
                            " WHERE " + column + " IS NOT NULL", null)) {
                        while (c.moveToNext()) {
                            ids.add(new long[]{c.getLong(0)});
                            paths.add(c.getString(1));
                        }
                    }
                    for (int i = 0; i < ids.size(); i++) {
                        final String moved = com.radolyn.ayugram.utils.AyuBackupPlan.rebase(paths.get(i), oldRoot, newRoot);
                        if (moved != null && !moved.equals(paths.get(i))) {
                            final ContentValues v = new ContentValues();
                            v.put(column, moved);
                            db.update(table, v, "fakeId = ?", new String[]{String.valueOf(ids.get(i)[0])});
                        }
                    }
                }
            }
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    /** Forgets everything kept, for the "clear" button. */
    public synchronized void deleteEverything() {
        final SQLiteDatabase db = getWritableDatabase();
        db.delete(REACTION, null, null);
        db.delete(DELETED, null, null);
        db.delete(EDITED, null, null);
    }

    /** Drops the rows whose kept file is one of {@code paths}: used when space is reclaimed. */
    public synchronized void forgetFiles(List<String> paths) {
        if (paths == null || paths.isEmpty()) {
            return;
        }
        final SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            for (String path : paths) {
                final ContentValues v = new ContentValues();
                v.putNull("mediaPath");
                db.update(DELETED, v, "mediaPath = ?", new String[]{path});
                db.update(EDITED, v, "mediaPath = ?", new String[]{path});
            }
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    // ------------------------------------------------------------- mapping

    private static String[] args(Object... values) {
        final String[] out = new String[values.length];
        for (int i = 0; i < values.length; i++) {
            out[i] = String.valueOf(values[i]);
        }
        return out;
    }

    private static ContentValues values(AyuMessageBase m) {
        final ContentValues v = new ContentValues();
        v.put("userId", m.userId);
        v.put("dialogId", m.dialogId);
        v.put("groupedId", m.groupedId);
        v.put("peerId", m.peerId);
        v.put("fromId", m.fromId);
        v.put("topicId", m.topicId);
        v.put("messageId", m.messageId);
        v.put("date", m.date);
        v.put("flags", m.flags);
        v.put("editDate", m.editDate);
        v.put("views", m.views);
        v.put("fwdFlags", m.fwdFlags);
        v.put("fwdFromId", m.fwdFromId);
        v.put("fwdName", m.fwdName);
        v.put("fwdDate", m.fwdDate);
        v.put("fwdPostAuthor", m.fwdPostAuthor);
        v.put("postAuthor", m.postAuthor);
        v.put("replyFlags", m.replyFlags);
        v.put("replyMessageId", m.replyMessageId);
        v.put("replyPeerId", m.replyPeerId);
        v.put("replyTopId", m.replyTopId);
        v.put("replyForumTopic", m.replyForumTopic ? 1 : 0);
        v.put("entityCreateDate", m.entityCreateDate);
        v.put("text", m.text);
        v.put("textEntities", m.textEntities);
        v.put("mediaPath", m.mediaPath);
        v.put("hqThumbPath", m.hqThumbPath);
        v.put("documentType", m.documentType);
        v.put("documentSerialized", m.documentSerialized);
        v.put("thumbsSerialized", m.thumbsSerialized);
        v.put("documentAttributesSerialized", m.documentAttributesSerialized);
        v.put("mimeType", m.mimeType);
        return v;
    }

    private static <T extends AyuMessageBase> T read(Cursor c, T m) {
        m.fakeId = c.getLong(c.getColumnIndexOrThrow("fakeId"));
        m.userId = c.getLong(c.getColumnIndexOrThrow("userId"));
        m.dialogId = c.getLong(c.getColumnIndexOrThrow("dialogId"));
        m.groupedId = c.getLong(c.getColumnIndexOrThrow("groupedId"));
        m.peerId = c.getLong(c.getColumnIndexOrThrow("peerId"));
        m.fromId = c.getLong(c.getColumnIndexOrThrow("fromId"));
        m.topicId = c.getLong(c.getColumnIndexOrThrow("topicId"));
        m.messageId = c.getInt(c.getColumnIndexOrThrow("messageId"));
        m.date = c.getInt(c.getColumnIndexOrThrow("date"));
        m.flags = c.getInt(c.getColumnIndexOrThrow("flags"));
        m.editDate = c.getInt(c.getColumnIndexOrThrow("editDate"));
        m.views = c.getInt(c.getColumnIndexOrThrow("views"));
        m.fwdFlags = c.getInt(c.getColumnIndexOrThrow("fwdFlags"));
        m.fwdFromId = c.getLong(c.getColumnIndexOrThrow("fwdFromId"));
        m.fwdName = c.getString(c.getColumnIndexOrThrow("fwdName"));
        m.fwdDate = c.getInt(c.getColumnIndexOrThrow("fwdDate"));
        m.fwdPostAuthor = c.getString(c.getColumnIndexOrThrow("fwdPostAuthor"));
        final int postAuthorColumn = c.getColumnIndex("postAuthor");
        m.postAuthor = postAuthorColumn >= 0 ? c.getString(postAuthorColumn) : null;
        m.replyFlags = c.getInt(c.getColumnIndexOrThrow("replyFlags"));
        m.replyMessageId = c.getInt(c.getColumnIndexOrThrow("replyMessageId"));
        m.replyPeerId = c.getLong(c.getColumnIndexOrThrow("replyPeerId"));
        m.replyTopId = c.getInt(c.getColumnIndexOrThrow("replyTopId"));
        m.replyForumTopic = c.getInt(c.getColumnIndexOrThrow("replyForumTopic")) != 0;
        m.entityCreateDate = c.getInt(c.getColumnIndexOrThrow("entityCreateDate"));
        m.text = c.getString(c.getColumnIndexOrThrow("text"));
        m.textEntities = c.getBlob(c.getColumnIndexOrThrow("textEntities"));
        m.mediaPath = c.getString(c.getColumnIndexOrThrow("mediaPath"));
        m.hqThumbPath = c.getString(c.getColumnIndexOrThrow("hqThumbPath"));
        m.documentType = c.getInt(c.getColumnIndexOrThrow("documentType"));
        m.documentSerialized = c.getBlob(c.getColumnIndexOrThrow("documentSerialized"));
        m.thumbsSerialized = c.getBlob(c.getColumnIndexOrThrow("thumbsSerialized"));
        m.documentAttributesSerialized = c.getBlob(c.getColumnIndexOrThrow("documentAttributesSerialized"));
        m.mimeType = c.getString(c.getColumnIndexOrThrow("mimeType"));
        return m;
    }
}
