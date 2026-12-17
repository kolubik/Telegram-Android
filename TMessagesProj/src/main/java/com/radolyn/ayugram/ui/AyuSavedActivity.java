package com.radolyn.ayugram.ui;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.radolyn.ayugram.AyuConstants;
import com.radolyn.ayugram.database.AyuMessageBase;
import com.radolyn.ayugram.database.AyuStore;
import com.radolyn.ayugram.database.DeletedMessage;
import com.radolyn.ayugram.database.DeletedMessageFull;
import com.radolyn.ayugram.database.DeletedMessageReaction;
import com.radolyn.ayugram.database.EditedMessage;
import com.radolyn.ayugram.history.AyuHistoryHook;
import com.radolyn.ayugram.history.AyuMessageUtils;
import com.radolyn.ayugram.messages.AyuSavePreferences;
import com.radolyn.ayugram.utils.AyuArchiveLayout;
import com.radolyn.ayugram.utils.AyuStorage;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ChatObject;
import org.telegram.messenger.DialogObject;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.ImageLocation;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MediaController;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.MessagesStorage;
import org.telegram.messenger.R;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.UserObject;
import org.telegram.messenger.Utilities;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.ActionBarMenu;
import org.telegram.ui.ActionBar.ActionBarMenuItem;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.ChatActivity;
import org.telegram.ui.Components.AvatarDrawable;
import org.telegram.ui.Components.BackupImageView;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.RecyclerListView;
import org.telegram.ui.Components.SizeNotifierFrameLayout;
import org.telegram.ui.PhotoViewer;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.TimeZone;

/**
 * Everything AyuGram has kept: the chats it kept something from, and inside a
 * chat the messages themselves, laid out as the conversation was: yours on the
 * right, the other side's on the left, each run signed with its author.
 *
 * A chat shows either its deleted messages or the earlier versions of its edited
 * ones, a page at a time, older pages loading as the list is scrolled up. Photos,
 * videos, round videos, voice messages and files open from their bubbles.
 */
public class AyuSavedActivity extends BaseFragment {

    private static final int SEARCH_ITEM = 1;
    private static final int CLEAR_ITEM = 2;
    private static final int MORE_ITEM = 3;
    private static final int FILTER_ALL = 10;
    private static final int FILTER_MINE = 11;
    private static final int FILTER_THEIRS = 12;
    private static final int MODE_DELETED = 13;
    private static final int MODE_EDITED = 14;
    private static final int EXPORT_ITEM = 15;
    private static final int EXCLUDE_ITEM = 16;
    private static final int MUTE_ITEM = 17;

    private static final int VIEW_LIST = 0;
    private static final int VIEW_DAY = 1;
    private static final int VIEW_BUBBLE = 2;
    private static final int VIEW_NOTE = 3;

    /** Deleted messages read per page. */
    private static final int PAGE_DELETED = 150;
    /** Edited messages read per page, each with all its versions. */
    private static final int PAGE_EDITED = 40;
    /** Load the next older page once the top is this close. */
    private static final int PRELOAD_ROWS = 4;

    private static final int KIND_DELETED = 0;
    private static final int KIND_VERSION = 1;
    private static final int KIND_CURRENT = 2;

    /** One bubble: a kept row and where it sits in the conversation. */
    private static final class Item {
        final AyuMessageBase message;
        final boolean out;
        final int kind;
        /** 1-based version number for an earlier version. */
        final int version;
        /** Layout date: the message's own date, shared by all versions of one message. */
        final int date;
        /** The message id for versions of an edited message, 0 for deleted ones. */
        final long group;
        /** Reactions the message had when it was deleted; empty for versions. */
        final List<DeletedMessageReaction> reactions;

        Item(AyuMessageBase message, boolean out, int kind, int version, int date, long group) {
            this(message, out, kind, version, date, group, null);
        }

        Item(AyuMessageBase message, boolean out, int kind, int version, int date, long group,
             List<DeletedMessageReaction> reactions) {
            this.message = message;
            this.out = out;
            this.kind = kind;
            this.version = version;
            this.date = date;
            this.group = group;
            this.reactions = reactions != null ? reactions : Collections.emptyList();
        }
    }

    /** 0 on the root screen, a chat's id when showing one chat. */
    private final long dialogId;
    private boolean editedMode;
    /** When not 0, only the versions of this message: the chat's "edit history" item. */
    private final int onlyMessageId;
    private org.telegram.ui.ActionBar.ActionBarMenuSubItem excludeItem;
    private org.telegram.ui.ActionBar.ActionBarMenuSubItem muteItem;

    private RecyclerListView listView;
    private LinearLayoutManager layoutManager;
    private Adapter adapter;
    private TextView emptyView;
    private String query;
    private AyuArchiveLayout.Filter filter = AyuArchiveLayout.Filter.ALL;

    private final List<AyuStore.SavedDialog> dialogs = new ArrayList<>();
    /** Root search results, newest first. */
    private final List<DeletedMessageFull> messages = new ArrayList<>();

    /** One chat: every loaded item, oldest first, before the side filter. */
    private final List<Item> loadedItems = new ArrayList<>();
    /** One chat: the items shown, oldest first. */
    private final List<Item> items = new ArrayList<>();
    private final List<AyuArchiveLayout.Row> rows = new ArrayList<>();
    /** Rows (deleted) or messages (edited) read from the store so far. */
    private int loadedOffset;
    private boolean hasMore;
    private boolean loadingPage;
    /** Bumped on every reload, so a page read for an older query is dropped. */
    private int generation;

    public AyuSavedActivity() {
        this(0, false);
    }

    public AyuSavedActivity(long dialogId) {
        this(dialogId, false);
    }

    public AyuSavedActivity(long dialogId, boolean edited) {
        this(dialogId, edited, 0);
    }

    /** The versions of one message, as opened from the message's menu in the chat. */
    public static AyuSavedActivity editHistory(long dialogId, int messageId) {
        return new AyuSavedActivity(dialogId, true, messageId);
    }

    private AyuSavedActivity(long dialogId, boolean edited, int onlyMessageId) {
        this.dialogId = dialogId;
        this.editedMode = edited || onlyMessageId != 0;
        this.onlyMessageId = onlyMessageId;
    }

    private boolean isChatMode() {
        return dialogId != 0;
    }

    @Override
    public View createView(Context context) {
        actionBar.setBackButtonImage(R.drawable.ic_ab_back);
        actionBar.setAllowOverlayTitle(true);
        actionBar.setTitle(onlyMessageId != 0
                ? LocaleController.getString(R.string.AyuEditHistory)
                : isChatMode()
                ? chatTitle(dialogId)
                : LocaleController.getString(R.string.AyuSaved));
        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override
            public void onItemClick(int id) {
                if (id == -1) {
                    finishFragment();
                } else if (id == CLEAR_ITEM) {
                    if (isChatMode()) {
                        askToForget(dialogId);
                    } else {
                        askToClear();
                    }
                } else if (id == FILTER_ALL) {
                    setFilter(AyuArchiveLayout.Filter.ALL);
                } else if (id == FILTER_MINE) {
                    setFilter(AyuArchiveLayout.Filter.MINE);
                } else if (id == FILTER_THEIRS) {
                    setFilter(AyuArchiveLayout.Filter.THEIRS);
                } else if (id == EXPORT_ITEM) {
                    exportChat();
                } else if (id == EXCLUDE_ITEM) {
                    final boolean excluded = !com.radolyn.ayugram.AyuConfig.isExcluded(dialogId);
                    com.radolyn.ayugram.AyuConfig.setExcluded(dialogId, excluded);
                    updateChatToggles();
                    BulletinFactory.of(AyuSavedActivity.this).createSimpleBulletin(R.raw.info,
                            LocaleController.getString(excluded ? R.string.AyuExcludedOn : R.string.AyuExcludedOff)).show();
                } else if (id == MUTE_ITEM) {
                    final boolean muted = !com.radolyn.ayugram.AyuConfig.isNotifyMuted(dialogId);
                    com.radolyn.ayugram.AyuConfig.setNotifyMuted(dialogId, muted);
                    updateChatToggles();
                    BulletinFactory.of(AyuSavedActivity.this).createSimpleBulletin(R.raw.info,
                            LocaleController.getString(muted ? R.string.AyuMutedOn : R.string.AyuMutedOff)).show();
                } else if (id == MODE_DELETED || id == MODE_EDITED) {
                    final boolean edited = id == MODE_EDITED;
                    if (edited != editedMode) {
                        editedMode = edited;
                        load();
                    }
                }
            }
        });

        if (onlyMessageId == 0) {
            createMenu();
        }

        final FrameLayout root;
        if (isChatMode()) {
            // Drawn over the chat wallpaper, as in the channel's recent actions log.
            final SizeNotifierFrameLayout chatRoot = new SizeNotifierFrameLayout(context);
            chatRoot.setBackgroundImage(Theme.getCachedWallpaper(), Theme.isWallpaperMotion());
            root = chatRoot;
        } else {
            root = new FrameLayout(context);
            root.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundGray));
        }

        emptyView = new TextView(context);
        emptyView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
        emptyView.setGravity(Gravity.CENTER);
        emptyView.setPadding(dp(32), dp(32), dp(32), dp(32));
        emptyView.setTextColor(Theme.getColor(isChatMode()
                ? Theme.key_chat_serviceText
                : Theme.key_windowBackgroundWhiteGrayText));
        emptyView.setText(LocaleController.getString(R.string.AyuSavedEmpty));
        emptyView.setVisibility(View.GONE);
        root.addView(emptyView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));

        adapter = new Adapter();
        listView = new RecyclerListView(context);
        layoutManager = new LinearLayoutManager(context);
        // A conversation reads from the bottom: the latest kept message sits above the edge.
        layoutManager.setStackFromEnd(isChatMode());
        listView.setLayoutManager(layoutManager);
        listView.setAdapter(adapter);
        listView.setClipToPadding(false);
        if (isChatMode()) {
            listView.setPadding(0, dp(4), 0, dp(12));
            listView.addOnScrollListener(new RecyclerView.OnScrollListener() {
                @Override
                public void onScrolled(RecyclerView recyclerView, int dx, int dy) {
                    maybeLoadOlder();
                }
            });
        }
        listView.setOnItemClickListener((view, position) -> onItemClick(position));
        listView.setOnItemLongClickListener((view, position) -> onItemLongClick(position));
        root.addView(listView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));

        fragmentView = root;
        load();
        return fragmentView;
    }

    private void createMenu() {
        final ActionBarMenu menu = actionBar.createMenu();
        final ActionBarMenuItem search = menu.addItem(SEARCH_ITEM, R.drawable.outline_header_search)
                .setIsSearchField(true)
                .setActionBarMenuItemSearchListener(new ActionBarMenuItem.ActionBarMenuItemSearchListener() {
                    @Override
                    public void onSearchCollapse() {
                        query = null;
                        load();
                    }

                    @Override
                    public void onTextChanged(EditText editText) {
                        query = editText.getText().toString();
                        load();
                    }
                });
        search.setSearchFieldHint(LocaleController.getString(R.string.Search));
        if (isChatMode()) {
            final ActionBarMenuItem more = menu.addItem(MORE_ITEM, R.drawable.ic_ab_other);
            more.addSubItem(MODE_DELETED, R.drawable.msg_delete, LocaleController.getString(R.string.AyuModeDeleted));
            more.addSubItem(MODE_EDITED, R.drawable.msg_edit, LocaleController.getString(R.string.AyuModeEdited));
            more.addSubItem(FILTER_ALL, R.drawable.msg_select, LocaleController.getString(R.string.AyuFilterAll));
            more.addSubItem(FILTER_MINE, R.drawable.msg_forward, LocaleController.getString(R.string.AyuFilterMine));
            more.addSubItem(FILTER_THEIRS, R.drawable.msg_forward, LocaleController.getString(R.string.AyuFilterTheirs));
            more.addSubItem(EXPORT_ITEM, R.drawable.msg_share, LocaleController.getString(R.string.AyuExportChat));
            excludeItem = more.addSubItem(EXCLUDE_ITEM, R.drawable.msg_block, "");
            muteItem = more.addSubItem(MUTE_ITEM, R.drawable.msg_mute, "");
            more.addSubItem(CLEAR_ITEM, R.drawable.msg_delete, LocaleController.getString(R.string.AyuForgetChat));
            updateChatToggles();
        } else {
            menu.addItem(CLEAR_ITEM, R.drawable.msg_delete);
        }
    }

    /** The menu's per-chat switches say what tapping them would do now. */
    private void updateChatToggles() {
        if (excludeItem != null) {
            excludeItem.setText(LocaleController.getString(com.radolyn.ayugram.AyuConfig.isExcluded(dialogId)
                    ? R.string.AyuIncludeChat : R.string.AyuExcludeChat));
        }
        if (muteItem != null) {
            muteItem.setText(LocaleController.getString(com.radolyn.ayugram.AyuConfig.isNotifyMuted(dialogId)
                    ? R.string.AyuUnmuteChat : R.string.AyuMuteChat));
        }
    }

    private void setFilter(AyuArchiveLayout.Filter value) {
        if (filter == value) {
            return;
        }
        filter = value;
        if (isChatMode()) {
            // The side filter needs no new read: it runs over what is loaded.
            rebuildRows(false);
        } else {
            load();
        }
    }

    // ------------------------------------------------------------------ loading

    /** Reads the store off the main thread; a big store would stall the open. */
    private void load() {
        if (isChatMode()) {
            generation++;
            loadingPage = false;
            loadedItems.clear();
            loadedOffset = 0;
            hasMore = true;
            loadPage(true);
            return;
        }
        final String currentQuery = query;
        final long userId = UserConfig.getInstance(currentAccount).getClientUserId();
        Utilities.globalQueue.postRunnable(() -> {
            final List<AyuStore.SavedDialog> loadedDialogs = new ArrayList<>();
            final List<DeletedMessageFull> loadedMessages = new ArrayList<>();
            try {
                if (TextUtils.isEmpty(currentQuery)) {
                    loadedDialogs.addAll(AyuStore.get().getSavedDialogs(userId));
                } else {
                    loadedMessages.addAll(AyuStore.get().getSaved(userId, 0, currentQuery, 300, 0));
                }
            } catch (Exception e) {
                FileLog.e("AyuGram: reading the saved list", e);
            }
            AndroidUtilities.runOnUIThread(() -> {
                if (isFinishing() || !TextUtils.equals(currentQuery, query)) {
                    return;
                }
                dialogs.clear();
                dialogs.addAll(loadedDialogs);
                messages.clear();
                messages.addAll(loadedMessages);
                adapter.notifyDataSetChanged();
                emptyView.setText(LocaleController.getString(
                        TextUtils.isEmpty(currentQuery) ? R.string.AyuSavedEmpty : R.string.NoResult));
                emptyView.setVisibility(dialogs.isEmpty() && messages.isEmpty() ? View.VISIBLE : View.GONE);
            });
        });
    }

    private void maybeLoadOlder() {
        if (!hasMore || loadingPage || layoutManager == null) {
            return;
        }
        if (rows.isEmpty()) {
            // The side filter hid the whole page: keep reading until something shows or none is left.
            loadPage(false);
            return;
        }
        final int first = layoutManager.findFirstVisibleItemPosition();
        if (first != RecyclerView.NO_POSITION && first <= PRELOAD_ROWS) {
            loadPage(false);
        }
    }

    /** Reads the next older page of the chat and puts it above what is shown. */
    private void loadPage(boolean first) {
        if (loadingPage || !hasMore) {
            return;
        }
        loadingPage = true;
        final int gen = generation;
        final int offset = loadedOffset;
        final String currentQuery = query;
        final boolean edited = editedMode;
        final int account = currentAccount;
        final long userId = UserConfig.getInstance(account).getClientUserId();
        Utilities.globalQueue.postRunnable(() -> {
            final List<Item> page = new ArrayList<>();
            int read = 0;
            boolean more = false;
            try {
                final int[] counter = new int[1];
                page.addAll(readItems(account, userId, edited, currentQuery, offset,
                        edited ? PAGE_EDITED : PAGE_DELETED, counter));
                read = counter[0];
                more = onlyMessageId == 0 && read == (edited ? PAGE_EDITED : PAGE_DELETED);
            } catch (Exception e) {
                FileLog.e("AyuGram: reading a page of the archive", e);
            }
            final int readCount = read;
            final boolean moreLeft = more;
            AndroidUtilities.runOnUIThread(() -> {
                if (isFinishing() || gen != generation) {
                    return;
                }
                loadingPage = false;
                loadedOffset = offset + readCount;
                hasMore = moreLeft;
                loadedItems.addAll(0, page);
                rebuildRows(!first);
            });
        });
    }

    /**
     * Reads kept items, oldest first: {@code limit} deleted rows, or {@code limit} edited
     * messages with all their versions, starting {@code offset} back from the newest.
     * {@code read[0]} gets how many rows or messages were read, for the next offset.
     */
    private List<Item> readItems(int account, long userId, boolean edited, String currentQuery,
                                 int offset, int limit, int[] read) {
        final List<Item> page = new ArrayList<>();
        if (edited) {
            final List<Integer> ids;
            if (onlyMessageId != 0) {
                ids = new ArrayList<>();
                if (offset == 0) {
                    ids.add(onlyMessageId);
                }
            } else {
                ids = AyuStore.get().getEditedMessageIds(userId, dialogId, currentQuery, limit, offset);
            }
            read[0] = ids.size();
            Collections.reverse(ids);
            for (int id : ids) {
                addVersions(page, account, userId, id);
            }
        } else {
            final List<DeletedMessageFull> newestFirst =
                    AyuStore.get().getSaved(userId, dialogId, currentQuery, limit, offset);
            read[0] = newestFirst.size();
            Collections.reverse(newestFirst);
            for (DeletedMessageFull full : newestFirst) {
                final DeletedMessage m = full.message;
                if (m == null) {
                    continue;
                }
                page.add(new Item(m, AyuArchiveLayout.isOutgoing(m.flags, m.fromId, userId),
                        KIND_DELETED, 0, messageDate(m), 0, full.reactions));
            }
        }
        return page;
    }

    /** The kept versions of one edited message, oldest first, then the one in the chat now. */
    private void addVersions(List<Item> page, int account, long userId, int messageId) {
        final List<EditedMessage> versions = AyuStore.get().getRevisions(userId, dialogId, messageId);
        if (versions.isEmpty()) {
            return;
        }
        final int groupDate = messageDate(versions.get(0));
        for (int i = 0; i < versions.size(); i++) {
            final EditedMessage v = versions.get(i);
            page.add(new Item(v, AyuArchiveLayout.isOutgoing(v.flags, v.fromId, userId),
                    KIND_VERSION, i + 1, groupDate, messageId));
        }
        final EditedMessage current = currentVersion(account, messageId);
        if (current != null) {
            page.add(new Item(current, AyuArchiveLayout.isOutgoing(current.flags, current.fromId, userId),
                    KIND_CURRENT, versions.size() + 1, groupDate, messageId));
        }
    }

    /** The message as Telegram has it now, read from its local database; null when gone. */
    private EditedMessage currentVersion(int account, int messageId) {
        try {
            final TLRPC.Message msg = MessagesStorage.getInstance(account).getMessage(dialogId, messageId);
            if (!(msg instanceof TLRPC.TL_message)) {
                return null;
            }
            final EditedMessage row = new EditedMessage();
            final AyuSavePreferences prefs = new AyuSavePreferences(msg, account, dialogId, 0, messageId, msg.edit_date);
            AyuMessageUtils.map(prefs, row);
            // Points at Telegram's cache file without copying it: this row is never stored.
            AyuMessageUtils.mapMedia(prefs, row, false);
            return row;
        } catch (Exception e) {
            FileLog.e("AyuGram: reading the current version of " + messageId, e);
            return null;
        }
    }

    /**
     * Applies the side filter to what is loaded and lays it out. With {@code keepPosition}
     * the bubble at the top of the screen stays where it is while an older page goes above.
     */
    private void rebuildRows(boolean keepPosition) {
        Item anchor = null;
        int anchorTop = 0;
        if (keepPosition && layoutManager != null) {
            final int first = layoutManager.findFirstVisibleItemPosition();
            for (int p = Math.max(first, 0); p < adapter.getItemCount() && anchor == null; p++) {
                final Item item = itemAt(p);
                if (item != null) {
                    anchor = item;
                    final View view = layoutManager.findViewByPosition(p);
                    anchorTop = view != null ? view.getTop() : 0;
                }
            }
        }

        items.clear();
        final List<AyuArchiveLayout.Entry> entries = new ArrayList<>();
        for (Item item : loadedItems) {
            if (!AyuArchiveLayout.passes(filter, item.out)) {
                continue;
            }
            items.add(item);
            entries.add(new AyuArchiveLayout.Entry(item.message.fromId, item.out, item.date, item.group));
        }
        rows.clear();
        rows.addAll(AyuArchiveLayout.layout(entries, TimeZone.getDefault()));
        adapter.notifyDataSetChanged();

        int count = 0;
        long lastGroup = Long.MIN_VALUE;
        for (Item item : items) {
            if (!editedMode) {
                count++;
            } else if (item.group != lastGroup) {
                count++;
                lastGroup = item.group;
            }
        }
        actionBar.setSubtitle(onlyMessageId != 0 ? chatTitle(dialogId) : LocaleController.getString(editedMode ? R.string.AyuModeEdited : R.string.AyuModeDeleted)
                + " · " + count + (hasMore ? "+" : "")
                + (filter == AyuArchiveLayout.Filter.ALL ? "" : " · " + filterName(filter)));

        if (anchor != null) {
            final int position = positionOf(anchor);
            if (position >= 0) {
                layoutManager.scrollToPositionWithOffset(position, anchorTop);
            }
        } else if (!rows.isEmpty()) {
            listView.scrollToPosition(adapter.getItemCount() - 1);
        }

        final boolean empty = items.isEmpty() && !hasMore;
        emptyView.setText(LocaleController.getString(onlyMessageId != 0
                ? R.string.AyuEditHistoryEmpty
                : TextUtils.isEmpty(query) && filter == AyuArchiveLayout.Filter.ALL
                        ? R.string.AyuSavedEmpty : R.string.NoResult));
        emptyView.setVisibility(empty ? View.VISIBLE : View.GONE);
        // A short first page may not fill the screen, so no scroll would ever ask for more.
        if (keepPosition || items.size() < 20) {
            listView.post(this::maybeLoadOlder);
        }
    }

    private int positionOf(Item item) {
        for (int i = 0; i < rows.size(); i++) {
            final AyuArchiveLayout.Row row = rows.get(i);
            if (row.type == AyuArchiveLayout.Row.MESSAGE && items.get(row.index) == item) {
                return i + 1;
            }
        }
        return -1;
    }

    private static int messageDate(AyuMessageBase m) {
        return m.date != 0 ? m.date : m.entityCreateDate;
    }

    private static String filterName(AyuArchiveLayout.Filter value) {
        if (value == AyuArchiveLayout.Filter.MINE) {
            return LocaleController.getString(R.string.AyuFilterMine);
        }
        if (value == AyuArchiveLayout.Filter.THEIRS) {
            return LocaleController.getString(R.string.AyuFilterTheirs);
        }
        return LocaleController.getString(R.string.AyuFilterAll);
    }

    // ------------------------------------------------------------------ taps

    /** The chat item at a list position, or null for headers. */
    private Item itemAt(int position) {
        final int rowIndex = position - 1;
        if (rowIndex < 0 || rowIndex >= rows.size()) {
            return null;
        }
        final AyuArchiveLayout.Row row = rows.get(rowIndex);
        return row.type == AyuArchiveLayout.Row.MESSAGE ? items.get(row.index) : null;
    }

    private void onItemClick(int position) {
        if (isChatMode()) {
            final Item item = itemAt(position);
            if (item != null) {
                openInChat(item.message.dialogId, item.message.messageId);
            }
            return;
        }
        if (!dialogs.isEmpty()) {
            if (position >= 0 && position < dialogs.size()) {
                final AyuStore.SavedDialog d = dialogs.get(position);
                presentFragment(new AyuSavedActivity(d.dialogId, d.count == 0 && d.editedCount > 0));
            }
            return;
        }
        if (position >= 0 && position < messages.size() && messages.get(position).message != null) {
            final DeletedMessage m = messages.get(position).message;
            openInChat(m.dialogId, m.messageId);
        }
    }

    /** Opens the chat at the message; the chat puts a deleted copy back itself. */
    private void openInChat(long id, int messageId) {
        final android.os.Bundle args = new android.os.Bundle();
        if (DialogObject.isUserDialog(id)) {
            args.putLong("user_id", id);
        } else {
            args.putLong("chat_id", -id);
        }
        args.putInt("message_id", messageId);
        if (MessagesController.getInstance(currentAccount).checkCanOpenChat(args, this)) {
            presentFragment(new ChatActivity(args));
        }
    }

    private boolean onItemLongClick(int position) {
        if (isChatMode()) {
            final Item item = itemAt(position);
            if (item != null && item.kind == KIND_DELETED) {
                askToForgetMessage((DeletedMessage) item.message);
                return true;
            }
            return false;
        }
        if (!dialogs.isEmpty() && position >= 0 && position < dialogs.size()) {
            askToForget(dialogs.get(position).dialogId);
            return true;
        }
        if (position >= 0 && position < messages.size() && messages.get(position).message != null) {
            askToForgetMessage(messages.get(position).message);
            return true;
        }
        return false;
    }

    /**
     * Opens a bubble's media: photos, videos and GIFs in Telegram's viewer, voice messages and
     * music in its player, round videos in a round player, other files in another app.
     */
    private void openMedia(Item item) {
        final AyuMessageBase m = item.message;
        final int kind = AyuMessageUtils.mediaKind(m);
        final File file = TextUtils.isEmpty(m.mediaPath) ? null : new File(m.mediaPath);
        if (file == null || !file.exists()) {
            BulletinFactory.of(this).createErrorBulletin(LocaleController.getString(R.string.AyuFileNotKept)).show();
            return;
        }
        if (getParentActivity() == null) {
            return;
        }
        if (kind == AyuMessageUtils.MEDIA_ROUND) {
            new AyuRoundPlayer(getParentActivity(), file).show();
            return;
        }
        if (kind == AyuMessageUtils.MEDIA_FILE || kind == AyuMessageUtils.MEDIA_STICKER) {
            AndroidUtilities.openForView(file, file.getName(), m.mimeType, getParentActivity(), null, false);
            return;
        }
        final int account = currentAccount;
        Utilities.globalQueue.postRunnable(() -> {
            final MessageObject message = AyuHistoryHook.toViewableMessage(account, m);
            if (message != null) {
                message.checkMediaExistance();
            }
            AndroidUtilities.runOnUIThread(() -> {
                if (message == null || getParentActivity() == null || isFinishing()) {
                    return;
                }
                if (kind == AyuMessageUtils.MEDIA_VOICE || kind == AyuMessageUtils.MEDIA_AUDIO) {
                    final MediaController player = MediaController.getInstance();
                    if (player.isPlayingMessage(message) && !player.isMessagePaused()) {
                        player.pauseMessage(message);
                    } else if (player.playMessage(message)) {
                        BulletinFactory.of(this).createSimpleBulletin(R.raw.ic_download,
                                LocaleController.getString(R.string.AyuPlaying)).show();
                    }
                    return;
                }
                final ArrayList<MessageObject> list = new ArrayList<>();
                list.add(message);
                PhotoViewer.getInstance().setParentActivity(this);
                PhotoViewer.getInstance().openPhoto(list, 0, message.getDialogId(), 0, 0,
                        new PhotoViewer.EmptyPhotoViewerProvider());
            });
        });
    }

    // ------------------------------------------------------------------ export

    /**
     * Writes this chat's archive, in the mode and side filter shown, as a zip with an HTML page
     * and the kept media, then offers it to other apps.
     */
    private void exportChat() {
        if (getParentActivity() == null) {
            return;
        }
        final AlertDialog progress = new AlertDialog(getParentActivity(), AlertDialog.ALERT_TYPE_SPINNER);
        progress.setCanCancel(false);
        progress.show();
        final boolean edited = editedMode;
        final String currentQuery = query;
        final AyuArchiveLayout.Filter currentFilter = filter;
        final int account = currentAccount;
        final long userId = UserConfig.getInstance(account).getClientUserId();
        final String title = chatTitle(dialogId);
        final Context context = getParentActivity().getApplicationContext();
        Utilities.globalQueue.postRunnable(() -> {
            File zip = null;
            Exception failure = null;
            try {
                final List<Item> all = new ArrayList<>();
                for (Item item : readItems(account, userId, edited, currentQuery, 0, 1_000_000, new int[1])) {
                    if (AyuArchiveLayout.passes(currentFilter, item.out)) {
                        all.add(item);
                    }
                }
                zip = writeExport(context, title, edited, all);
            } catch (Exception e) {
                failure = e;
                FileLog.e("AyuGram: export", e);
            }
            final File result = zip;
            final Exception error = failure;
            AndroidUtilities.runOnUIThread(() -> {
                try {
                    progress.dismiss();
                } catch (Exception ignore) {
                }
                if (getParentActivity() == null) {
                    return;
                }
                if (result == null) {
                    BulletinFactory.of(this).createErrorBulletin(LocaleController.formatString(
                            R.string.AyuExportFailed, error != null ? String.valueOf(error.getMessage()) : "?")).show();
                    return;
                }
                com.radolyn.ayugram.utils.AyuFiles.share(getParentActivity(), result, "application/zip",
                        LocaleController.getString(R.string.AyuExportChat));
            });
        });
    }

    private File writeExport(Context context, String title, boolean edited, List<Item> all) throws java.io.IOException {
        final List<AyuArchiveLayout.Entry> layoutEntries = new ArrayList<>();
        for (Item item : all) {
            layoutEntries.add(new AyuArchiveLayout.Entry(item.message.fromId, item.out, item.date, item.group));
        }
        final List<AyuArchiveLayout.Row> layout = AyuArchiveLayout.layout(layoutEntries, TimeZone.getDefault());
        final List<com.radolyn.ayugram.utils.AyuHtmlExport.Entry> html = new ArrayList<>();
        final List<File> media = new ArrayList<>();
        final List<String> mediaNames = new ArrayList<>();
        for (AyuArchiveLayout.Row row : layout) {
            if (row.type == AyuArchiveLayout.Row.DAY) {
                html.add(com.radolyn.ayugram.utils.AyuHtmlExport.Entry.day(LocaleController.formatDateChat(row.date)));
                continue;
            }
            final Item item = all.get(row.index);
            final AyuMessageBase m = item.message;
            String mediaName = null;
            final File file = TextUtils.isEmpty(m.mediaPath) ? null : new File(m.mediaPath);
            if (file != null && file.isFile()) {
                mediaName = media.size() + "_" + com.radolyn.ayugram.utils.AyuHtmlExport.safeFileName(file.getName());
                media.add(file);
                mediaNames.add(mediaName);
            }
            final String reactions = reactionLine(item.reactions);
            String footer = footerText(item);
            if (reactions != null) {
                footer = reactions + "   " + footer;
            }
            html.add(com.radolyn.ayugram.utils.AyuHtmlExport.Entry.bubble(
                    item.out,
                    row.showAuthor ? authorName(m, item.out) : null,
                    forwardLine(m),
                    m.text,
                    mediaName,
                    AyuMessageUtils.mediaKind(m) == AyuMessageUtils.MEDIA_PHOTO,
                    mediaName(m),
                    footer,
                    item.kind == KIND_VERSION));
        }
        final String subtitle = LocaleController.getString(edited ? R.string.AyuModeEdited : R.string.AyuModeDeleted)
                + " · AyuGram · " + LocaleController.formatDateAudio(System.currentTimeMillis() / 1000L, true);
        final String page = com.radolyn.ayugram.utils.AyuHtmlExport.build(title, subtitle, html);

        final String stamp = new java.text.SimpleDateFormat("yyyyMMdd_HHmm", java.util.Locale.US).format(new java.util.Date());
        final File zip = new File(com.radolyn.ayugram.utils.AyuFiles.exportDir(context),
                com.radolyn.ayugram.utils.AyuHtmlExport.safeFileName(title) + "_" + stamp + ".zip");
        try (java.util.zip.ZipOutputStream out = new java.util.zip.ZipOutputStream(
                new java.io.BufferedOutputStream(new java.io.FileOutputStream(zip)))) {
            out.putNextEntry(new java.util.zip.ZipEntry("index.html"));
            out.write(page.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            out.closeEntry();
            for (int i = 0; i < media.size(); i++) {
                com.radolyn.ayugram.utils.AyuFiles.addToZip(out, media.get(i), "media/" + mediaNames.get(i));
            }
        }
        return zip;
    }

    // ------------------------------------------------------------------ forgetting

    private void askToForget(long chatId) {
        if (getParentActivity() == null) {
            return;
        }
        new AlertDialog.Builder(getParentActivity())
                .setTitle(chatTitle(chatId))
                .setMessage(LocaleController.getString(R.string.AyuForgetChatInfo))
                .setPositiveButton(LocaleController.getString(R.string.Delete), (d, w) -> {
                    final long userId = UserConfig.getInstance(currentAccount).getClientUserId();
                    Utilities.globalQueue.postRunnable(() -> {
                        AyuStorage.removeFiles(AyuStore.get().deleteDialog(userId, chatId));
                        AndroidUtilities.runOnUIThread(this::load);
                    });
                })
                .setNegativeButton(LocaleController.getString(R.string.Cancel), null)
                .show();
    }

    private void askToForgetMessage(DeletedMessage message) {
        if (getParentActivity() == null || message == null) {
            return;
        }
        new AlertDialog.Builder(getParentActivity())
                .setMessage(LocaleController.getString(R.string.AyuForgetMessageInfo))
                .setPositiveButton(LocaleController.getString(R.string.Delete), (d, w) -> {
                    final long userId = UserConfig.getInstance(currentAccount).getClientUserId();
                    final String path = message.mediaPath;
                    Utilities.globalQueue.postRunnable(() -> {
                        AyuStore.get().deleteDeleted(userId, message.dialogId, message.messageId);
                        if (path != null) {
                            final List<String> one = new ArrayList<>();
                            one.add(path);
                            AyuStorage.removeFiles(one);
                        }
                        AndroidUtilities.runOnUIThread(this::load);
                    });
                })
                .setNegativeButton(LocaleController.getString(R.string.Cancel), null)
                .show();
    }

    private void askToClear() {
        if (getParentActivity() == null) {
            return;
        }
        new AlertDialog.Builder(getParentActivity())
                .setTitle(LocaleController.getString(R.string.AyuClearSaved))
                .setMessage(LocaleController.getString(R.string.AyuClearSavedInfo))
                .setPositiveButton(LocaleController.getString(R.string.Delete), (d, w) ->
                        Utilities.globalQueue.postRunnable(() -> {
                            AyuStorage.clearEverything();
                            AndroidUtilities.runOnUIThread(this::load);
                        }))
                .setNegativeButton(LocaleController.getString(R.string.Cancel), null)
                .show();
    }

    // ------------------------------------------------------------------ names

    private String chatTitle(long id) {
        if (DialogObject.isUserDialog(id)) {
            final TLRPC.User user = MessagesController.getInstance(currentAccount).getUser(id);
            if (user != null) {
                return org.telegram.messenger.ContactsController.formatName(user.first_name, user.last_name);
            }
        } else {
            final TLRPC.Chat chat = MessagesController.getInstance(currentAccount).getChat(-id);
            if (chat != null) {
                return chat.title;
            }
        }
        return LocaleController.getString(R.string.AyuSaved);
    }

    /**
     * Who wrote the message, as the bubble signs it: "You" for the account, else the user's
     * name and @username, or the channel's title and the post's signature.
     */
    private String authorName(AyuMessageBase m, boolean out) {
        if (out) {
            return LocaleController.getString(R.string.AyuAuthorYou);
        }
        final long id = m.fromId != 0 ? m.fromId : m.dialogId;
        final MessagesController controller = MessagesController.getInstance(currentAccount);
        String line = null;
        if (id > 0) {
            final TLRPC.User user = controller.getUser(id);
            if (user != null) {
                line = AyuArchiveLayout.authorLine(UserObject.getUserName(user),
                        UserObject.getPublicUsername(user), m.postAuthor);
            }
        } else if (id < 0) {
            final TLRPC.Chat chat = controller.getChat(-id);
            if (chat != null) {
                line = AyuArchiveLayout.authorLine(chat.title,
                        ChatObject.getPublicUsername(chat), m.postAuthor);
            }
        }
        if (line == null) {
            line = AyuArchiveLayout.authorLine(
                    LocaleController.formatString(R.string.AyuAuthorUnknown, String.valueOf(Math.abs(id))),
                    null, m.postAuthor);
        }
        return line;
    }

    /** "Forwarded from X" for a forwarded message, else null. */
    private String forwardLine(AyuMessageBase m) {
        String name = m.fwdName;
        if (TextUtils.isEmpty(name) && m.fwdFromId != 0) {
            final MessagesController controller = MessagesController.getInstance(currentAccount);
            if (m.fwdFromId > 0) {
                final TLRPC.User user = controller.getUser(m.fwdFromId);
                name = user != null ? UserObject.getUserName(user) : null;
            } else {
                final TLRPC.Chat chat = controller.getChat(-m.fwdFromId);
                name = chat != null ? chat.title : null;
            }
        }
        if (TextUtils.isEmpty(name)) {
            return m.fwdFlags != 0 || m.fwdFromId != 0 ? LocaleController.getString(R.string.ForwardedFrom) : null;
        }
        if (!TextUtils.isEmpty(m.fwdPostAuthor)) {
            name = name + " (" + m.fwdPostAuthor + ")";
        }
        return LocaleController.getString(R.string.ForwardedFrom) + " " + name;
    }

    private static String mediaName(AyuMessageBase m) {
        switch (AyuMessageUtils.mediaKind(m)) {
            case AyuMessageUtils.MEDIA_PHOTO:
                return LocaleController.getString(R.string.AttachPhoto);
            case AyuMessageUtils.MEDIA_STICKER:
                return LocaleController.getString(R.string.AttachSticker);
            case AyuMessageUtils.MEDIA_VIDEO:
                return LocaleController.getString(R.string.AttachVideo);
            case AyuMessageUtils.MEDIA_ROUND:
                return LocaleController.getString(R.string.AttachRound);
            case AyuMessageUtils.MEDIA_VOICE:
                return LocaleController.getString(R.string.AttachAudio);
            case AyuMessageUtils.MEDIA_AUDIO:
                return LocaleController.getString(R.string.AttachMusic);
            case AyuMessageUtils.MEDIA_GIF:
                return LocaleController.getString(R.string.AttachGif);
            case AyuMessageUtils.MEDIA_FILE:
                return LocaleController.getString(R.string.AttachDocument);
            default:
                return null;
        }
    }

    private static String time(int unixSeconds) {
        return LocaleController.getInstance().getFormatterDay().format(unixSeconds * 1000L);
    }

    /** The time alone when it falls on {@code sameDayAs}'s day, else a date with it. */
    private static String when(int unixSeconds, int sameDayAs) {
        return sameDay(unixSeconds, sameDayAs)
                ? time(unixSeconds)
                : LocaleController.formatDateAudio(unixSeconds, true);
    }

    private static boolean sameDay(int a, int b) {
        final java.util.Calendar first = java.util.Calendar.getInstance();
        first.setTimeInMillis(a * 1000L);
        final java.util.Calendar second = java.util.Calendar.getInstance();
        second.setTimeInMillis(b * 1000L);
        return first.get(java.util.Calendar.YEAR) == second.get(java.util.Calendar.YEAR)
                && first.get(java.util.Calendar.DAY_OF_YEAR) == second.get(java.util.Calendar.DAY_OF_YEAR);
    }

    // ------------------------------------------------------------------ list

    private class Adapter extends RecyclerListView.SelectionAdapter {

        @Override
        public boolean isEnabled(RecyclerView.ViewHolder holder) {
            final int type = holder.getItemViewType();
            return type == VIEW_LIST || type == VIEW_BUBBLE;
        }

        @Override
        public int getItemViewType(int position) {
            if (!isChatMode()) {
                return VIEW_LIST;
            }
            if (position == 0) {
                return VIEW_NOTE;
            }
            return rows.get(position - 1).type == AyuArchiveLayout.Row.DAY ? VIEW_DAY : VIEW_BUBBLE;
        }

        @Override
        public RecyclerView.ViewHolder onCreateViewHolder(ViewGroup parent, int viewType) {
            final View view;
            if (viewType == VIEW_DAY || viewType == VIEW_NOTE) {
                view = new ServiceCell(parent.getContext());
            } else if (viewType == VIEW_BUBBLE) {
                view = new BubbleCell(parent.getContext());
            } else {
                view = new SavedCell(parent.getContext());
            }
            view.setLayoutParams(new RecyclerView.LayoutParams(
                    RecyclerView.LayoutParams.MATCH_PARENT,
                    RecyclerView.LayoutParams.WRAP_CONTENT));
            return new RecyclerListView.Holder(view);
        }

        @Override
        public void onBindViewHolder(RecyclerView.ViewHolder holder, int position) {
            final int type = holder.getItemViewType();
            if (type == VIEW_NOTE) {
                ((ServiceCell) holder.itemView).setText(LocaleController.getString(hasMore
                        ? R.string.AyuLoadingOlder
                        : editedMode ? R.string.AyuArchiveEditedNote : R.string.AyuArchiveNote), true);
            } else if (type == VIEW_DAY) {
                final AyuArchiveLayout.Row row = rows.get(position - 1);
                ((ServiceCell) holder.itemView).setText(LocaleController.formatDateChat(row.date), false);
            } else if (type == VIEW_BUBBLE) {
                final AyuArchiveLayout.Row row = rows.get(position - 1);
                ((BubbleCell) holder.itemView).bind(items.get(row.index), row.showAuthor);
            } else {
                final SavedCell cell = (SavedCell) holder.itemView;
                if (!dialogs.isEmpty()) {
                    cell.bindDialog(dialogs.get(position), position < dialogs.size() - 1);
                } else {
                    cell.bindMessage(messages.get(position), position < messages.size() - 1);
                }
            }
        }

        @Override
        public int getItemCount() {
            if (isChatMode()) {
                return rows.isEmpty() ? 0 : rows.size() + 1;
            }
            return dialogs.isEmpty() ? messages.size() : dialogs.size();
        }
    }

    /** A centred pill over the wallpaper: a day header or the note at the top. */
    private static class ServiceCell extends FrameLayout {

        private final TextView text;

        ServiceCell(Context context) {
            super(context);
            text = new TextView(context);
            text.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13);
            text.setTypeface(AndroidUtilities.bold());
            text.setTextColor(Theme.getColor(Theme.key_chat_serviceText));
            text.setGravity(Gravity.CENTER);
            text.setPadding(dp(10), dp(4), dp(10), dp(5));
            final GradientDrawable background = new GradientDrawable();
            background.setCornerRadius(dp(13));
            background.setColor(Theme.getColor(Theme.key_chat_serviceBackground));
            text.setBackground(background);
            addView(text, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT,
                    Gravity.CENTER_HORIZONTAL, 32, 8, 32, 6));
        }

        void setText(CharSequence value, boolean note) {
            text.setText(value);
            text.setTypeface(note ? null : AndroidUtilities.bold());
            text.setTextSize(TypedValue.COMPLEX_UNIT_DIP, note ? 12 : 13);
        }
    }

    /** The bubble's width stops at four fifths of the screen, as in a chat. */
    private static class BubbleLayout extends LinearLayout {

        BubbleLayout(Context context) {
            super(context);
            setOrientation(VERTICAL);
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            final int available = MeasureSpec.getSize(widthMeasureSpec);
            final int max = Math.min(available, Math.max(dp(160), (int) (available * 0.8f)));
            super.onMeasure(MeasureSpec.makeMeasureSpec(max, MeasureSpec.AT_MOST), heightMeasureSpec);
        }
    }

    /** One kept message as a chat bubble on its author's side. */
    private class BubbleCell extends FrameLayout {

        private final BubbleLayout bubble;
        private final GradientDrawable bubbleBackground = new GradientDrawable();
        private final TextView author;
        private final TextView forward;
        private final BackupImageView photo;
        private final TextView media;
        private final TextView text;
        private final TextView reactions;
        private final TextView footer;
        private Item item;

        BubbleCell(Context context) {
            super(context);
            bubble = new BubbleLayout(context);
            bubble.setPadding(dp(11), dp(7), dp(11), dp(6));
            bubble.setBackground(bubbleBackground);

            author = new TextView(context);
            author.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
            author.setTypeface(AndroidUtilities.bold());
            author.setSingleLine(true);
            author.setEllipsize(TextUtils.TruncateAt.END);
            bubble.addView(author, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 2));

            forward = new TextView(context);
            forward.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13);
            forward.setSingleLine(true);
            forward.setEllipsize(TextUtils.TruncateAt.END);
            bubble.addView(forward, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 2));

            photo = new BackupImageView(context);
            photo.setRoundRadius(dp(10));
            photo.setOnClickListener(v -> {
                if (item != null) {
                    openMedia(item);
                }
            });
            bubble.addView(photo, LayoutHelper.createLinear(220, 180, 0, 2, 0, 4));

            media = new TextView(context);
            media.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
            media.setTypeface(AndroidUtilities.bold());
            media.setPadding(0, dp(2), dp(4), dp(2));
            media.setOnClickListener(v -> {
                if (item != null) {
                    openMedia(item);
                }
            });
            bubble.addView(media, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 2));

            text = new TextView(context);
            text.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 16);
            bubble.addView(text, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT));

            reactions = new TextView(context);
            reactions.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
            bubble.addView(reactions, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, 0, 4, 0, 0));

            footer = new TextView(context);
            footer.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12);
            footer.setSingleLine(true);
            bubble.addView(footer, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT,
                    Gravity.RIGHT, 0, 3, 0, 0));

            addView(bubble, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT,
                    Gravity.LEFT, 10, 2, 10, 2));
        }

        void bind(Item item, boolean showAuthor) {
            this.item = item;
            final AyuMessageBase m = item.message;
            final boolean out = item.out;

            final FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) bubble.getLayoutParams();
            params.gravity = out ? Gravity.RIGHT : Gravity.LEFT;
            params.topMargin = showAuthor ? dp(6) : dp(2);
            bubble.setLayoutParams(params);

            final float big = dp(17);
            final float small = dp(6);
            // As in a chat: the bottom corner on the author's side is the tail, and later
            // bubbles of a run tuck in their top corner on that side too.
            bubbleBackground.setCornerRadii(out
                    ? new float[]{big, big, showAuthor ? big : small, showAuthor ? big : small, small, small, big, big}
                    : new float[]{showAuthor ? big : small, showAuthor ? big : small, big, big, big, big, small, small});
            bubbleBackground.setColor(Theme.getColor(out ? Theme.key_chat_outBubble : Theme.key_chat_inBubble));
            // Earlier versions are faded a little, so the current one reads as the answer.
            bubble.setAlpha(item.kind == KIND_VERSION ? 0.82f : 1f);

            final int textColor = Theme.getColor(out ? Theme.key_chat_messageTextOut : Theme.key_chat_messageTextIn);
            final int metaColor = Theme.getColor(out ? Theme.key_chat_outTimeText : Theme.key_chat_inTimeText);

            author.setVisibility(showAuthor ? VISIBLE : GONE);
            if (showAuthor) {
                author.setText(authorName(m, out));
                author.setTextColor(out
                        ? Theme.getColor(Theme.key_chat_outForwardedNameText)
                        : Theme.getColor(Theme.keys_avatar_nameInMessage[AvatarDrawable.getColorIndex(
                                m.fromId != 0 ? m.fromId : m.dialogId)]));
            }

            final String forwarded = forwardLine(m);
            forward.setVisibility(forwarded != null ? VISIBLE : GONE);
            if (forwarded != null) {
                forward.setText(forwarded);
                forward.setTextColor(Theme.getColor(out ? Theme.key_chat_outForwardedNameText : Theme.key_chat_inForwardedNameText));
            }

            final boolean hasPhoto = m.documentType == AyuConstants.DOCUMENT_TYPE_PHOTO
                    && !TextUtils.isEmpty(m.mediaPath) && new File(m.mediaPath).exists();
            photo.setVisibility(hasPhoto ? VISIBLE : GONE);
            if (hasPhoto) {
                photo.setImage(ImageLocation.getForPath(m.mediaPath), "220_180", (android.graphics.drawable.Drawable) null, null);
            }

            final String mediaLabel = hasPhoto ? null : mediaName(m);
            media.setVisibility(mediaLabel != null ? VISIBLE : GONE);
            if (mediaLabel != null) {
                final boolean kept = !TextUtils.isEmpty(m.mediaPath) && new File(m.mediaPath).exists();
                // A play mark says the media can be opened; without a kept file there is none.
                media.setText(kept ? "▶ " + mediaLabel : mediaLabel);
                media.setTextColor(kept
                        ? Theme.getColor(out ? Theme.key_chat_outForwardedNameText : Theme.key_chat_inForwardedNameText)
                        : textColor);
                media.setClickable(kept);
            }

            final boolean hasText = !TextUtils.isEmpty(m.text);
            text.setVisibility(hasText ? VISIBLE : GONE);
            if (hasText) {
                text.setText(m.text);
                text.setTextColor(textColor);
            }

            final String reactionLine = reactionLine(item.reactions);
            reactions.setVisibility(reactionLine != null ? VISIBLE : GONE);
            if (reactionLine != null) {
                reactions.setText(reactionLine);
                reactions.setTextColor(textColor);
            }

            footer.setText(footerText(item));
            footer.setTextColor(metaColor);
        }
    }

    /**
     * The reactions a deleted message had, as "❤ 3  👍 1". A custom emoji shows as a star:
     * drawing it would need its sticker set, which may be gone with the message. Null when none.
     */
    private static String reactionLine(List<DeletedMessageReaction> list) {
        if (list == null || list.isEmpty()) {
            return null;
        }
        final StringBuilder line = new StringBuilder();
        for (DeletedMessageReaction r : list) {
            if (line.length() > 0) {
                line.append("   ");
            }
            line.append(r.isCustom || TextUtils.isEmpty(r.emoticon) ? "★" : r.emoticon);
            if (r.count > 1 || !r.selfSelected) {
                line.append(' ').append(r.count);
            }
            if (r.selfSelected) {
                line.append(" ✓");
            }
        }
        return line.toString();
    }

    /** Time, edit mark and what happened to the message: deleted, or which version it is. */
    private static String footerText(Item item) {
        final AyuMessageBase m = item.message;
        final StringBuilder meta = new StringBuilder();
        if (item.kind == KIND_VERSION) {
            // A version is caught when the next edit arrives: it was shown until then.
            meta.append(LocaleController.formatString(R.string.AyuVersionUntil, item.version,
                    m.entityCreateDate != 0 ? when(m.entityCreateDate, item.date) : "?"));
            return meta.toString();
        }
        if (item.kind == KIND_CURRENT) {
            meta.append(LocaleController.getString(R.string.AyuVersionNow));
            if (m.editDate != 0) {
                meta.append(" · ").append(LocaleController.getString(R.string.EditedMessage))
                        .append(' ').append(when(m.editDate, item.date));
            }
            return meta.toString();
        }
        if (m.editDate != 0) {
            meta.append(LocaleController.getString(R.string.EditedMessage)).append(' ');
        }
        meta.append(time(messageDate(m)));
        if (m.entityCreateDate != 0) {
            meta.append(" · ").append(LocaleController.formatString(R.string.AyuDeletedAt,
                    when(m.entityCreateDate, messageDate(m))));
        }
        return meta.toString();
    }

    /** A chat line or a search result line: avatar, two lines of text, date, optional preview. */
    private class SavedCell extends FrameLayout {

        private final BackupImageView avatar;
        private final BackupImageView preview;
        private final TextView title;
        private final TextView subtitle;
        private final TextView date;
        private final AvatarDrawable avatarDrawable = new AvatarDrawable();
        private boolean divider;

        SavedCell(Context context) {
            super(context);
            setBackground(Theme.getSelectorDrawable(false));
            setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundWhite));

            avatar = new BackupImageView(context);
            avatar.setRoundRadius(dp(23));
            addView(avatar, LayoutHelper.createFrame(46, 46, Gravity.TOP | Gravity.LEFT, 12, 8, 0, 0));

            title = new TextView(context);
            title.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 16);
            title.setTypeface(AndroidUtilities.bold());
            title.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText));
            title.setLines(1);
            title.setEllipsize(TextUtils.TruncateAt.END);
            addView(title, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT,
                    Gravity.TOP | Gravity.LEFT, 70, 9, 100, 0));

            subtitle = new TextView(context);
            subtitle.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
            subtitle.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText));
            subtitle.setLines(2);
            subtitle.setEllipsize(TextUtils.TruncateAt.END);
            addView(subtitle, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT,
                    Gravity.TOP | Gravity.LEFT, 70, 31, 60, 0));

            date = new TextView(context);
            date.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13);
            date.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText));
            date.setLines(1);
            addView(date, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT,
                    Gravity.TOP | Gravity.RIGHT, 0, 10, 14, 0));

            preview = new BackupImageView(context);
            preview.setRoundRadius(dp(8));
            preview.setVisibility(GONE);
            addView(preview, LayoutHelper.createFrame(42, 42, Gravity.TOP | Gravity.RIGHT, 0, 30, 14, 0));
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(dp(80), MeasureSpec.EXACTLY));
        }

        void bindDialog(AyuStore.SavedDialog item, boolean divider) {
            this.divider = divider;
            title.setText(chatTitle(item.dialogId));
            final StringBuilder line = new StringBuilder();
            if (item.count > 0) {
                line.append(LocaleController.formatString(R.string.AyuDeletedCount, item.count));
            }
            if (item.editedCount > 0) {
                if (line.length() > 0) {
                    line.append(" · ");
                }
                line.append(LocaleController.formatString(R.string.AyuEditedCount, item.editedCount));
            }
            if (!TextUtils.isEmpty(item.lastText)) {
                line.append(" · ").append(item.lastText);
            }
            subtitle.setText(line);
            date.setText(LocaleController.formatDateAudio(item.lastDate, true));
            preview.setVisibility(GONE);
            setAvatar(item.dialogId);
            invalidate();
        }

        /** A search hit across chats: the chat, then who wrote it and what. */
        void bindMessage(DeletedMessageFull full, boolean divider) {
            this.divider = divider;
            final DeletedMessage m = full.message;
            final long selfId = UserConfig.getInstance(currentAccount).getClientUserId();
            final boolean out = AyuArchiveLayout.isOutgoing(m.flags, m.fromId, selfId);
            title.setText(chatTitle(m.dialogId));
            final String body = TextUtils.isEmpty(m.text) ? mediaName(m) : m.text;
            subtitle.setText(authorName(m, out) + ": " + (body == null ? "—" : body));
            date.setText(LocaleController.formatDateAudio(messageDate(m), true));
            setAvatar(m.dialogId);
            bindPreview(m.mediaPath, m.documentType);
            invalidate();
        }

        private void setAvatar(long id) {
            if (DialogObject.isUserDialog(id)) {
                final TLRPC.User user = MessagesController.getInstance(currentAccount).getUser(id);
                avatarDrawable.setInfo(currentAccount, user);
                avatar.setForUserOrChat(user, avatarDrawable);
            } else {
                final TLRPC.Chat chat = MessagesController.getInstance(currentAccount).getChat(-id);
                avatarDrawable.setInfo(currentAccount, chat);
                avatar.setForUserOrChat(chat, avatarDrawable);
            }
        }

        /** Photos get a real thumbnail from the kept file; other media gets none. */
        private void bindPreview(String path, int documentType) {
            if (documentType != AyuConstants.DOCUMENT_TYPE_PHOTO || TextUtils.isEmpty(path) || !new File(path).exists()) {
                preview.setVisibility(GONE);
                return;
            }
            preview.setVisibility(VISIBLE);
            preview.setImage(ImageLocation.getForPath(path), "42_42", (android.graphics.drawable.Drawable) null, null);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            if (divider) {
                canvas.drawLine(dp(70), getHeight() - 1, getWidth(), getHeight() - 1, Theme.dividerPaint);
            }
        }
    }
}
