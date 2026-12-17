package org.telegram.utils.recorder.round;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import org.telegram.utils.recorder.round.RoundVideoSession.FrameRate;
import org.telegram.utils.recorder.round.RoundVideoSession.OutputResolution;

public class RoundVideoFrameRatePolicyTest {

    @Test
    public void onlyFullHdIsCappedBelow120() {
        assertEquals(FrameRate.FPS_60, RoundVideoFrameRatePolicy.maximumFor(OutputResolution.P1080));
        assertEquals(FrameRate.FPS_120, RoundVideoFrameRatePolicy.maximumFor(OutputResolution.P720));
        assertEquals(FrameRate.FPS_120, RoundVideoFrameRatePolicy.maximumFor(OutputResolution.P480));
        assertEquals(FrameRate.FPS_120, RoundVideoFrameRatePolicy.maximumFor(OutputResolution.P360));
    }

    @Test
    public void clampLowers120AtFullHdAndKeepsTheRest() {
        assertEquals(FrameRate.FPS_60,
                RoundVideoFrameRatePolicy.clamp(FrameRate.FPS_120, OutputResolution.P1080));
        assertEquals(FrameRate.FPS_60,
                RoundVideoFrameRatePolicy.clamp(FrameRate.FPS_60, OutputResolution.P1080));
        assertEquals(FrameRate.FPS_30,
                RoundVideoFrameRatePolicy.clamp(FrameRate.FPS_30, OutputResolution.P1080));
        assertEquals(FrameRate.FPS_120,
                RoundVideoFrameRatePolicy.clamp(FrameRate.FPS_120, OutputResolution.P720));
        assertEquals(FrameRate.FPS_120,
                RoundVideoFrameRatePolicy.clamp(FrameRate.FPS_120, OutputResolution.P480));
    }

    @Test
    public void allowedMatchesClamp() {
        for (OutputResolution output : OutputResolution.values()) {
            for (FrameRate rate : FrameRate.values()) {
                assertEquals(output + "/" + rate,
                        RoundVideoFrameRatePolicy.clamp(rate, output) == rate,
                        RoundVideoFrameRatePolicy.isAllowed(rate, output));
            }
        }
        assertFalse(RoundVideoFrameRatePolicy.isAllowed(FrameRate.FPS_120, OutputResolution.P1080));
    }

    @Test
    public void fallbackStepsDownOneRateAtATimeAndStopsAt30() {
        assertEquals(FrameRate.FPS_60, RoundVideoFrameRatePolicy.lower(FrameRate.FPS_120));
        assertEquals(FrameRate.FPS_30, RoundVideoFrameRatePolicy.lower(FrameRate.FPS_60));
        assertNull(RoundVideoFrameRatePolicy.lower(FrameRate.FPS_30));
    }

    @Test
    public void onlyOneTwentyNeedsHighSpeed() {
        assertTrue(RoundVideoFrameRatePolicy.isHighSpeed(FrameRate.FPS_120));
        assertFalse(RoundVideoFrameRatePolicy.isHighSpeed(FrameRate.FPS_60));
        assertFalse(RoundVideoFrameRatePolicy.isHighSpeed(FrameRate.FPS_30));
        assertFalse(RoundVideoFrameRatePolicy.isHighSpeed(null));
    }

    @Test
    public void roundIsCutOnlyFromStreamsAtLeastAsBigAsTheOutputAndUnderTheCap() {
        assertTrue(RoundVideoFrameRatePolicy.canCutRound(1280, 720, 720));
        assertTrue(RoundVideoFrameRatePolicy.canCutRound(640, 480, 480));
        assertFalse("too small for 720", RoundVideoFrameRatePolicy.canCutRound(640, 480, 720));
        assertTrue(RoundVideoFrameRatePolicy.canCutRound(1920, 1080, 720));
        assertFalse("over the bandwidth cap", RoundVideoFrameRatePolicy.canCutRound(3840, 2160, 720));
        assertTrue(RoundVideoFrameRatePolicy.isWithinSourceLimit(1920, 1088));
        assertFalse(RoundVideoFrameRatePolicy.isWithinSourceLimit(1920, 1200));
    }

    @Test
    public void bestFpsStepsDownLikeTheRecorder() {
        assertEquals(120, RoundVideoFrameRatePolicy.bestFps(120, true, true));
        assertEquals(60, RoundVideoFrameRatePolicy.bestFps(120, false, true));
        assertEquals(30, RoundVideoFrameRatePolicy.bestFps(120, false, false));
        assertEquals("cap 60 ignores a high-speed mode", 60, RoundVideoFrameRatePolicy.bestFps(60, true, true));
        assertEquals(30, RoundVideoFrameRatePolicy.bestFps(30, true, true));
    }

    @Test
    public void sessionTakesTheSlowerCamera() {
        assertEquals(120, RoundVideoFrameRatePolicy.sessionFps(120, 120, 120));
        assertEquals(60, RoundVideoFrameRatePolicy.sessionFps(120, 60, 120));
        assertEquals(30, RoundVideoFrameRatePolicy.sessionFps(120, 120, 30));
        assertEquals(60, RoundVideoFrameRatePolicy.sessionFps(60, 120, 120));
    }

    @Test
    public void fromValueFindsEachRate() {
        for (FrameRate rate : FrameRate.values()) {
            assertEquals(rate, RoundVideoFrameRatePolicy.fromValue(rate.getValue()));
        }
        assertNull(RoundVideoFrameRatePolicy.fromValue(90));
    }
}
