package org.telegram.ui.Components;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class SpringInterpolatorTest {

    /** Numerical reference: semi-implicit Euler, 0.1 ms steps. */
    private static double simulate(double k, double c, double m, double tSeconds) {
        double x = 0, v = 0;
        final double dt = 0.0001;
        for (double t = 0; t < tSeconds; t += dt) {
            final double a = (-k * (x - 1) - c * v) / m;
            v += a * dt;
            x += v * dt;
        }
        return x;
    }

    @Test
    public void closedFormMatchesSimulationForEveryProfile() {
        for (Motion p : Motion.values()) {
            final SpringInterpolator s = new SpringInterpolator(p.stiffness, p.damping, p.mass, 1000);
            for (double t = 0.02; t < 0.6; t += 0.05) {
                assertEquals(p + " at " + t, simulate(p.stiffness, p.damping, p.mass, t), s.position(t), 0.005);
            }
        }
    }

    @Test
    public void startsAtZeroAndEndsExactlyAtOne() {
        for (Motion p : Motion.values()) {
            final SpringInterpolator s = new SpringInterpolator(p.stiffness, p.damping, p.mass, 250);
            assertEquals(0f, s.getInterpolation(0f), 0f);
            assertEquals(1f, s.getInterpolation(1f), 0f);
        }
    }

    @Test
    public void listMotionKeepsPaceWithTheOldCurveIn250ms() {
        final SpringInterpolator list = (SpringInterpolator) Motion.SNAPPY.interpolator(250);
        // The old bezier reached 90% of the way at 175 ms (0.7 of 250 ms).
        assertTrue(list.getInterpolation(0.7f) >= 0.9f);
        // And barely overshoots, so list items do not wobble.
        for (float t = 0f; t <= 1f; t += 0.01f) {
            assertTrue(list.getInterpolation(t) < 1.005f);
        }
    }

    @Test
    public void presetsAreTheKineticSpecTokens() {
        assertEquals(450f, Motion.SNAPPY.stiffness, 0f);
        assertEquals(32f, Motion.SNAPPY.damping, 0f);
        assertEquals(0.8f, Motion.SNAPPY.mass, 0f);
        assertEquals(320f, Motion.GESTURE.stiffness, 0f);
        assertEquals(30f, Motion.GESTURE.damping, 0f);
        assertEquals(380f, Motion.MORPH.stiffness, 0f);
        assertEquals(34f, Motion.MORPH.damping, 0f);
        assertEquals(0.9f, Motion.MORPH.mass, 0f);
    }

    @Test
    public void dampingRatiosAvoidStrayBounce() {
        assertEquals(0.84, Motion.SNAPPY.dampingRatio(), 0.01);
        assertEquals(0.84, Motion.GESTURE.dampingRatio(), 0.01);
        assertEquals(0.92, Motion.MORPH.dampingRatio(), 0.01);
        for (Motion p : Motion.values()) {
            final SpringInterpolator s = new SpringInterpolator(p.stiffness, p.damping, p.mass, 2000);
            double peak = 0;
            for (double t = 0; t < 1.0; t += 0.001) {
                peak = Math.max(peak, s.position(t));
            }
            assertTrue(p + " overshoots by " + (peak - 1), peak < 1.01);
        }
    }

    @Test
    public void androidStiffnessIsPerUnitMass() {
        assertEquals(562.5f, Motion.SNAPPY.force().getStiffness(), 0.01f);
        assertEquals(320f, Motion.GESTURE.force().getStiffness(), 0.01f);
    }

    @Test
    public void criticalAndOverdampedSpringsStillReachTheTarget() {
        final SpringInterpolator critical = new SpringInterpolator(100f, 20f, 1f, 2000);
        final SpringInterpolator over = new SpringInterpolator(100f, 40f, 1f, 2000);
        assertEquals(1.0, critical.position(2.0), 0.001);
        assertEquals(1.0, over.position(4.0), 0.01);
        assertEquals(simulate(100, 40, 1, 0.3), over.position(0.3), 0.005);
    }
}
