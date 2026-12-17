package org.telegram.utils.recorder.round;

import android.content.Context;
import android.graphics.SurfaceTexture;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.hardware.camera2.CameraMetadata;
import android.hardware.camera2.params.StreamConfigurationMap;
import android.util.Range;
import android.util.Size;

import androidx.annotation.NonNull;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Reads what each camera says it can do for round videos, without opening one, and works out
 * the rate a recording would get with the given settings. It follows the recorder's own rules
 * ({@link RoundVideoFrameRatePolicy} and the controller's range and size checks), so the answer
 * matches what recording picks, as far as the camera's own description goes: a camera can still
 * refuse a session it advertises, and the recorder then steps down.
 */
public final class RoundVideoCameraProbe {

    /** One camera's answer. */
    public static final class Camera {
        public final String id;
        public final boolean front;
        public final String hardwareLevel;
        /** The camera has a constrained high-speed video mode at all. */
        public final boolean highSpeedMode;
        /** High-speed sizes offering 120 fps, "1280×720" style, largest first. */
        public final List<String> sizes120;
        /** A 120 fps size the chosen output can be cut from. */
        public final boolean can120;
        /** A regular 60 fps range and a stream the recorder accepts at 60 fps. */
        public final boolean can60;
        /** The rate this camera would record at with the settings. */
        public final int best;

        Camera(String id, boolean front, String hardwareLevel, boolean highSpeedMode,
               List<String> sizes120, boolean can120, boolean can60, int best) {
            this.id = id;
            this.front = front;
            this.hardwareLevel = hardwareLevel;
            this.highSpeedMode = highSpeedMode;
            this.sizes120 = sizes120;
            this.can120 = can120;
            this.can60 = can60;
            this.best = best;
        }
    }

    /** All cameras and the session's rate. */
    public static final class Report {
        public final List<Camera> cameras;
        public final RoundVideoSession.OutputResolution output;
        public final RoundVideoSession.FrameRate requested;
        /** The requested rate after the output's limit. */
        public final int cap;
        public final int frontBest;
        public final int backBest;
        public final boolean hasFront;
        public final boolean hasBack;
        /** What a recording would get. */
        public final int result;

        Report(List<Camera> cameras, RoundVideoSession.OutputResolution output,
               RoundVideoSession.FrameRate requested, int cap, int frontBest, int backBest,
               boolean hasFront, boolean hasBack, int result) {
            this.cameras = cameras;
            this.output = output;
            this.requested = requested;
            this.cap = cap;
            this.frontBest = frontBest;
            this.backBest = backBest;
            this.hasFront = hasFront;
            this.hasBack = hasBack;
            this.result = result;
        }
    }

    private RoundVideoCameraProbe() {
    }

    /** Asks every front and back camera; reads characteristics only, so no permission needed. */
    @NonNull
    public static Report probe(
            @NonNull Context context,
            @NonNull RoundVideoSession.OutputResolution output,
            @NonNull RoundVideoSession.FrameRate requested
    ) throws CameraAccessException {
        CameraManager manager = (CameraManager) context.getSystemService(Context.CAMERA_SERVICE);
        int cap = RoundVideoFrameRatePolicy.clamp(requested, output).getValue();
        int outputSize = output.getSize();
        List<Camera> cameras = new ArrayList<>();
        int frontBest = 30;
        int backBest = 30;
        boolean hasFront = false;
        boolean hasBack = false;
        for (String id : manager.getCameraIdList()) {
            CameraCharacteristics characteristics = manager.getCameraCharacteristics(id);
            Integer facing = characteristics.get(CameraCharacteristics.LENS_FACING);
            if (facing == null || facing == CameraCharacteristics.LENS_FACING_EXTERNAL) continue;
            boolean front = facing == CameraCharacteristics.LENS_FACING_FRONT;
            StreamConfigurationMap map = characteristics.get(
                    CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP
            );
            if (map == null) continue;
            Size[] sizes = map.getOutputSizes(SurfaceTexture.class);
            if (sizes == null || sizes.length == 0) continue;

            boolean highSpeedMode = contains(
                    characteristics.get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES),
                    CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_CONSTRAINED_HIGH_SPEED_VIDEO
            );
            List<Size> sizes120 = new ArrayList<>();
            if (highSpeedMode) {
                Size[] highSpeedSizes;
                try {
                    highSpeedSizes = map.getHighSpeedVideoSizes();
                } catch (RuntimeException e) {
                    highSpeedSizes = null;
                }
                if (highSpeedSizes != null) {
                    for (Size size : highSpeedSizes) {
                        try {
                            if (RoundVideoCameraController.findHighSpeedRange(
                                    map.getHighSpeedVideoFpsRangesFor(size), 120) != null) {
                                sizes120.add(size);
                            }
                        } catch (RuntimeException ignore) {
                        }
                    }
                }
            }
            boolean can120 = false;
            for (Size size : sizes120) {
                if (RoundVideoFrameRatePolicy.canCutRound(size.getWidth(), size.getHeight(), outputSize)) {
                    can120 = true;
                    break;
                }
            }

            Range<Integer>[] ranges = characteristics.get(
                    CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES
            );
            boolean can60 = false;
            if (RoundVideoCameraController.findBestFpsRange(ranges, 60) != null) {
                for (Size size : RoundVideoCameraController.filterSizesForFrameRate(map, sizes, 60)) {
                    if (RoundVideoFrameRatePolicy.isWithinSourceLimit(size.getWidth(), size.getHeight())) {
                        can60 = true;
                        break;
                    }
                }
            }

            int best = RoundVideoFrameRatePolicy.bestFps(cap, can120, can60);
            if (front) {
                frontBest = hasFront ? Math.max(frontBest, best) : best;
                hasFront = true;
            } else {
                backBest = hasBack ? Math.max(backBest, best) : best;
                hasBack = true;
            }
            Collections.sort(sizes120, (a, b) -> Long.compare(
                    (long) b.getWidth() * b.getHeight(), (long) a.getWidth() * a.getHeight()));
            List<String> labels = new ArrayList<>(sizes120.size());
            for (Size size : sizes120) {
                labels.add(size.getWidth() + "×" + size.getHeight());
            }
            cameras.add(new Camera(
                    id,
                    front,
                    RoundVideoCameraController.hardwareLevelName(
                            characteristics.get(CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL)),
                    highSpeedMode,
                    labels,
                    can120,
                    can60,
                    best
            ));
        }
        int result = cap <= 30
                ? 30
                : RoundVideoFrameRatePolicy.sessionFps(
                        cap, hasFront ? frontBest : 30, hasBack ? backBest : 30);
        return new Report(cameras, output, requested, cap, frontBest, backBest, hasFront, hasBack, result);
    }

    private static boolean contains(int[] values, int target) {
        if (values == null) return false;
        for (int value : values) if (value == target) return true;
        return false;
    }
}
