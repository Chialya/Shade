/*
 * Copyright (C) 2019 The Android Open Source Project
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

package com.android.quickstep.util

import android.content.Context
import com.android.launcher3.Alarm
import com.android.launcher3.R
import com.android.launcher3.compat.AccessibilityManagerCompat
import kotlin.math.abs
import kotlin.math.max

/**
 * Given positions along x- or y-axis, tracks velocity and acceleration and determines when there is
 * a pause in motion.
 */
class MotionPauseDetector @JvmOverloads constructor(
    private val mContext: Context,
    /** Used for gestures that require a more explicit pause. */
    private val mMakePauseHarderToTrigger: Boolean = false
) {
    private val mSpeedVerySlow: Float
    private val mSpeedSlow: Float
    private val mSpeedSomewhatFast: Float
    private val mSpeedFast: Float
    private val mForcePauseTimeout = Alarm()

    private var mPreviousTime: Long? = null
    private var mPreviousPosition: Float? = null
    private var mPreviousVelocity: Float? = null
    private var mFirstPosition: Float? = null

    private var mOnMotionPauseListener: OnMotionPauseListener? = null
    private var mIsPaused = false

    // Bias more for the first pause to make it feel extra responsive.
    private var mHasEverBeenPaused = false

    /** @see setDisallowPause */
    private var mDisallowPause = false

    // Time at which speed became < mSpeedSlow (only used if mMakePauseHarderToTrigger == true).
    private var mSlowStartTime = 0L

    init {
        val res = mContext.resources
        mSpeedVerySlow = res.getDimension(R.dimen.motion_pause_detector_speed_very_slow)
        mSpeedSlow = res.getDimension(R.dimen.motion_pause_detector_speed_slow)
        mSpeedSomewhatFast = res.getDimension(R.dimen.motion_pause_detector_speed_somewhat_fast)
        mSpeedFast = res.getDimension(R.dimen.motion_pause_detector_speed_fast)
        mForcePauseTimeout.setOnAlarmListener { updatePaused(true /* isPaused */) }
    }

    /**
     * Get callbacks for when motion pauses and resumes.
     */
    fun setOnMotionPauseListener(listener: OnMotionPauseListener?) {
        mOnMotionPauseListener = listener
    }

    /**
     * @param disallowPause If true, we will not detect any pauses until this is set to false again.
     */
    fun setDisallowPause(disallowPause: Boolean) {
        mDisallowPause = disallowPause
        updatePaused(mIsPaused)
    }

    /**
     * Computes velocity and acceleration to determine whether the motion is paused.
     * @param position The x or y component of the motion being tracked.
     *
     * TODO: Use historical positions as well, e.g. [android.view.MotionEvent.getHistoricalY].
     */
    fun addPosition(position: Float, time: Long) {
        if (mFirstPosition == null) {
            mFirstPosition = position
        }
        mForcePauseTimeout.setAlarm(
            if (mMakePauseHarderToTrigger) HARDER_TRIGGER_TIMEOUT else FORCE_PAUSE_TIMEOUT)
        val previousTime = mPreviousTime
        val previousPosition = mPreviousPosition
        if (previousTime != null && previousPosition != null) {
            val changeInTime = max(1L, time - previousTime)
            val changeInPosition = position - previousPosition
            val velocity = changeInPosition / changeInTime
            val previousVelocity = mPreviousVelocity
            if (previousVelocity != null) {
                checkMotionPaused(velocity, previousVelocity, time)
            }
            mPreviousVelocity = velocity
        }
        mPreviousTime = time
        mPreviousPosition = position
    }

    private fun checkMotionPaused(velocity: Float, prevVelocity: Float, time: Long) {
        val speed = abs(velocity)
        val previousSpeed = abs(prevVelocity)
        var isPaused: Boolean
        if (mIsPaused) {
            // Continue to be paused until moving at a fast speed.
            isPaused = speed < mSpeedFast || previousSpeed < mSpeedFast
        } else {
            if ((velocity < 0) != (prevVelocity < 0)) {
                // We're just changing directions, not necessarily stopping.
                isPaused = false
            } else {
                isPaused = speed < mSpeedVerySlow && previousSpeed < mSpeedVerySlow
                if (!isPaused && !mHasEverBeenPaused) {
                    // We want to be more aggressive about detecting the first pause to ensure it
                    // feels as responsive as possible; getting two very slow speeds back to back
                    // takes too long, so also check for a rapid deceleration.
                    val isRapidDeceleration = speed < previousSpeed * RAPID_DECELERATION_FACTOR
                    isPaused = isRapidDeceleration && speed < mSpeedSomewhatFast
                }
                if (mMakePauseHarderToTrigger) {
                    if (speed < mSpeedSlow) {
                        if (mSlowStartTime == 0L) {
                            mSlowStartTime = time
                        }
                        isPaused = time - mSlowStartTime >= HARDER_TRIGGER_TIMEOUT
                    } else {
                        mSlowStartTime = 0
                        isPaused = false
                    }
                }
            }
        }
        updatePaused(isPaused)
    }

    private fun updatePaused(paused: Boolean) {
        val isPaused = if (mDisallowPause) false else paused
        if (mIsPaused != isPaused) {
            mIsPaused = isPaused
            if (mIsPaused) {
                AccessibilityManagerCompat.sendPauseDetectedEventToTest(mContext)
                mHasEverBeenPaused = true
            }
            mOnMotionPauseListener?.onMotionPauseChanged(mIsPaused)
        }
    }

    fun clear() {
        mPreviousTime = null
        mPreviousPosition = null
        mPreviousVelocity = null
        mFirstPosition = null
        setOnMotionPauseListener(null)
        mIsPaused = false
        mHasEverBeenPaused = false
        mSlowStartTime = 0
        mForcePauseTimeout.cancelAlarm()
    }

    fun isPaused(): Boolean = mIsPaused

    fun interface OnMotionPauseListener {
        fun onMotionPauseChanged(isPaused: Boolean)
    }

    private companion object {
        // The percentage of the previous speed that determines whether this is a rapid deceleration.
        // The bigger this number, the easier it is to trigger the first pause.
        const val RAPID_DECELERATION_FACTOR = 0.6f

        /** If no motion is added for this amount of time, assume the motion has paused. */
        const val FORCE_PAUSE_TIMEOUT = 300L

        /**
         * After [mMakePauseHarderToTrigger], must
         * move slowly for this long to trigger a pause.
         */
        const val HARDER_TRIGGER_TIMEOUT = 400L
    }
}
