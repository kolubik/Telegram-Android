package com.radolyn.ayugram.ui;

import android.app.Dialog;
import android.content.Context;
import android.graphics.Outline;
import android.graphics.SurfaceTexture;
import android.media.MediaPlayer;
import android.os.Bundle;
import android.view.Gravity;
import android.view.Surface;
import android.view.TextureView;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.FileLog;

import java.io.File;

/**
 * Plays a kept round video in a circle over the screen. Telegram's own round player is tied to
 * the open chat, which the archive is not, so this one stands alone: tap the circle to pause or
 * replay, tap outside or press back to close.
 */
final class AyuRoundPlayer extends Dialog {

    private final File file;
    private MediaPlayer player;
    private Surface surface;
    private boolean prepared;
    private boolean completed;

    AyuRoundPlayer(Context context, File file) {
        super(context, android.R.style.Theme_Translucent_NoTitleBar);
        this.file = file;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        final Window window = getWindow();
        if (window != null) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        }

        final FrameLayout root = new FrameLayout(getContext());
        root.setBackgroundColor(0xcc000000);
        root.setOnClickListener(v -> dismiss());

        final int size = (int) (Math.min(AndroidUtilities.displaySize.x, AndroidUtilities.displaySize.y) * 0.82f);
        final TextureView texture = new TextureView(getContext());
        texture.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), view.getWidth() / 2f);
            }
        });
        texture.setClipToOutline(true);
        texture.setOnClickListener(v -> togglePlayback());
        texture.setSurfaceTextureListener(new TextureView.SurfaceTextureListener() {
            @Override
            public void onSurfaceTextureAvailable(SurfaceTexture surfaceTexture, int width, int height) {
                start(surfaceTexture);
            }

            @Override
            public void onSurfaceTextureSizeChanged(SurfaceTexture surfaceTexture, int width, int height) {
            }

            @Override
            public boolean onSurfaceTextureDestroyed(SurfaceTexture surfaceTexture) {
                release();
                return true;
            }

            @Override
            public void onSurfaceTextureUpdated(SurfaceTexture surfaceTexture) {
            }
        });
        root.addView(texture, new FrameLayout.LayoutParams(size, size, Gravity.CENTER));
        setContentView(root);
        setOnDismissListener(d -> release());
    }

    private void start(SurfaceTexture surfaceTexture) {
        try {
            surface = new Surface(surfaceTexture);
            player = new MediaPlayer();
            player.setSurface(surface);
            player.setDataSource(file.getAbsolutePath());
            player.setOnPreparedListener(mp -> {
                prepared = true;
                mp.start();
            });
            player.setOnCompletionListener(mp -> completed = true);
            player.setOnErrorListener((mp, what, extra) -> {
                FileLog.e("AyuGram: round player error " + what + "/" + extra);
                dismiss();
                return true;
            });
            player.prepareAsync();
        } catch (Exception e) {
            FileLog.e("AyuGram: cannot play kept round video", e);
            dismiss();
        }
    }

    private void togglePlayback() {
        final MediaPlayer mp = player;
        if (mp == null || !prepared) {
            return;
        }
        if (completed) {
            completed = false;
            mp.seekTo(0);
            mp.start();
        } else if (mp.isPlaying()) {
            mp.pause();
        } else {
            mp.start();
        }
    }

    private void release() {
        if (player != null) {
            try {
                player.release();
            } catch (Exception ignore) {
            }
            player = null;
        }
        if (surface != null) {
            surface.release();
            surface = null;
        }
        prepared = false;
    }
}
