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
import com.radolyn.ayugram.database.AyuStore;
import com.radolyn.ayugram.database.DeletedMessage;
import com.radolyn.ayugram.database.DeletedMessageFull;
import com.radolyn.ayugram.history.AyuMessageUtils;
import com.radolyn.ayugram.utils.AyuArchiveLayout;
import com.radolyn.ayugram.utils.AyuStorage;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ChatObject;
import org.telegram.messenger.DialogObject;
import org.telegram.messenger.ImageLocation;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessagesController;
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
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.RecyclerListView;
import org.telegram.ui.Components.SizeNotifierFrameLayout;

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
 * Without this screen kept messages can only be found by scrolling the chat they
 * came from and noticing the mark, which also makes it impossible to tell "it
 * saved nothing" from "nobody has deleted anything yet".
 */
public class AyuSavedActivity extends BaseFragment {

    private static final int SEARCH_ITEM = 1;
    private static final int CLEAR_ITEM = 2;
    private static final int FILTER_ITEM = 3;
    private static final int FILTER_ALL = 10;
    private static final int FILTER_MINE = 11;
    private static final int FILTER_THEIRS = 12;

    private static final int VIEW_LIST = 0;
    private static final int VIEW_DAY = 1;
    private static final int VIEW_BUBBLE = 2;
    private static final int VIEW_NOTE = 3;

    /** How many kept messages one chat shows, newest first from the store. */
    private static final int CHAT_LIMIT = 500;

    /** 0 on the root screen, a chat's id when showing one chat. */
    private final long dialogId;

    private RecyclerListView listView;
    private Adapter adapter;
    private TextView emptyView;
    private String query;
    private AyuArchiveLayout.Filter filter = AyuArchiveLayout.Filter.ALL;

    private final List<AyuStore.SavedDialog> dialogs = new ArrayList<>();
    /** Root search results, newest first. */
    private final List<DeletedMessageFull> messages = new ArrayList<>();
    /** One chat's messages, oldest first, after the side filter. */
    private final List<DeletedMessageFull> chatMessages = new ArrayList<>();
    private final List<Boolean> chatOutgoing = new ArrayList<>();
    private final List<AyuArchiveLayout.Row> rows = new ArrayList<>();

    public AyuSavedActivity() {
        this(0);
    }

    public AyuSavedActivity(long dialogId) {
        this.dialogId = dialogId;
    }

    private boolean isChatMode() {
        return dialogId != 0;
    }

    @Override
    public View createView(Context context) {
        actionBar.setBackButtonImage(R.drawable.ic_ab_back);
        actionBar.setAllowOverlayTitle(true);
        actionBar.setTitle(isChatMode()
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
                }
            }
        });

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
            final ActionBarMenuItem more = menu.addItem(FILTER_ITEM, R.drawable.ic_ab_other);
            more.addSubItem(FILTER_ALL, R.drawable.msg_select, LocaleController.getString(R.string.AyuFilterAll));
            more.addSubItem(FILTER_MINE, R.drawable.msg_forward, LocaleController.getString(R.string.AyuFilterMine));
            more.addSubItem(FILTER_THEIRS, R.drawable.msg_forward, LocaleController.getString(R.string.AyuFilterTheirs));
            more.addSubItem(CLEAR_ITEM, R.drawable.msg_delete, LocaleController.getString(R.string.AyuForgetChat));
        } else {
            menu.addItem(CLEAR_ITEM, R.drawable.msg_delete);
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
        final LinearLayoutManager layoutManager = new LinearLayoutManager(context);
        // A conversation reads from the bottom: the latest kept message sits above the edge.
        layoutManager.setStackFromEnd(isChatMode());
        listView.setLayoutManager(layoutManager);
        listView.setAdapter(adapter);
        listView.setClipToPadding(false);
        if (isChatMode()) {
            listView.setPadding(0, dp(4), 0, dp(12));
        }
        listView.setOnItemClickListener((view, position) -> onItemClick(position));
        listView.setOnItemLongClickListener((view, position) -> onItemLongClick(position));
        root.addView(listView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));

        fragmentView = root;
        load();
        return fragmentView;
    }

    private void setFilter(AyuArchiveLayout.Filter value) {
        if (filter == value) {
            return;
        }
        filter = value;
        load();
    }

    /** Reads the store off the main thread; a big store would stall the open. */
    private void load() {
        final String currentQuery = query;
        final AyuArchiveLayout.Filter currentFilter = filter;
        final long userId = UserConfig.getInstance(currentAccount).getClientUserId();
        final boolean chatMode = isChatMode();
        Utilities.globalQueue.postRunnable(() -> {
            final List<AyuStore.SavedDialog> loadedDialogs = new ArrayList<>();
            final List<DeletedMessageFull> loadedMessages = new ArrayList<>();
            final List<DeletedMessageFull> loadedChat = new ArrayList<>();
            final List<Boolean> loadedOutgoing = new ArrayList<>();
            final List<AyuArchiveLayout.Row> loadedRows = new ArrayList<>();
            try {
                final boolean searching = !TextUtils.isEmpty(currentQuery);
                if (chatMode) {
                    final List<DeletedMessageFull> newestFirst =
                            AyuStore.get().getSaved(userId, dialogId, currentQuery, CHAT_LIMIT, 0);
                    Collections.reverse(newestFirst);
                    final List<AyuArchiveLayout.Entry> entries = new ArrayList<>();
                    for (DeletedMessageFull full : newestFirst) {
                        final DeletedMessage m = full.message;
                        if (m == null) {
                            continue;
                        }
                        final boolean out = AyuArchiveLayout.isOutgoing(m.flags, m.fromId, userId);
                        if (!AyuArchiveLayout.passes(currentFilter, out)) {
                            continue;
                        }
                        loadedChat.add(full);
                        loadedOutgoing.add(out);
                        entries.add(new AyuArchiveLayout.Entry(m.fromId, out, messageDate(m)));
                    }
                    loadedRows.addAll(AyuArchiveLayout.layout(entries, TimeZone.getDefault()));
                } else if (!searching) {
                    loadedDialogs.addAll(AyuStore.get().getSavedDialogs(userId));
                } else {
                    loadedMessages.addAll(AyuStore.get().getSaved(userId, 0, currentQuery, 300, 0));
                }
            } catch (Exception e) {
                org.telegram.messenger.FileLog.e("AyuGram: reading the saved list", e);
            }
            AndroidUtilities.runOnUIThread(() -> {
                if (isFinishing() || !TextUtils.equals(currentQuery, query) || currentFilter != filter) {
                    return;
                }
                dialogs.clear();
                dialogs.addAll(loadedDialogs);
                messages.clear();
                messages.addAll(loadedMessages);
                chatMessages.clear();
                chatMessages.addAll(loadedChat);
                chatOutgoing.clear();
                chatOutgoing.addAll(loadedOutgoing);
                rows.clear();
                rows.addAll(loadedRows);
                adapter.notifyDataSetChanged();
                if (chatMode) {
                    actionBar.setSubtitle(LocaleController.formatPluralString("messages", chatMessages.size())
                            + (currentFilter == AyuArchiveLayout.Filter.ALL ? "" : " · " + filterName(currentFilter)));
                    if (!rows.isEmpty()) {
                        listView.scrollToPosition(adapter.getItemCount() - 1);
                    }
                }
                final boolean empty = chatMode
                        ? chatMessages.isEmpty()
                        : dialogs.isEmpty() && messages.isEmpty();
                emptyView.setText(LocaleController.getString(
                        TextUtils.isEmpty(currentQuery) && currentFilter == AyuArchiveLayout.Filter.ALL
                                ? R.string.AyuSavedEmpty : R.string.NoResult));
                emptyView.setVisibility(empty ? View.VISIBLE : View.GONE);
            });
        });
    }

    private static int messageDate(DeletedMessage m) {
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

    /** The kept message at a list position, or null for headers and chat rows. */
    private DeletedMessageFull messageAt(int position) {
        if (isChatMode()) {
            final int rowIndex = position - 1;
            if (rowIndex < 0 || rowIndex >= rows.size()) {
                return null;
            }
            final AyuArchiveLayout.Row row = rows.get(rowIndex);
            return row.type == AyuArchiveLayout.Row.MESSAGE ? chatMessages.get(row.index) : null;
        }
        if (!dialogs.isEmpty() || position < 0 || position >= messages.size()) {
            return null;
        }
        return messages.get(position);
    }

    private void onItemClick(int position) {
        if (!isChatMode() && !dialogs.isEmpty()) {
            if (position >= 0 && position < dialogs.size()) {
                presentFragment(new AyuSavedActivity(dialogs.get(position).dialogId));
            }
            return;
        }
        final DeletedMessageFull full = messageAt(position);
        if (full != null) {
            openInChat(full);
        }
    }

    /** Opens the chat at the kept message; the chat puts the copy back itself. */
    private void openInChat(DeletedMessageFull full) {
        if (full == null || full.message == null) {
            return;
        }
        final long id = full.message.dialogId;
        final android.os.Bundle args = new android.os.Bundle();
        if (DialogObject.isUserDialog(id)) {
            args.putLong("user_id", id);
        } else {
            args.putLong("chat_id", -id);
        }
        args.putInt("message_id", full.message.messageId);
        if (MessagesController.getInstance(currentAccount).checkCanOpenChat(args, this)) {
            presentFragment(new ChatActivity(args));
        }
    }

    private boolean onItemLongClick(int position) {
        if (!isChatMode() && !dialogs.isEmpty()) {
            if (position >= 0 && position < dialogs.size()) {
                askToForget(dialogs.get(position).dialogId);
                return true;
            }
            return false;
        }
        final DeletedMessageFull full = messageAt(position);
        if (full != null) {
            askToForgetMessage(full);
            return true;
        }
        return false;
    }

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

    private void askToForgetMessage(DeletedMessageFull full) {
        if (getParentActivity() == null || full == null || full.message == null) {
            return;
        }
        new AlertDialog.Builder(getParentActivity())
                .setMessage(LocaleController.getString(R.string.AyuForgetMessageInfo))
                .setPositiveButton(LocaleController.getString(R.string.Delete), (d, w) -> {
                    final long userId = UserConfig.getInstance(currentAccount).getClientUserId();
                    final String path = full.message.mediaPath;
                    Utilities.globalQueue.postRunnable(() -> {
                        AyuStore.get().deleteDeleted(userId, full.message.dialogId, full.message.messageId);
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
    private String authorName(DeletedMessage m, boolean out) {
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
    private String forwardLine(DeletedMessage m) {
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

    private static String mediaName(DeletedMessage m) {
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
                ((ServiceCell) holder.itemView).setText(LocaleController.getString(R.string.AyuArchiveNote), true);
            } else if (type == VIEW_DAY) {
                final AyuArchiveLayout.Row row = rows.get(position - 1);
                ((ServiceCell) holder.itemView).setText(LocaleController.formatDateChat(row.date), false);
            } else if (type == VIEW_BUBBLE) {
                final AyuArchiveLayout.Row row = rows.get(position - 1);
                ((BubbleCell) holder.itemView).bind(
                        chatMessages.get(row.index), chatOutgoing.get(row.index), row.showAuthor);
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
        private final TextView footer;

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
            bubble.addView(photo, LayoutHelper.createLinear(220, 180, 0, 2, 0, 4));

            media = new TextView(context);
            media.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
            media.setTypeface(AndroidUtilities.bold());
            bubble.addView(media, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 2));

            text = new TextView(context);
            text.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 16);
            text.setTextIsSelectable(false);
            bubble.addView(text, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT));

            footer = new TextView(context);
            footer.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12);
            footer.setSingleLine(true);
            bubble.addView(footer, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT,
                    Gravity.RIGHT, 0, 3, 0, 0));

            addView(bubble, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT,
                    Gravity.LEFT, 10, 2, 10, 2));
        }

        void bind(DeletedMessageFull full, boolean out, boolean showAuthor) {
            final DeletedMessage m = full.message;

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
                media.setText(mediaLabel);
                media.setTextColor(textColor);
            }

            final boolean hasText = !TextUtils.isEmpty(m.text);
            text.setVisibility(hasText ? VISIBLE : GONE);
            if (hasText) {
                text.setText(m.text);
                text.setTextColor(textColor);
            }

            final StringBuilder meta = new StringBuilder();
            if (m.editDate != 0) {
                meta.append(LocaleController.getString(R.string.EditedMessage)).append(' ');
            }
            meta.append(time(messageDate(m)));
            if (m.entityCreateDate != 0) {
                final String deleted = sameDay(m.entityCreateDate, messageDate(m))
                        ? time(m.entityCreateDate)
                        : LocaleController.formatDateAudio(m.entityCreateDate, true);
                meta.append(" · ").append(LocaleController.formatString(R.string.AyuDeletedAt, deleted));
            }
            footer.setText(meta);
            footer.setTextColor(metaColor);
        }
    }

    private static boolean sameDay(int a, int b) {
        final java.util.Calendar first = java.util.Calendar.getInstance();
        first.setTimeInMillis(a * 1000L);
        final java.util.Calendar second = java.util.Calendar.getInstance();
        second.setTimeInMillis(b * 1000L);
        return first.get(java.util.Calendar.YEAR) == second.get(java.util.Calendar.YEAR)
                && first.get(java.util.Calendar.DAY_OF_YEAR) == second.get(java.util.Calendar.DAY_OF_YEAR);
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
            subtitle.setText(LocaleController.formatPluralString("messages", item.count)
                    + (TextUtils.isEmpty(item.lastText) ? "" : " · " + item.lastText));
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
