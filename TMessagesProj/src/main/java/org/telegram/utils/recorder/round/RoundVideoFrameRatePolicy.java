package org.telegram.utils.recorder.round;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Frame-rate rules shared by the camera controller and the settings screen.
 *
 * <p>120 fps needs a constrained high-speed camera session, whose sizes stop around 720p on most
 * sensors, and the encoder has to keep up with it too, so it is offered for 720 and 480 output
 * only. When the camera refuses a rate the recorder steps down one rate at a time.</p>
 */
public final class RoundVideoFrameRatePolicy {

    private RoundVideoFrameRatePolicy() {
    }

    /** Highest rate the output size can be recorded at. */
    @NonNull
    public static RoundVideoSession.FrameRate maximumFor(
            @NonNull RoundVideoSession.OutputResolution output
    ) {
        return output == RoundVideoSession.OutputResolution.P1080
                ? RoundVideoSession.FrameRate.FPS_60
                : RoundVideoSession.FrameRate.FPS_120;
    }

    /** The requested rate, lowered to what the output size allows. */
    @NonNull
    public static RoundVideoSession.FrameRate clamp(
            @NonNull RoundVideoSession.FrameRate requested,
            @NonNull RoundVideoSession.OutputResolution output
    ) {
        RoundVideoSession.FrameRate maximum = maximumFor(output);
        return requested.getValue() > maximum.getValue() ? maximum : requested;
    }

    /** Whether the output size allows the rate. */
    public static boolean isAllowed(
            @NonNull RoundVideoSession.FrameRate rate,
            @NonNull RoundVideoSession.OutputResolution output
    ) {
        return rate.getValue() <= maximumFor(output).getValue();
    }

    /** The rate to try when the camera refuses {@code rate}, or null when nothing is lower. */
    @Nullable
    public static RoundVideoSession.FrameRate lower(@NonNull RoundVideoSession.FrameRate rate) {
        if (rate == RoundVideoSession.FrameRate.FPS_120) return RoundVideoSession.FrameRate.FPS_60;
        if (rate == RoundVideoSession.FrameRate.FPS_60) return RoundVideoSession.FrameRate.FPS_30;
        return null;
    }

    /** Whether the rate needs a constrained high-speed session. */
    public static boolean isHighSpeed(@Nullable RoundVideoSession.FrameRate rate) {
        return rate == RoundVideoSession.FrameRate.FPS_120;
    }

    /** Whether the recorder accepts a camera stream of this size at all (its bandwidth cap). */
    public static boolean isWithinSourceLimit(int width, int height) {
        return Math.min(width, height) <= RoundVideoCameraController.MAXIMUM_SOURCE_SHORT_SIDE
                && Math.max(width, height) <= RoundVideoCameraController.MAXIMUM_SOURCE_LONG_SIDE;
    }

    /** Whether a round of {@code outputSize} can be cut from a stream of this size unscaled up. */
    public static boolean canCutRound(int width, int height, int outputSize) {
        return Math.min(width, height) >= outputSize && isWithinSourceLimit(width, height);
    }

    /**
     * The rate one camera ends up recording at, as the recorder picks it: 120 when the output
     * allows it and the camera has a fitting high-speed size, else 60 with a regular range,
     * else 30. {@code cap} is the requested rate after {@link #clamp}.
     */
    public static int bestFps(int cap, boolean can120, boolean can60) {
        if (cap >= 120 && can120) return 120;
        if (cap >= 60 && can60) return 60;
        return 30;
    }

    /**
     * The rate the whole session records at: both facings must deliver it, so a switch never
     * changes the encoder. A missing facing counts as 30, as in the recorder.
     */
    public static int sessionFps(int cap, int frontBest, int backBest) {
        return Math.min(cap, Math.min(frontBest, backBest));
    }

    /** The rate with this many frames per second, or null when there is none. */
    @Nullable
    public static RoundVideoSession.FrameRate fromValue(int fps) {
        for (RoundVideoSession.FrameRate rate : RoundVideoSession.FrameRate.values()) {
            if (rate.getValue() == fps) return rate;
        }
        return null;
    }
}
