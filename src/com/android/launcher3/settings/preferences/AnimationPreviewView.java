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

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;
import android.view.animation.Interpolator;
import android.view.animation.LinearInterpolator;
import android.view.animation.PathInterpolator;

import androidx.annotation.Nullable;

/** Lightweight animated model of an app-to-overview transition. */
public final class AnimationPreviewView extends View {

    private static final Interpolator FLUID_INTERPOLATOR =
            new PathInterpolator(0.22f, 0f, 0.2f, 1f);
    private static final Interpolator FLOW_VELOCITY_INTERPOLATOR =
            new PathInterpolator(0.08f, 0f, 0.48f, 1f);
    private static final Interpolator BALANCED_INTERPOLATOR =
            new PathInterpolator(0.4f, 0f, 0.2f, 1f);

    private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF mBounds = new RectF();
    private ValueAnimator mAnimator;
    private float mTime;

    private int mDurationScale = 100;
    private int mGestureSensitivity = 100;
    private int mVelocityScale = 100;
    private int mStiffness = 200;
    private int mDamping = 50;
    private int mOffsetX;
    private int mOffsetY;
    private int mDepth = 50;
    private int mIconScale = 100;
    private int mTaskScale = 100;
    private String mMotionProfile = "fluid";

    public AnimationPreviewView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
    }

    public void setParameters(int durationScale, int gestureSensitivity, int velocityScale,
            int stiffness, int damping, int offsetX, int offsetY, int depth, int iconScale,
            int taskScale, String motionProfile) {
        mDurationScale = clamp(durationScale, 70, 140);
        mGestureSensitivity = clamp(gestureSensitivity, 70, 130);
        mVelocityScale = clamp(velocityScale, 0, 200);
        mStiffness = clamp(stiffness, 100, 400);
        mDamping = clamp(damping, 25, 100);
        mOffsetX = clamp(offsetX, -80, 80);
        mOffsetY = clamp(offsetY, -80, 80);
        mDepth = clamp(depth, 0, 100);
        mIconScale = clamp(iconScale, 70, 130);
        mTaskScale = clamp(taskScale, 85, 115);
        mMotionProfile = motionProfile == null ? "fluid" : motionProfile;
        restartAnimator();
        invalidate();
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        restartAnimator();
    }

    @Override
    protected void onDetachedFromWindow() {
        if (mAnimator != null) {
            mAnimator.cancel();
            mAnimator = null;
        }
        super.onDetachedFromWindow();
    }

    private void restartAnimator() {
        if (!isAttachedToWindow()) {
            return;
        }
        if (mAnimator != null) {
            mAnimator.cancel();
        }
        float profileDurationScale = "flow_velocity".equals(mMotionProfile)
                ? 0.92f : "balanced".equals(mMotionProfile) ? 1.08f : 1f;
        float profileSensitivityScale = "flow_velocity".equals(mMotionProfile)
                ? 1.08f : "balanced".equals(mMotionProfile) ? 0.94f : 1f;
        float effectiveSensitivity = Math.max(50f,
                mGestureSensitivity * profileSensitivityScale);
        long duration = Math.round(900f * mDurationScale / 100f
                * profileDurationScale * 100f / effectiveSensitivity);
        mAnimator = ValueAnimator.ofFloat(0f, 1f);
        mAnimator.setDuration(Math.max(420, Math.min(1500, duration)));
        mAnimator.setRepeatCount(ValueAnimator.INFINITE);
        mAnimator.setRepeatMode(ValueAnimator.REVERSE);
        mAnimator.setInterpolator(new LinearInterpolator());
        mAnimator.addUpdateListener(animation -> {
            mTime = (float) animation.getAnimatedValue();
            invalidate();
        });
        mAnimator.start();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        final float density = getResources().getDisplayMetrics().density;
        final float width = getWidth();
        final float height = getHeight();
        if (width <= 0 || height <= 0) {
            return;
        }

        mPaint.setColor(0xFF171A20);
        mBounds.set(0, 0, width, height);
        canvas.drawRoundRect(mBounds, 18f * density, 18f * density, mPaint);

        float time = getResponseProgress(mTime);
        float cardWidth = width * 0.39f;
        float cardHeight = height * 0.70f;
        float centerX = width * 0.53f
                + mOffsetX * density * 0.42f * time;
        float centerY = height * 0.53f
                + mOffsetY * density * 0.32f * time;
        float depthScale = 1f + ((mDepth - 50) / 50f) * 0.08f;
        float configuredScale = (mTaskScale / 100f) * depthScale;
        float scale = 1f + (configuredScale - 1f) * time;
        cardWidth *= scale;
        cardHeight *= scale;

        // Background task cards communicate the overview stack without using static artwork.
        drawCard(canvas, centerX - cardWidth * 0.56f, centerY - cardHeight * 0.07f,
                cardWidth, cardHeight, 0xFF3A414D, 0.42f);
        drawCard(canvas, centerX - cardWidth * 0.28f, centerY - cardHeight * 0.035f,
                cardWidth, cardHeight, 0xFF596575, 0.72f);
        drawCard(canvas, centerX, centerY, cardWidth, cardHeight, 0xFFE8EDF5, 1f);

        float iconRadius = Math.min(cardWidth, cardHeight) * 0.105f * mIconScale / 100f;
        float iconX = centerX - cardWidth * 0.34f;
        float iconY = centerY - cardHeight * 0.34f;
        mPaint.setColor(0xFF6E9CEB);
        canvas.drawCircle(iconX, iconY, iconRadius, mPaint);
        mPaint.setColor(0xFFFFFFFF);
        canvas.drawCircle(iconX, iconY, iconRadius * 0.38f, mPaint);

        mPaint.setColor(0xFFB7C1D0);
        mBounds.set(centerX - cardWidth * 0.34f, centerY - cardHeight * 0.10f,
                centerX + cardWidth * 0.30f, centerY - cardHeight * 0.045f);
        canvas.drawRoundRect(mBounds, 3f * density, 3f * density, mPaint);
        mPaint.setColor(0xFFD0D7E1);
        mBounds.set(centerX - cardWidth * 0.34f, centerY + cardHeight * 0.02f,
                centerX + cardWidth * 0.18f, centerY + cardHeight * 0.065f);
        canvas.drawRoundRect(mBounds, 3f * density, 3f * density, mPaint);
    }

    private void drawCard(Canvas canvas, float centerX, float centerY, float width,
            float height, int color, float alpha) {
        mPaint.setColor(color);
        mPaint.setAlpha(Math.round(255f * alpha));
        mBounds.set(centerX - width / 2f, centerY - height / 2f,
                centerX + width / 2f, centerY + height / 2f);
        canvas.drawRoundRect(mBounds, 14f * getResources().getDisplayMetrics().density, 
                14f * getResources().getDisplayMetrics().density, mPaint);
        mPaint.setAlpha(255);
    }

    private float getResponseProgress(float time) {
        float t = Math.max(0f, Math.min(1f, time));
        Interpolator profileInterpolator = FLUID_INTERPOLATOR;
        if ("flow_velocity".equals(mMotionProfile)) {
            profileInterpolator = FLOW_VELOCITY_INTERPOLATOR;
        } else if ("balanced".equals(mMotionProfile)) {
            profileInterpolator = BALANCED_INTERPOLATOR;
        }
        float baseProgress = profileInterpolator.getInterpolation(t);
        float stiffness = (float) Math.sqrt(mStiffness / 200f);
        float damping = mDamping <= 50
                ? 0.5f + (mDamping - 25) / 50f
                : 1f + (mDamping - 50) / 100f;
        float profileVelocityScale = "flow_velocity".equals(mMotionProfile)
                ? 1.2f : "balanced".equals(mMotionProfile) ? 0.85f : 1f;
        float velocity = mVelocityScale / 100f * profileVelocityScale;
        float springEnvelope = (float) Math.exp(-damping * 5f * t);
        float springOffset = (float) Math.sin(stiffness * 6f * t)
                * springEnvelope * velocity * 0.10f;
        return Math.max(0f, Math.min(1.12f, baseProgress + springOffset));
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }
}
