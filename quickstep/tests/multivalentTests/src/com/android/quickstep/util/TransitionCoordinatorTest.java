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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class TransitionCoordinatorTest {

    @Test
    public void claimInvalidatesPreviousOwner() {
        TransitionCoordinator coordinator = new TransitionCoordinator();
        TransitionCoordinator.Lease gesture = coordinator.claim(
                TransitionCoordinator.Channel.TASK_SURFACE_TRANSFORM,
                TransitionCoordinator.Owner.GESTURE);

        TransitionCoordinator.Lease dismiss = coordinator.claim(
                TransitionCoordinator.Channel.TASK_SURFACE_TRANSFORM,
                TransitionCoordinator.Owner.TASK_DISMISS);

        assertFalse(coordinator.isCurrent(gesture));
        assertTrue(coordinator.isCurrent(dismiss));
        assertEquals(TransitionCoordinator.Owner.TASK_DISMISS,
                coordinator.getOwner(TransitionCoordinator.Channel.TASK_SURFACE_TRANSFORM));
    }

    @Test
    public void releaseDoesNotClearNewerOwner() {
        TransitionCoordinator coordinator = new TransitionCoordinator();
        TransitionCoordinator.Lease first = coordinator.claim(
                TransitionCoordinator.Channel.TASK_VIEW_TRANSFORM,
                TransitionCoordinator.Owner.GESTURE);
        TransitionCoordinator.Lease second = coordinator.claim(
                TransitionCoordinator.Channel.TASK_VIEW_TRANSFORM,
                TransitionCoordinator.Owner.TASK_LAUNCH);

        coordinator.release(first);

        assertTrue(coordinator.isCurrent(second));
        assertEquals(TransitionCoordinator.Owner.TASK_LAUNCH,
                coordinator.getOwner(TransitionCoordinator.Channel.TASK_VIEW_TRANSFORM));
    }

    @Test
    public void transferPreservesProgressAndVelocity() {
        TransitionCoordinator coordinator = new TransitionCoordinator();
        TransitionCoordinator.Lease first = coordinator.claim(
                TransitionCoordinator.Channel.TASK_SURFACE_TRANSFORM,
                TransitionCoordinator.Owner.GESTURE);
        TransitionCoordinator.TransitionState state =
                new TransitionCoordinator.TransitionState(0.42f, 1.5f, -0.75f, "app", "home");

        TransitionCoordinator.Lease transferred = coordinator.transfer(
                first, TransitionCoordinator.Owner.HOME_TRANSITION, state);

        assertFalse(coordinator.isCurrent(first));
        assertTrue(coordinator.isCurrent(transferred));
        assertSame(state, transferred.state);
        assertEquals(0.42f, transferred.state.progress, 0f);
        assertEquals(1.5f, transferred.state.velocityX, 0f);
        assertEquals(-0.75f, transferred.state.velocityY, 0f);
    }

    @Test
    public void updatedStateIsPreservedWhenOwnershipIsTransferred() {
        TransitionCoordinator coordinator = new TransitionCoordinator();
        TransitionCoordinator.Lease gesture = coordinator.claim(
                TransitionCoordinator.Channel.TASK_SURFACE_TRANSFORM,
                TransitionCoordinator.Owner.GESTURE);
        TransitionCoordinator.TransitionState initial =
                new TransitionCoordinator.TransitionState(0.2f, 0f, 0f, null, null);
        assertTrue(coordinator.updateState(gesture, initial));

        TransitionCoordinator.TransitionState latest =
                new TransitionCoordinator.TransitionState(0.68f, 0f, 1.25f, null, "HOME");
        assertTrue(coordinator.updateState(gesture, latest));

        TransitionCoordinator.Lease next = coordinator.transfer(
                gesture, TransitionCoordinator.Owner.GESTURE, null);

        assertFalse(coordinator.isCurrent(gesture));
        assertTrue(coordinator.isCurrent(next));
        assertSame(latest, next.state);
        assertEquals(0.68f, next.state.progress, 0f);
        assertEquals(1.25f, next.state.velocityY, 0f);
    }

    @Test
    public void staleLeaseCannotUpdateTransitionState() {
        TransitionCoordinator coordinator = new TransitionCoordinator();
        TransitionCoordinator.Lease stale = coordinator.claim(
                TransitionCoordinator.Channel.TASK_SURFACE_TRANSFORM,
                TransitionCoordinator.Owner.GESTURE);
        coordinator.claim(TransitionCoordinator.Channel.TASK_SURFACE_TRANSFORM,
                TransitionCoordinator.Owner.TASK_LAUNCH);

        assertFalse(coordinator.updateState(stale,
                new TransitionCoordinator.TransitionState(0.5f, 0f, 0f, null, null)));
    }

    @Test
    public void staleLeaseCannotTransferOwnership() {
        TransitionCoordinator coordinator = new TransitionCoordinator();
        TransitionCoordinator.Lease first = coordinator.claim(
                TransitionCoordinator.Channel.RECENTS_SCROLL,
                TransitionCoordinator.Owner.GESTURE);
        coordinator.claim(TransitionCoordinator.Channel.RECENTS_SCROLL,
                TransitionCoordinator.Owner.RECENTS_LAYOUT);

        assertNull(coordinator.transfer(first, TransitionCoordinator.Owner.HOME_TRANSITION, null));
    }

    @Test
    public void channelsHaveIndependentOwnership() {
        TransitionCoordinator coordinator = new TransitionCoordinator();
        TransitionCoordinator.Lease surface = coordinator.claim(
                TransitionCoordinator.Channel.TASK_SURFACE_TRANSFORM,
                TransitionCoordinator.Owner.GESTURE);
        TransitionCoordinator.Lease scroll = coordinator.claim(
                TransitionCoordinator.Channel.RECENTS_SCROLL,
                TransitionCoordinator.Owner.RECENTS_LAYOUT);

        assertTrue(coordinator.isCurrent(surface));
        assertTrue(coordinator.isCurrent(scroll));
    }

    @Test
    public void transitionStateClampsInvalidProgressAndVelocity() {
        TransitionCoordinator.TransitionState state =
                new TransitionCoordinator.TransitionState(2f, Float.NaN, Float.POSITIVE_INFINITY,
                        "app", "recents");

        assertEquals(1f, state.progress, 0f);
        assertEquals(0f, state.velocityX, 0f);
        assertEquals(0f, state.velocityY, 0f);
    }
}
