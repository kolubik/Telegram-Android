package org.telegram.ui;

import android.content.Context;
import android.text.TextUtils;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.messenger.Utilities;
import org.telegram.utils.settings.SharedSettings;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.Cells.HeaderCell;
import org.telegram.ui.Cells.TextCheckCell;
import org.telegram.ui.Cells.TextInfoPrivacyCell;
import org.telegram.ui.Cells.TextSettingsCell;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.RecyclerListView;
import org.telegram.utils.recorder.round.RoundVideoCameraProbe;
import org.telegram.utils.recorder.round.RoundVideoFrameRatePolicy;
import org.telegram.utils.recorder.round.RoundVideoSession;

import java.util.ArrayList;

/** Camera settings for round videos: presets, quality, smoothness and styling. */
public class RoundVideoSettingsActivity extends BaseFragment {
    private static final int TYPE_HEADER = 0;
    private static final int TYPE_CHECK = 1;
    private static final int TYPE_VALUE = 2;
    private static final int TYPE_INFO = 3;

    private static final int ROW_PRESETS_HEADER = 0;
    private static final int ROW_PRESET = 1;
    private static final int ROW_PRESET_INFO = 2;
    private static final int ROW_QUALITY_HEADER = 3;
    private static final int ROW_OUTPUT_RESOLUTION = 4;
    private static final int ROW_CAMERA_RESOLUTION = 5;
    private static final int ROW_BITRATE = 6;
    private static final int ROW_QUALITY_INFO = 7;
    private static final int ROW_FRAME_RATE_HEADER = 8;
    private static final int ROW_FRAME_RATE = 9;
    private static final int ROW_CAMERA_CHECK = 10;
    private static final int ROW_STABILIZATION = 11;
    private static final int ROW_FRAME_RATE_INFO = 12;
    private static final int ROW_COMPOSITION_HEADER = 13;
    private static final int ROW_COMPOSITION = 14;
    private static final int ROW_COMPOSITION_INFO = 15;
    private static final int ROW_COUNT = 16;

    private static final int[] BITRATES = {
            750_000,
            1_000_000,
            1_200_000,
            2_000_000,
            // For 720 and 1080 output and for 120 fps: below these a round video looks mushy.
            3_000_000,
            4_500_000,
            6_000_000,
            8_000_000
    };

    /** Audio track of a round video, for the size estimate. */
    private static final int AUDIO_BITRATE = 64_000;

    /** A named combination of the settings, applied with one tap. */
    private static final class Preset {
        final int titleResId;
        final RoundVideoSession.OutputResolution output;
        final RoundVideoSession.FrameRate frameRate;
        final int bitrate;

        Preset(
                int titleResId,
                RoundVideoSession.OutputResolution output,
                RoundVideoSession.FrameRate frameRate,
                int bitrate
        ) {
            this.titleResId = titleResId;
            this.output = output;
            this.frameRate = frameRate;
            this.bitrate = bitrate;
        }

        boolean isCurrent() {
            return SharedSettings.roundVideoOutputResolution.get() == output
                    && SharedSettings.roundVideoFrameRate.get() == frameRate
                    && SharedSettings.roundVideoVideoBitrate.get() == bitrate;
        }
    }

    private static final Preset[] PRESETS = {
            new Preset(R.string.RoundVideoPresetOfficial,
                    RoundVideoSession.OutputResolution.P480,
                    RoundVideoSession.FrameRate.FPS_30,
                    1_200_000),
            new Preset(R.string.RoundVideoPresetSmooth,
                    RoundVideoSession.OutputResolution.P480,
                    RoundVideoSession.FrameRate.FPS_120,
                    3_000_000),
            new Preset(R.string.RoundVideoPresetSmooth720,
                    RoundVideoSession.OutputResolution.P720,
                    RoundVideoSession.FrameRate.FPS_120,
                    6_000_000),
            new Preset(R.string.RoundVideoPresetSharp,
                    RoundVideoSession.OutputResolution.P720,
                    RoundVideoSession.FrameRate.FPS_60,
                    4_500_000),
            new Preset(R.string.RoundVideoPresetMax,
                    RoundVideoSession.OutputResolution.P1080,
                    RoundVideoSession.FrameRate.FPS_60,
                    8_000_000)
    };

    private RecyclerListView listView;
    private ListAdapter adapter;

    @Override
    protected boolean useSimpleActionBar() {
        return true;
    }

    @Override
    public View createView(Context context) {
        setHasOwnBackground(true);
        simpleActionBar.setBackButtonImage(R.drawable.ic_ab_back);
        simpleActionBar.setTitle(LocaleController.getString(R.string.RoundVideoCameraSettings));
        simpleActionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override
            public void onItemClick(int id) {
                if (id == -1) {
                    finishFragment();
                }
            }
        });

        FrameLayout frameLayout = new FrameLayout(context);
        fragmentView = frameLayout;

        listView = new RecyclerListView(context);
        listView.setSections();
        listView.setSectionsDrawBackground(true);
        listView.setLayoutManager(new LinearLayoutManager(context));
        listView.setVerticalScrollBarEnabled(false);
        listView.setAdapter(adapter = new ListAdapter(context));
        listView.setOnItemClickListener((view, position) -> onRowClicked(position));
        frameLayout.addView(listView, LayoutHelper.createFrame(
                LayoutHelper.MATCH_PARENT,
                LayoutHelper.MATCH_PARENT
        ));
        return fragmentView;
    }

    @Override
    public boolean isSupportEdgeToEdge() {
        return true;
    }

    @Nullable
    @Override
    protected RecyclerListView getListViewForSimpleGlass() {
        return listView;
    }

    private void onRowClicked(int position) {
        if (position == ROW_PRESET) {
            CharSequence[] labels = new CharSequence[PRESETS.length];
            for (int i = 0; i < PRESETS.length; i++) {
                Preset preset = PRESETS[i];
                labels[i] = LocaleController.getString(preset.titleResId)
                        + " · " + formatBitrate(preset.bitrate);
            }
            showChoice(R.string.RoundVideoPresets, labels, index -> {
                Preset preset = PRESETS[index];
                SharedSettings.roundVideoOutputResolution.set(preset.output);
                SharedSettings.roundVideoFrameRate.set(preset.frameRate);
                SharedSettings.roundVideoVideoBitrate.set(preset.bitrate);
            });
        } else if (position == ROW_OUTPUT_RESOLUTION) {
            final RoundVideoSession.OutputResolution[] resolutions = RoundVideoSession.OutputResolution.values();
            final CharSequence[] resolutionLabels = new CharSequence[resolutions.length];
            for (int i = 0; i < resolutions.length; i++) {
                resolutionLabels[i] = resolutions[i].getSize() + "p";
            }
            showChoice(
                    R.string.RoundVideoOutputResolution,
                    resolutionLabels,
                    index -> {
                        RoundVideoSession.OutputResolution output = resolutions[index];
                        SharedSettings.roundVideoOutputResolution.set(output);
                        // 1080p tops out at 60 fps: keep the stored rate one it can record.
                        SharedSettings.roundVideoFrameRate.set(RoundVideoFrameRatePolicy.clamp(
                                SharedSettings.roundVideoFrameRate.get(),
                                output
                        ));
                    }
            );
        } else if (position == ROW_CAMERA_RESOLUTION) {
            showChoice(
                    R.string.RoundVideoCameraResolution,
                    new CharSequence[]{
                            LocaleController.getString(R.string.RoundVideoCameraResolutionHigh),
                            LocaleController.getString(R.string.RoundVideoCameraResolutionMedium),
                            LocaleController.getString(R.string.RoundVideoCameraResolutionLow)
                    },
                    index -> SharedSettings.roundVideoCameraResolution.set(
                            RoundVideoSession.CameraResolution.values()[index]
                    )
            );
        } else if (position == ROW_FRAME_RATE) {
            RoundVideoSession.OutputResolution output = SharedSettings.roundVideoOutputResolution.get();
            final ArrayList<RoundVideoSession.FrameRate> rates = new ArrayList<>();
            for (RoundVideoSession.FrameRate rate : RoundVideoSession.FrameRate.values()) {
                if (RoundVideoFrameRatePolicy.isAllowed(rate, output)) rates.add(rate);
            }
            CharSequence[] labels = new CharSequence[rates.size()];
            for (int i = 0; i < labels.length; i++) {
                labels[i] = rates.get(i).getValue() + " FPS";
            }
            showChoice(
                    R.string.RoundVideoFrameRate,
                    labels,
                    index -> SharedSettings.roundVideoFrameRate.set(rates.get(index))
            );
        } else if (position == ROW_BITRATE) {
            CharSequence[] labels = new CharSequence[BITRATES.length];
            for (int i = 0; i < BITRATES.length; i++) {
                labels[i] = formatBitrate(BITRATES[i]);
            }
            showChoice(
                    R.string.RoundVideoBitrate,
                    labels,
                    index -> SharedSettings.roundVideoVideoBitrate.set(BITRATES[index])
            );
        } else if (position == ROW_COMPOSITION) {
            SharedSettings.roundVideoComposition.set(!SharedSettings.roundVideoComposition.get());
            adapter.notifyItemChanged(position);
        } else if (position == ROW_CAMERA_CHECK) {
            checkCamera();
        } else if (position == ROW_STABILIZATION) {
            SharedSettings.roundVideoStabilization.set(!SharedSettings.roundVideoStabilization.get());
            adapter.notifyItemChanged(position);
        }
    }

    /** Asks the cameras off the main thread and shows what a recording would get. */
    private void checkCamera() {
        final Context context = getParentActivity();
        if (context == null) {
            return;
        }
        final RoundVideoSession.OutputResolution output = SharedSettings.roundVideoOutputResolution.get();
        final RoundVideoSession.FrameRate requested = SharedSettings.roundVideoFrameRate.get();
        final Context appContext = context.getApplicationContext();
        Utilities.globalQueue.postRunnable(() -> {
            CharSequence message;
            try {
                message = describe(RoundVideoCameraProbe.probe(appContext, output, requested));
            } catch (Exception e) {
                message = LocaleController.formatString(R.string.RoundVideoCheckFailed, String.valueOf(e.getMessage()));
            }
            final CharSequence text = message;
            AndroidUtilities.runOnUIThread(() -> {
                if (getParentActivity() == null) {
                    return;
                }
                AlertDialog.Builder builder = new AlertDialog.Builder(getParentActivity());
                builder.setTitle(LocaleController.getString(R.string.RoundVideoCheck));
                builder.setMessage(text);
                builder.setPositiveButton(LocaleController.getString(R.string.OK), null);
                builder.setNeutralButton(LocaleController.getString(R.string.Copy), (dialog, which) ->
                        AndroidUtilities.addToClipboard(text));
                showDialog(builder.create());
            });
        });
    }

    private static CharSequence describe(RoundVideoCameraProbe.Report report) {
        StringBuilder text = new StringBuilder();
        String settings = report.output.getSize() + "p, " + report.requested.getValue() + " FPS";
        text.append(LocaleController.formatString(R.string.RoundVideoCheckResult, settings, report.result));
        if (report.requested.getValue() > report.cap) {
            text.append(' ').append(LocaleController.getString(R.string.RoundVideoCheckOutputLimit));
        }
        if (report.result < report.cap) {
            text.append(' ');
            if (!report.hasFront || !report.hasBack) {
                text.append(LocaleController.getString(R.string.RoundVideoCheckMissingCamera));
            } else if (report.frontBest <= report.backBest) {
                text.append(LocaleController.formatString(R.string.RoundVideoCheckFrontLimit, report.frontBest));
            } else {
                text.append(LocaleController.formatString(R.string.RoundVideoCheckBackLimit, report.backBest));
            }
        }
        for (RoundVideoCameraProbe.Camera camera : report.cameras) {
            text.append("\n\n");
            text.append(LocaleController.formatString(
                    camera.front ? R.string.RoundVideoCheckFront : R.string.RoundVideoCheckBack,
                    camera.id, camera.hardwareLevel));
            text.append('\n').append("120 FPS: ");
            if (camera.can120) {
                text.append(LocaleController.getString(R.string.RoundVideoCheckYes))
                        .append(" (").append(TextUtils.join(", ", camera.sizes120)).append(')');
            } else if (!camera.highSpeedMode) {
                text.append(LocaleController.getString(R.string.RoundVideoCheckNoHighSpeed));
            } else if (camera.sizes120.isEmpty()) {
                text.append(LocaleController.getString(R.string.RoundVideoCheckNo120));
            } else {
                text.append(LocaleController.formatString(R.string.RoundVideoCheckTooSmall,
                        TextUtils.join(", ", camera.sizes120), report.output.getSize() + "p"));
            }
            text.append('\n').append("60 FPS: ").append(LocaleController.getString(
                    camera.can60 ? R.string.RoundVideoCheckYes : R.string.RoundVideoCheckNo));
        }
        text.append("\n\n").append(LocaleController.getString(R.string.RoundVideoCheckNote));
        return text;
    }

    private void showChoice(int titleResId, CharSequence[] choices, ChoiceHandler handler) {
        AlertDialog.Builder builder = new AlertDialog.Builder(getParentActivity());
        builder.setTitle(LocaleController.getString(titleResId));
        builder.setItems(choices, (dialog, index) -> {
            handler.onChoice(index);
            adapter.notifyDataSetChanged();
        });
        showDialog(builder.create());
    }

    private static String formatBitrate(int bitrate) {
        if (bitrate % 1_000_000 == 0) {
            return (bitrate / 1_000_000) + " Mbps";
        }
        if (bitrate > 1_000_000) {
            return String.format(java.util.Locale.US, "%.1f Mbps", bitrate / 1_000_000f);
        }
        return (bitrate / 1_000) + " kbps";
    }

    /** Bytes one minute of video at the bitrate takes, with its audio track. */
    private static long bytesPerMinute(int videoBitrate) {
        return (long) (videoBitrate + AUDIO_BITRATE) * 60L / 8L;
    }

    private static String currentPresetLabel() {
        for (Preset preset : PRESETS) {
            if (preset.isCurrent()) return LocaleController.getString(preset.titleResId);
        }
        return LocaleController.getString(R.string.RoundVideoPresetCustom);
    }

    private interface ChoiceHandler {
        void onChoice(int index);
    }

    private static String cameraResolutionLabel(RoundVideoSession.CameraResolution resolution) {
        if (resolution == RoundVideoSession.CameraResolution.HIGH) {
            return LocaleController.getString(R.string.RoundVideoCameraResolutionHigh);
        } else if (resolution == RoundVideoSession.CameraResolution.MEDIUM) {
            return LocaleController.getString(R.string.RoundVideoCameraResolutionMedium);
        }
        return LocaleController.getString(R.string.RoundVideoCameraResolutionLow);
    }

    private class ListAdapter extends RecyclerListView.SelectionAdapter {
        private final Context context;

        private ListAdapter(Context context) {
            this.context = context;
        }

        @Override
        public int getItemCount() {
            return ROW_COUNT;
        }

        @Override
        public boolean isEnabled(RecyclerView.ViewHolder holder) {
            int type = holder.getItemViewType();
            return type == TYPE_VALUE || type == TYPE_CHECK;
        }

        @NonNull
        @Override
        public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View view;
            if (viewType == TYPE_HEADER) {
                view = new HeaderCell(context);
            } else if (viewType == TYPE_CHECK) {
                view = new TextCheckCell(context);
            } else if (viewType == TYPE_VALUE) {
                TextSettingsCell cell = new TextSettingsCell(context);
                cell.setCanDisable(true);
                view = cell;
            } else {
                view = new TextInfoPrivacyCell(context);
            }
            view.setLayoutParams(new RecyclerView.LayoutParams(
                    RecyclerView.LayoutParams.MATCH_PARENT,
                    RecyclerView.LayoutParams.WRAP_CONTENT
            ));
            return new RecyclerListView.Holder(view);
        }

        @Override
        public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
            int type = holder.getItemViewType();
            if (type == TYPE_HEADER) {
                HeaderCell cell = (HeaderCell) holder.itemView;
                int text;
                if (position == ROW_PRESETS_HEADER) {
                    text = R.string.RoundVideoPresets;
                } else if (position == ROW_QUALITY_HEADER) {
                    text = R.string.RoundVideoQuality;
                } else if (position == ROW_FRAME_RATE_HEADER) {
                    text = R.string.RoundVideoSmoothness;
                } else {
                    text = R.string.RoundVideoComposition;
                }
                cell.setText(LocaleController.getString(text));
            } else if (type == TYPE_CHECK) {
                TextCheckCell cell = (TextCheckCell) holder.itemView;
                if (position == ROW_STABILIZATION) {
                    cell.setTextAndValueAndCheck(
                            LocaleController.getString(R.string.RoundVideoStabilization),
                            LocaleController.getString(R.string.RoundVideoStabilizationInfo),
                            SharedSettings.roundVideoStabilization.get(),
                            true,
                            false
                    );
                } else {
                    cell.setTextAndCheck(
                            LocaleController.getString(R.string.RoundVideoCompositionEnabled),
                            SharedSettings.roundVideoComposition.get(),
                            false
                    );
                }
            } else if (type == TYPE_VALUE) {
                TextSettingsCell cell = (TextSettingsCell) holder.itemView;
                if (position == ROW_PRESET) {
                    cell.setTextAndValue(
                            LocaleController.getString(R.string.RoundVideoPreset),
                            currentPresetLabel(),
                            false
                    );
                } else if (position == ROW_OUTPUT_RESOLUTION) {
                    cell.setTextAndValue(
                            LocaleController.getString(R.string.RoundVideoOutputResolution),
                            SharedSettings.roundVideoOutputResolution.get().getSize() + "p",
                            true
                    );
                } else if (position == ROW_CAMERA_RESOLUTION) {
                    cell.setTextAndValue(
                            LocaleController.getString(R.string.RoundVideoCameraResolution),
                            cameraResolutionLabel(SharedSettings.roundVideoCameraResolution.get()),
                            true
                    );
                } else if (position == ROW_FRAME_RATE) {
                    RoundVideoSession.FrameRate rate = RoundVideoFrameRatePolicy.clamp(
                            SharedSettings.roundVideoFrameRate.get(),
                            SharedSettings.roundVideoOutputResolution.get()
                    );
                    cell.setTextAndValue(
                            LocaleController.getString(R.string.RoundVideoFrameRate),
                            rate.getValue() + " FPS",
                            true
                    );
                } else if (position == ROW_CAMERA_CHECK) {
                    cell.setText(LocaleController.getString(R.string.RoundVideoCheck), true);
                } else {
                    cell.setTextAndValue(
                            LocaleController.getString(R.string.RoundVideoBitrate),
                            formatBitrate(SharedSettings.roundVideoVideoBitrate.get()),
                            false
                    );
                }
            } else {
                TextInfoPrivacyCell cell = (TextInfoPrivacyCell) holder.itemView;
                if (position == ROW_PRESET_INFO) {
                    cell.setText(LocaleController.getString(R.string.RoundVideoPresetInfo));
                } else if (position == ROW_QUALITY_INFO) {
                    cell.setText(LocaleController.formatString(
                            R.string.RoundVideoSizeInfo,
                            AndroidUtilities.formatFileSize(
                                    bytesPerMinute(SharedSettings.roundVideoVideoBitrate.get())
                            )
                    ));
                } else if (position == ROW_FRAME_RATE_INFO) {
                    cell.setText(LocaleController.getString(R.string.RoundVideoFrameRateInfo));
                } else {
                    cell.setText(LocaleController.getString(R.string.RoundVideoCompositionInfo));
                }
            }
        }

        @Override
        public int getItemViewType(int position) {
            if (position == ROW_PRESETS_HEADER
                    || position == ROW_QUALITY_HEADER
                    || position == ROW_FRAME_RATE_HEADER
                    || position == ROW_COMPOSITION_HEADER) {
                return TYPE_HEADER;
            }
            if (position == ROW_COMPOSITION || position == ROW_STABILIZATION) {
                return TYPE_CHECK;
            }
            if (position == ROW_PRESET_INFO
                    || position == ROW_QUALITY_INFO
                    || position == ROW_FRAME_RATE_INFO
                    || position == ROW_COMPOSITION_INFO) {
                return TYPE_INFO;
            }
            return TYPE_VALUE;
        }
    }
}
