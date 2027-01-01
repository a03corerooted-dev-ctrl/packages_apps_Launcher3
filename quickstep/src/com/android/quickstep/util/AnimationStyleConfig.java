/*
 * Copyright (C) 2027 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package com.android.quickstep.util;

import android.content.Context;
import android.view.animation.Interpolator;
import android.view.animation.PathInterpolator;

import com.android.launcher3.LauncherPrefs;

/** Reads user-configurable transition tuning values from Launcher preferences. */
public final class AnimationStyleConfig {
    private static final int MIN_DURATION_SCALE = 70;
    private static final int MAX_DURATION_SCALE = 140;
    private static final int MIN_GESTURE_SENSITIVITY = 70;
    private static final int MAX_GESTURE_SENSITIVITY = 130;

    private static final Interpolator FLUID_INTERPOLATOR =
            new PathInterpolator(0.22f, 0f, 0.2f, 1f);
    private static final Interpolator FLOW_VELOCITY_INTERPOLATOR =
            new PathInterpolator(0.08f, 0f, 0.48f, 1f);
    private static final Interpolator BALANCED_INTERPOLATOR =
            new PathInterpolator(0.4f, 0f, 0.2f, 1f);

    private AnimationStyleConfig() { }

    /** Returns the curve selected for gesture settling, preserving the caller's fallback. */
    public static Interpolator getMotionInterpolator(Context context,
            Interpolator fallback) {
        String profile = LauncherPrefs.TRANSITION_MOTION_PROFILE.get(context);
        if ("flow_velocity".equals(profile)) {
            return FLOW_VELOCITY_INTERPOLATOR;
        }
        if ("balanced".equals(profile)) {
            return BALANCED_INTERPOLATOR;
        }
        if ("fluid".equals(profile)) {
            return FLUID_INTERPOLATOR;
        }
        return fallback;
    }

    public static float getDurationScale(Context context) {
        int value = LauncherPrefs.TRANSITION_DURATION_SCALE.get(context);
        float profileScale = "flow_velocity".equals(LauncherPrefs.TRANSITION_MOTION_PROFILE.get(context))
                ? 0.92f : "balanced".equals(LauncherPrefs.TRANSITION_MOTION_PROFILE.get(context))
                        ? 1.08f : 1f;
        return clamp(value, MIN_DURATION_SCALE, MAX_DURATION_SCALE) / 100f * profileScale;
    }

    public static float getGestureSensitivity(Context context) {
        int value = LauncherPrefs.TRANSITION_GESTURE_SENSITIVITY.get(context);
        float profileScale = "flow_velocity".equals(LauncherPrefs.TRANSITION_MOTION_PROFILE.get(context))
                ? 1.08f : "balanced".equals(LauncherPrefs.TRANSITION_MOTION_PROFILE.get(context))
                        ? 0.94f : 1f;
        return clamp(value, MIN_GESTURE_SENSITIVITY, MAX_GESTURE_SENSITIVITY) / 100f
                * profileScale;
    }


    public static float getSpringStiffness(Context context) {
        return clamp(LauncherPrefs.TRANSITION_SPRING_STIFFNESS.get(context), 100, 400);
    }

    /** Returns a bounded damping ratio; the UI range maps to 0.5..1.5. */
    public static float getSpringDampingRatio(Context context) {
        int damping = clamp(LauncherPrefs.TRANSITION_SPRING_DAMPING.get(context), 25, 100);
        return damping <= 50
                ? 0.5f + (damping - 25) / 50f
                : 1f + (damping - 50) / 100f;
    }

    public static float getVelocityScale(Context context) {
        float profileScale = "flow_velocity".equals(LauncherPrefs.TRANSITION_MOTION_PROFILE.get(context))
                ? 1.2f : "balanced".equals(LauncherPrefs.TRANSITION_MOTION_PROFILE.get(context))
                        ? 0.85f : 1f;
        return clamp(LauncherPrefs.TRANSITION_VELOCITY_SCALE.get(context), 0, 200) / 100f
                * profileScale;
    }

    public static float getOffsetX(Context context) {
        return clamp(LauncherPrefs.TRANSITION_OFFSET_X.get(context), -80, 80)
                * context.getResources().getDisplayMetrics().density;
    }

    public static float getOffsetY(Context context) {
        return clamp(LauncherPrefs.TRANSITION_OFFSET_Y.get(context), -80, 80)
                * context.getResources().getDisplayMetrics().density;
    }

    /** Maps the Z-depth control to a bounded perspective scale for 2D task surfaces. */
    public static float getDepthScale(Context context) {
        int depth = clamp(LauncherPrefs.TRANSITION_DEPTH.get(context), 0, 100);
        return 1f + (depth - 50) / 50f * 0.08f;
    }

    public static float getIconScale(Context context) {
        return clamp(LauncherPrefs.TRANSITION_ICON_SCALE.get(context), 70, 130) / 100f;
    }

    public static float getTaskScale(Context context) {
        return clamp(LauncherPrefs.TRANSITION_TASK_SCALE.get(context), 85, 115) / 100f;
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }
}
