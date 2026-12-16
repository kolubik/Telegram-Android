package org.telegram.ui.Components;

import android.view.animation.Interpolator;

/**
 * Maps animation progress to the position of a damped spring released from 0
 * towards 1, over a fixed duration.
 *
 * Uses the closed-form solution of m·x'' + c·x' + k·(x - 1) = 0, so it costs a
 * few transcendental calls per frame and no simulation state. The spring is cut
 * at the duration; the tiny gap left to 1 is spread linearly over the run, so
 * the curve ends exactly at 1 and the animator never snaps on its last frame.
 */
public class SpringInterpolator implements Interpolator {

    private final double omega;      // natural frequency, rad/s
    private final double zeta;       // damping ratio
    private final double durationS;
    private final double endError;   // 1 - x(duration), corrected linearly

    public SpringInterpolator(float stiffness, float damping, float mass, long durationMs) {
        omega = Math.sqrt(stiffness / mass);
        zeta = damping / (2.0 * Math.sqrt(stiffness * mass));
        durationS = Math.max(1, durationMs) / 1000.0;
        endError = 1.0 - position(durationS);
    }

    @Override
    public float getInterpolation(float input) {
        if (input <= 0f) {
            return 0f;
        }
        if (input >= 1f) {
            return 1f;
        }
        return (float) (position(input * durationS) + endError * input);
    }

    /** Spring position at time t seconds, starting at rest at 0, target 1. */
    double position(double t) {
        if (zeta < 1.0) {
            final double omegaD = omega * Math.sqrt(1.0 - zeta * zeta);
            return 1.0 - Math.exp(-zeta * omega * t)
                    * (Math.cos(omegaD * t) + (zeta * omega / omegaD) * Math.sin(omegaD * t));
        }
        if (zeta == 1.0) {
            return 1.0 - Math.exp(-omega * t) * (1.0 + omega * t);
        }
        // Overdamped: two real roots.
        final double s = Math.sqrt(zeta * zeta - 1.0);
        final double r1 = -omega * (zeta - s);
        final double r2 = -omega * (zeta + s);
        return 1.0 - (r2 * Math.exp(r1 * t) - r1 * Math.exp(r2 * t)) / (r2 - r1);
    }
}
