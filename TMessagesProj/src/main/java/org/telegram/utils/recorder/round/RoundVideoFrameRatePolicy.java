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

    /** The rate with this many frames per second, or null when there is none. */
    @Nullable
    public static RoundVideoSession.FrameRate fromValue(int fps) {
        for (RoundVideoSession.FrameRate rate : RoundVideoSession.FrameRate.values()) {
            if (rate.getValue() == fps) return rate;
        }
        return null;
    }
}
