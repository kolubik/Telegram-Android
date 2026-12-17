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
    public void fromValueFindsEachRate() {
        for (FrameRate rate : FrameRate.values()) {
            assertEquals(rate, RoundVideoFrameRatePolicy.fromValue(rate.getValue()));
        }
        assertNull(RoundVideoFrameRatePolicy.fromValue(90));
    }
}
