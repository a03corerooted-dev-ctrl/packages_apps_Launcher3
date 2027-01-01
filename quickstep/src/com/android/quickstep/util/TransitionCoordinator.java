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

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.EnumMap;
import java.util.Map;

/**
 * Coordinates ownership of properties shared by gesture and launcher transitions.
 *
 * A lease is a generation-scoped capability. Once another owner claims the same channel, callbacks
 * holding the previous lease become stale and must stop writing to that channel.
 */
public final class TransitionCoordinator {

    public enum Channel {
        TASK_SURFACE_TRANSFORM,
        TASK_VIEW_TRANSFORM,
        RECENTS_SCROLL,
        LAUNCHER_CONTENT
    }

    public enum Owner {
        GESTURE,
        TASK_DISMISS,
        TASK_LAUNCH,
        RECENTS_LAYOUT,
        HOME_TRANSITION
    }

    /** Immutable state passed when ownership is transferred between transition controllers. */
    public static final class TransitionState {
        public final float progress;
        public final float velocityX;
        public final float velocityY;
        @Nullable public final String fromState;
        @Nullable public final String toState;

        public TransitionState(float progress, float velocityX, float velocityY,
                @Nullable String fromState, @Nullable String toState) {
            this.progress = clamp(progress);
            this.velocityX = finiteOrZero(velocityX);
            this.velocityY = finiteOrZero(velocityY);
            this.fromState = fromState;
            this.toState = toState;
        }

        private static float clamp(float value) {
            return Math.max(0f, Math.min(1f, finiteOrZero(value)));
        }

        private static float finiteOrZero(float value) {
            return Float.isFinite(value) ? value : 0f;
        }
    }

    /** Capability held by the current writer for one channel. */
    public static final class Lease {
        public final Channel channel;
        public final Owner owner;
        private final long mGeneration;
        @Nullable public volatile TransitionState state;

        private Lease(Channel channel, Owner owner, long generation,
                @Nullable TransitionState state) {
            this.channel = channel;
            this.owner = owner;
            mGeneration = generation;
            this.state = state;
        }
    }

    private static final class ChannelState {
        long generation;
        @Nullable Lease lease;
    }

    private final Map<Channel, ChannelState> mChannels = new EnumMap<>(Channel.class);

    public TransitionCoordinator() {
        for (Channel channel : Channel.values()) {
            mChannels.put(channel, new ChannelState());
        }
    }

    /**
     * Claims a channel for a new writer. Existing leases are invalidated immediately.
     * Callers must check {@link #isCurrent(Lease)} before every asynchronous write.
     */
    @NonNull
    public synchronized Lease claim(@NonNull Channel channel, @NonNull Owner owner) {
        return claim(channel, owner, null);
    }

    private Lease claim(@NonNull Channel channel, @NonNull Owner owner,
            @Nullable TransitionState transitionState) {
        ChannelState channelState = mChannels.get(channel);
        Lease lease = new Lease(channel, owner, ++channelState.generation, transitionState);
        channelState.lease = lease;
        return lease;
    }

    /**
     * Transfers a channel only if the supplied lease still owns it.
     * Returns null when the caller has already been superseded.
     */
    @Nullable
    public synchronized Lease transfer(@NonNull Lease current, @NonNull Owner nextOwner,
            @Nullable TransitionState state) {
        if (!isCurrent(current)) {
            return null;
        }
        return claim(current.channel, nextOwner,
                state != null ? state : current.state);
    }

    /** Updates the transferable snapshot while retaining the current lease capability. */
    public synchronized boolean updateState(@Nullable Lease lease,
            @Nullable TransitionState state) {
        if (!isCurrent(lease)) {
            return false;
        }
        lease.state = state;
        return true;
    }

    /** Returns the current capability for a channel, if it has an owner. */
    @Nullable
    public synchronized Lease getCurrentLease(@NonNull Channel channel) {
        ChannelState state = mChannels.get(channel);
        return state == null ? null : state.lease;
    }

    public synchronized boolean isCurrent(@Nullable Lease lease) {
        if (lease == null) {
            return false;
        }
        ChannelState state = mChannels.get(lease.channel);
        return state != null && state.lease == lease
                && state.generation == lease.mGeneration;
    }

    /** Releases a channel only when the supplied lease is still its current owner. */
    public synchronized void release(@Nullable Lease lease) {
        if (isCurrent(lease)) {
            ChannelState state = mChannels.get(lease.channel);
            state.lease = null;
            state.generation++;
        }
    }

    @Nullable
    public synchronized Owner getOwner(@NonNull Channel channel) {
        ChannelState state = mChannels.get(channel);
        return state.lease == null ? null : state.lease.owner;
    }
}
