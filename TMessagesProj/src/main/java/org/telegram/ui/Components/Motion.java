package org.telegram.ui.Components;

import android.provider.Settings;
import android.view.animation.Interpolator;

import androidx.dynamicanimation.animation.SpringForce;

import org.telegram.messenger.ApplicationLoader;

/**
 * The client's spring presets, one source of truth for every animation.
 *
 * The values are the motion tokens of the telegram-kinetic-client spec: each is
 * a damped spring (stiffness k, damping c, mass m). Android's SpringForce takes
 * stiffness per unit mass and a damping ratio, which {@link #force()} derives;
 * fixed-length animators take {@link #interpolator(long)}.
 */
public enum Motion {

    /** Micro responses: sending a message, the reaction picker, context menus. No stray bounce. */
    SNAPPY(450f, 32f, 0.8f),
    /** Swipes, bottom sheets, a bubble returning after a drag: carries the finger's velocity. */
    GESTURE(320f, 30f, 1f),
    /** Shared layout changes: an avatar moving into the header, the composer changing height. */
    MORPH(380f, 34f, 0.9f);

    public final float stiffness;
    public final float damping;
    public final float mass;

    Motion(float stiffness, float damping, float mass) {
        this.stiffness = stiffness;
        this.damping = damping;
        this.mass = mass;
    }

    /** Damping ratio: below 1 it overshoots, at 1 it is critically damped. */
    public float dampingRatio() {
        return (float) (damping / (2.0 * Math.sqrt(stiffness * mass)));
    }

    /** A SpringForce with this preset, for SpringAnimation. */
    public SpringForce force() {
        return new SpringForce()
                .setStiffness(stiffness / mass)
                .setDampingRatio(dampingRatio());
    }

    /** An Interpolator tracing this spring over {@code durationMs}, for fixed-length animators. */
    public Interpolator interpolator(long durationMs) {
        return new SpringInterpolator(stiffness, damping, mass, durationMs);
    }

    /** True when the user turned animations off in system settings. */
    public static boolean reduceMotion() {
        try {
            return Settings.Global.getFloat(ApplicationLoader.applicationContext.getContentResolver(),
                    Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f;
        } catch (Exception e) {
            return false;
        }
    }
}
