package com.radolyn.ayugram.ui;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.content.Context;
import android.graphics.Canvas;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.TextView;

import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.radolyn.ayugram.AyuConstants;
import com.radolyn.ayugram.database.AyuStore;
import com.radolyn.ayugram.database.DeletedMessageFull;
import com.radolyn.ayugram.utils.AyuStorage;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.DialogObject;
import org.telegram.messenger.ImageLocation;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.R;
import org.telegram.messenger.UserConfig;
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

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * Everything AyuGram has kept: the chats it kept something from, and inside a
 * chat the messages themselves.
 *
 * Without this screen kept messages can only be found by scrolling the chat they
 * came from and noticing the mark, which also makes it impossible to tell "it
 * saved nothing" from "nobody has deleted anything yet".
 */
public class AyuSavedActivity extends BaseFragment {

    private static final int SEARCH_ITEM = 1;
    private static final int CLEAR_ITEM = 2;

    /** 0 on the root screen, a chat's id when showing one chat. */
    private final long dialogId;

    private RecyclerListView listView;
    private Adapter adapter;
    private TextView emptyView;
    private String query;

    private final List<AyuStore.SavedDialog> dialogs = new ArrayList<>();
    private final List<DeletedMessageFull> messages = new ArrayList<>();

    public AyuSavedActivity() {
        this(0);
    }

    public AyuSavedActivity(long dialogId) {
        this.dialogId = dialogId;
    }

    @Override
    public View createView(Context context) {
        actionBar.setBackButtonImage(R.drawable.ic_ab_back);
        actionBar.setAllowOverlayTitle(true);
        actionBar.setTitle(dialogId == 0
                ? LocaleController.getString(R.string.AyuSaved)
                : chatTitle(dialogId));
        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override
            public void onItemClick(int id) {
                if (id == -1) {
                    finishFragment();
                } else if (id == CLEAR_ITEM) {
                    askToClear();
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
        menu.addItem(CLEAR_ITEM, R.drawable.msg_delete);

        final FrameLayout root = new FrameLayout(context);
        root.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundGray));

        emptyView = new TextView(context);
        emptyView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
        emptyView.setGravity(Gravity.CENTER);
        emptyView.setPadding(dp(32), dp(32), dp(32), dp(32));
        emptyView.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText));
        emptyView.setText(LocaleController.getString(R.string.AyuSavedEmpty));
        emptyView.setVisibility(View.GONE);
        root.addView(emptyView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));

        adapter = new Adapter();
        listView = new RecyclerListView(context);
        listView.setLayoutManager(new LinearLayoutManager(context));
        listView.setAdapter(adapter);
        listView.setOnItemClickListener((view, position) -> onItemClick(position));
        listView.setOnItemLongClickListener((view, position) -> onItemLongClick(position));
        root.addView(listView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));

        fragmentView = root;
        load();
        return fragmentView;
    }

    /** Reads the store off the main thread; a big store would stall the open. */
    private void load() {
        final String currentQuery = query;
        final long userId = UserConfig.getInstance(currentAccount).getClientUserId();
        Utilities.globalQueue.postRunnable(() -> {
            final List<AyuStore.SavedDialog> loadedDialogs = new ArrayList<>();
            final List<DeletedMessageFull> loadedMessages = new ArrayList<>();
            try {
                final boolean searching = !TextUtils.isEmpty(currentQuery);
                if (dialogId == 0 && !searching) {
                    loadedDialogs.addAll(AyuStore.get().getSavedDialogs(userId));
                } else {
                    loadedMessages.addAll(AyuStore.get().getSaved(userId, dialogId, currentQuery, 300, 0));
                }
            } catch (Exception e) {
                org.telegram.messenger.FileLog.e("AyuGram: reading the saved list", e);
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
                final boolean empty = dialogs.isEmpty() && messages.isEmpty();
                emptyView.setText(LocaleController.getString(
                        TextUtils.isEmpty(currentQuery) ? R.string.AyuSavedEmpty : R.string.NoResult));
                emptyView.setVisibility(empty ? View.VISIBLE : View.GONE);
            });
        });
    }

    private void onItemClick(int position) {
        if (!dialogs.isEmpty()) {
            if (position < 0 || position >= dialogs.size()) {
                return;
            }
            presentFragment(new AyuSavedActivity(dialogs.get(position).dialogId));
            return;
        }
        if (position < 0 || position >= messages.size()) {
            return;
        }
        openInChat(messages.get(position));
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
        if (!dialogs.isEmpty() && position >= 0 && position < dialogs.size()) {
            askToForget(dialogs.get(position).dialogId);
            return true;
        }
        if (!messages.isEmpty() && position >= 0 && position < messages.size()) {
            final DeletedMessageFull full = messages.get(position);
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

    // ------------------------------------------------------------------ list

    private class Adapter extends RecyclerListView.SelectionAdapter {

        @Override
        public boolean isEnabled(RecyclerView.ViewHolder holder) {
            return true;
        }

        @Override
        public RecyclerView.ViewHolder onCreateViewHolder(ViewGroup parent, int viewType) {
            return new RecyclerListView.Holder(new SavedCell(parent.getContext()));
        }

        @Override
        public void onBindViewHolder(RecyclerView.ViewHolder holder, int position) {
            final SavedCell cell = (SavedCell) holder.itemView;
            if (!dialogs.isEmpty()) {
                cell.bindDialog(dialogs.get(position), position < dialogs.size() - 1);
            } else {
                cell.bindMessage(messages.get(position), position < messages.size() - 1);
            }
        }

        @Override
        public int getItemCount() {
            return dialogs.isEmpty() ? messages.size() : dialogs.size();
        }
    }

    /** A chat line or a message line: avatar, two lines of text, date, optional preview. */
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

        void bindMessage(DeletedMessageFull full, boolean divider) {
            this.divider = divider;
            final com.radolyn.ayugram.database.DeletedMessage m = full.message;
            title.setText(chatTitle(m.dialogId));
            final String text = m.text;
            subtitle.setText(TextUtils.isEmpty(text) ? mediaName(m.documentType, m.mimeType) : text);
            date.setText(LocaleController.formatDateAudio(m.date != 0 ? m.date : m.entityCreateDate, true));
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

        private String mediaName(int documentType, String mimeType) {
            switch (documentType) {
                case AyuConstants.DOCUMENT_TYPE_PHOTO:
                    return LocaleController.getString(R.string.AttachPhoto);
                case AyuConstants.DOCUMENT_TYPE_STICKER:
                    return LocaleController.getString(R.string.AttachSticker);
                case AyuConstants.DOCUMENT_TYPE_FILE:
                    if (mimeType != null && mimeType.startsWith("video")) {
                        return LocaleController.getString(R.string.AttachVideo);
                    }
                    if (mimeType != null && mimeType.startsWith("audio")) {
                        return LocaleController.getString(R.string.AttachAudio);
                    }
                    return LocaleController.getString(R.string.AttachDocument);
                default:
                    return "—";
            }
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
