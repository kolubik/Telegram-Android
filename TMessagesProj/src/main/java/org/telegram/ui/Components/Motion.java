package org.telegram.ui.Components;

import android.content.SharedPreferences;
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

    /** The spec's values. What animations use is {@link #currentStiffness()} and {@link #currentDamping()}. */
    public final float stiffness;
    public final float damping;
    public final float mass;

    /** User or AI tuning; 0 means "use the spec". Bounded by {@link #clampStiffness} and {@link #clampRatio}. */
    private volatile float overrideStiffness;
    private volatile float overrideRatio;

    /** Limits that keep any tuning usable: never sluggish, never jittery, never a wobble. */
    public static final float MIN_STIFFNESS = 150f;
    public static final float MAX_STIFFNESS = 800f;
    public static final float MIN_RATIO = 0.55f;
    public static final float MAX_RATIO = 1f;

    private static final String PREFS = "motion_tuning";
    private static volatile boolean loaded;

    Motion(float stiffness, float damping, float mass) {
        this.stiffness = stiffness;
        this.damping = damping;
        this.mass = mass;
    }

    /** Damping ratio of the spec values: below 1 it overshoots, at 1 it is critically damped. */
    public float dampingRatio() {
        return (float) (damping / (2.0 * Math.sqrt(stiffness * mass)));
    }

    public float currentStiffness() {
        ensureLoaded();
        return overrideStiffness > 0 ? overrideStiffness : stiffness;
    }

    public float currentDampingRatio() {
        ensureLoaded();
        return overrideRatio > 0 ? overrideRatio : dampingRatio();
    }

    /** Damping coefficient for the current stiffness and ratio. */
    public float currentDamping() {
        return (float) (currentDampingRatio() * 2.0 * Math.sqrt(currentStiffness() * mass));
    }

    public boolean isTuned() {
        ensureLoaded();
        return overrideStiffness > 0 || overrideRatio > 0;
    }

    /** A SpringForce with this preset, for SpringAnimation. */
    public SpringForce force() {
        return new SpringForce()
                .setStiffness(currentStiffness() / mass)
                .setDampingRatio(currentDampingRatio());
    }

    /** An Interpolator tracing this spring over {@code durationMs}, for fixed-length animators. */
    public Interpolator interpolator(long durationMs) {
        return new SpringInterpolator(currentStiffness(), currentDamping(), mass, durationMs);
    }

    public static float clampStiffness(float k) {
        return Math.max(MIN_STIFFNESS, Math.min(MAX_STIFFNESS, k));
    }

    public static float clampRatio(float r) {
        return Math.max(MIN_RATIO, Math.min(MAX_RATIO, r));
    }

    /** Stores a tuning for this preset, clamped. Takes effect for animations created from now on. */
    public void tune(float stiffness, float ratio) {
        overrideStiffness = clampStiffness(stiffness);
        overrideRatio = clampRatio(ratio);
        final SharedPreferences prefs = prefs();
        if (prefs != null) {
            prefs.edit().putFloat(name() + "_k", overrideStiffness).putFloat(name() + "_r", overrideRatio).apply();
        }
    }

    /** Back to the spec values for every preset. */
    public static void resetTuning() {
        for (Motion m : values()) {
            m.overrideStiffness = 0;
            m.overrideRatio = 0;
        }
        final SharedPreferences prefs = prefs();
        if (prefs != null) {
            prefs.edit().clear().apply();
        }
    }

    private static SharedPreferences prefs() {
        try {
            return ApplicationLoader.applicationContext == null ? null
                    : ApplicationLoader.applicationContext.getSharedPreferences(PREFS, 0);
        } catch (Throwable e) {
            return null;
        }
    }

    private static void ensureLoaded() {
        if (loaded) {
            return;
        }
        loaded = true;
        final SharedPreferences prefs = prefs();
        if (prefs == null) {
            return;
        }
        for (Motion m : values()) {
            final float k = prefs.getFloat(m.name() + "_k", 0f);
            final float r = prefs.getFloat(m.name() + "_r", 0f);
            m.overrideStiffness = k > 0 ? clampStiffness(k) : 0;
            m.overrideRatio = r > 0 ? clampRatio(r) : 0;
        }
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
