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

import com.android.launcher3.LauncherPrefs;

/** Reads user-configurable transition tuning values from Launcher preferences. */
public final class AnimationStyleConfig {
    private static final int MIN_DURATION_SCALE = 70;
    private static final int MAX_DURATION_SCALE = 140;
    private static final int MIN_GESTURE_SENSITIVITY = 70;
    private static final int MAX_GESTURE_SENSITIVITY = 130;

    private AnimationStyleConfig() { }

    public static float getDurationScale(Context context) {
        int value = LauncherPrefs.TRANSITION_DURATION_SCALE.get(context);
        return clamp(value, MIN_DURATION_SCALE, MAX_DURATION_SCALE) / 100f;
    }

    public static float getGestureSensitivity(Context context) {
        int value = LauncherPrefs.TRANSITION_GESTURE_SENSITIVITY.get(context);
        return clamp(value, MIN_GESTURE_SENSITIVITY, MAX_GESTURE_SENSITIVITY) / 100f;
    }

    public static float getSpringStiffnessScale(Context context) {
        return clamp(LauncherPrefs.TRANSITION_SPRING_STIFFNESS.get(context), 100, 400)
                / 200f;
    }

    public static float getSpringDampingScale(Context context) {
        return clamp(LauncherPrefs.TRANSITION_SPRING_DAMPING.get(context), 25, 100) / 50f;
    }


    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }
}
