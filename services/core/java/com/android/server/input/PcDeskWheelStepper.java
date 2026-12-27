/*
 * Copyright (C) 2026 The LineageOS Project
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

package com.android.server.input;

import com.android.internal.annotations.GuardedBy;

/**
 * Turns the scroll of Ctrl+Meta+wheel (#486) into desk steps: one whole notch is one step. A wheel
 * with a high resolution sends many small amounts, so they add up until they make a notch. A step
 * is followed by a short cooldown, in which the scroll is dropped, so a fast spin does not skip
 * through every desk. A pause or a turn in the other direction starts the count again.
 */
final class PcDeskWheelStepper {
    static final int STEP_PREVIOUS = -1;
    static final int STEP_NONE = 0;
    static final int STEP_NEXT = 1;

    private static final long COOLDOWN_MS = 250;
    private static final long IDLE_RESET_MS = 500;

    private final Object mLock = new Object();

    @GuardedBy("mLock")
    private float mPending;
    @GuardedBy("mLock")
    private long mLastScrollMs;
    @GuardedBy("mLock")
    private long mLastStepMs = Long.MIN_VALUE / 2;

    /**
     * Adds one scroll event (AXIS_VSCROLL, positive when the wheel turns up) and tells the step to
     * take now. Wheel up goes to the previous desk and wheel down to the next one.
     */
    int addScroll(float vscroll, long nowMs) {
        synchronized (mLock) {
            if (nowMs - mLastScrollMs > IDLE_RESET_MS || vscroll * mPending < 0) {
                mPending = 0;
            }
            mLastScrollMs = nowMs;
            if (nowMs - mLastStepMs < COOLDOWN_MS) {
                mPending = 0;
                return STEP_NONE;
            }
            mPending += vscroll;
            if (Math.abs(mPending) < 1f) {
                return STEP_NONE;
            }
            final int step = mPending > 0 ? STEP_PREVIOUS : STEP_NEXT;
            mPending = 0;
            mLastStepMs = nowMs;
            return step;
        }
    }
}
