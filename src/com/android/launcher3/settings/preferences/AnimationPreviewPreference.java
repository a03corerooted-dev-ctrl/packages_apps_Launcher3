/*
 * Copyright (C) 2027 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 */
package com.android.launcher3.settings.preferences;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.AttributeSet;

import androidx.preference.Preference;
import androidx.preference.PreferenceViewHolder;

import com.android.launcher3.LauncherPrefs;
import com.android.launcher3.R;

/** Preference row hosting a live preview of the current motion configuration. */
public final class AnimationPreviewPreference extends Preference
        implements SharedPreferences.OnSharedPreferenceChangeListener {

    public AnimationPreviewPreference(Context context, AttributeSet attrs) {
        super(context, attrs);
        setWidgetLayoutResource(R.layout.animation_preview_widget);
        setSelectable(false);
    }

    public AnimationPreviewPreference(Context context) {
        this(context, null);
    }

    @Override
    protected void onAttached() {
        super.onAttached();
        LauncherPrefs.getPrefs(getContext()).registerOnSharedPreferenceChangeListener(this);
    }

    @Override
    protected void onDetached() {
        LauncherPrefs.getPrefs(getContext()).unregisterOnSharedPreferenceChangeListener(this);
        super.onDetached();
    }

    @Override
    public void onBindViewHolder(PreferenceViewHolder holder) {
        super.onBindViewHolder(holder);
        AnimationPreviewView preview = (AnimationPreviewView)
                holder.findViewById(R.id.animation_preview);
        if (preview == null) {
            return;
        }
        Context context = getContext();
        preview.setParameters(
                LauncherPrefs.TRANSITION_DURATION_SCALE.get(context),
                LauncherPrefs.TRANSITION_GESTURE_SENSITIVITY.get(context),
                LauncherPrefs.TRANSITION_VELOCITY_SCALE.get(context),
                LauncherPrefs.TRANSITION_SPRING_STIFFNESS.get(context),
                LauncherPrefs.TRANSITION_SPRING_DAMPING.get(context),
                LauncherPrefs.TRANSITION_OFFSET_X.get(context),
                LauncherPrefs.TRANSITION_OFFSET_Y.get(context),
                LauncherPrefs.TRANSITION_DEPTH.get(context),
                LauncherPrefs.TRANSITION_ICON_SCALE.get(context),
                LauncherPrefs.TRANSITION_TASK_SCALE.get(context),
                LauncherPrefs.TRANSITION_MOTION_PROFILE.get(context));
    }

    @Override
    public void onSharedPreferenceChanged(SharedPreferences preferences, String key) {
        if (key != null && (key.startsWith("pref_transition_"))) {
            notifyChanged();
        }
    }
}
