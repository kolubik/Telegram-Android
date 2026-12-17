package org.telegram.ai;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.junit.Test;
import org.telegram.ui.Components.Motion;

public class AiMotionTuningTest {

    @Test
    public void readsAllThreePresets() throws Exception {
        final AiMotionTuning.Tuning t = AiMotionTuning.parse(
                "{\"snappy\":{\"stiffness\":600,\"dampingRatio\":0.9},\"gesture\":{\"stiffness\":400,\"dampingRatio\":0.8}," +
                "\"morph\":{\"stiffness\":350,\"dampingRatio\":1.0},\"summary\":\"Быстрее\"}");
        assertEquals(600f, t.stiffness[0], 0f);
        assertEquals(0.8f, t.ratio[1], 1e-6f);
        assertEquals(1f, t.ratio[2], 0f);
        assertEquals("Быстрее", t.summary);
    }

    @Test
    public void clampsWildValues() throws Exception {
        final AiMotionTuning.Tuning t = AiMotionTuning.parse(
                "```json\n{\"snappy\":{\"stiffness\":5000,\"dampingRatio\":0.1},\"gesture\":{\"stiffness\":10,\"dampingRatio\":3}}\n```");
        assertEquals(Motion.MAX_STIFFNESS, t.stiffness[0], 0f);
        assertEquals(Motion.MIN_RATIO, t.ratio[0], 0f);
        assertEquals(Motion.MIN_STIFFNESS, t.stiffness[1], 0f);
        assertEquals(Motion.MAX_RATIO, t.ratio[1], 0f);
        // Missing morph keeps the spec.
        assertEquals(Motion.MORPH.stiffness, t.stiffness[2], 0f);
    }

    @Test
    public void tapsNeverSlowerThanSwipes() throws Exception {
        final AiMotionTuning.Tuning t = AiMotionTuning.parse(
                "{\"snappy\":{\"stiffness\":200},\"gesture\":{\"stiffness\":500}}");
        assertTrue(t.stiffness[0] >= t.stiffness[1]);
    }

    @Test
    public void rejectsAnswerWithoutNumbers() {
        try {
            AiMotionTuning.parse("{\"summary\":\"nothing\"}");
            fail();
        } catch (AiThemeFile.MalformedException expected) {
        }
    }

    @Test
    public void offlinePresetsStayInRange() {
        for (String id : new String[]{"fast", "soft", "bouncy", "spec"}) {
            final AiMotionTuning.Tuning t = AiMotionTuning.preset(id);
            for (int i = 0; i < 3; i++) {
                assertTrue(t.stiffness[i] >= Motion.MIN_STIFFNESS && t.stiffness[i] <= Motion.MAX_STIFFNESS);
                assertTrue(t.ratio[i] >= Motion.MIN_RATIO - 1e-6 && t.ratio[i] <= Motion.MAX_RATIO + 1e-6);
            }
        }
        assertEquals(Motion.SNAPPY.stiffness, AiMotionTuning.preset("spec").stiffness[0], 0f);
    }

    @Test
    public void untunedMotionUsesTheSpec() {
        assertEquals(Motion.SNAPPY.stiffness, Motion.SNAPPY.currentStiffness(), 0f);
        assertEquals(Motion.SNAPPY.damping, Motion.SNAPPY.currentDamping(), 0.01f);
    }
}
