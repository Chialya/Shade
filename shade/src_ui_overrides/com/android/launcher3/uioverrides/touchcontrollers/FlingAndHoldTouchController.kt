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

package com.android.launcher3.uioverrides.touchcontrollers

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.os.Handler
import android.os.Looper
import android.os.SystemClock.uptimeMillis
import android.util.Log
import android.view.MotionEvent
import android.view.ViewConfiguration
import amirz.shade.customization.GesturePrefs
import amirz.shade.services.GlobalActionService
import amirz.shade.util.HapticFeedback
import com.android.launcher3.Launcher
import com.android.launcher3.LauncherState
import com.android.launcher3.LauncherState.Companion.ALL_APPS
import com.android.launcher3.LauncherState.Companion.NORMAL
import com.android.launcher3.LauncherState.Companion.OVERVIEW
import com.android.launcher3.LauncherStateManager.Companion.ANIM_ALL
import com.android.launcher3.anim.AnimatorSetBuilder
import com.android.launcher3.anim.AnimatorSetBuilder.Companion.ANIM_ALL_APPS_FADE
import com.android.launcher3.anim.AnimatorSetBuilder.Companion.ANIM_VERTICAL_PROGRESS
import com.android.launcher3.anim.AnimatorSetBuilder.Companion.ANIM_WORKSPACE_FADE
import com.android.launcher3.anim.AnimatorSetBuilder.Companion.ANIM_WORKSPACE_SCALE
import com.android.launcher3.anim.AnimatorSetBuilder.Companion.ANIM_WORKSPACE_TRANSLATE
import com.android.launcher3.anim.Interpolators.DEACCEL_3
import com.android.quickstep.util.MotionPauseDetector

/**
 * Touch controller which handles swipe and hold to go to Overview
 */
class FlingAndHoldTouchController(l: Launcher) :
    PortraitStatesTouchController(l, false /* allowDragToOverview */) {

    private val mMotionPauseDetector = MotionPauseDetector(l)
    private val mMotionPauseMinDisplacement = ViewConfiguration.get(l).scaledTouchSlop.toFloat()
    private val mMotionPauseMaxDisplacement = shiftRange * MAX_DISPLACEMENT_PERCENT
    private var mAnimateToRecents = false
    private var mTrackPause = false

    override fun getAtomicDuration(): Long = ATOMIC_DURATION_FROM_PAUSED_TO_OVERVIEW

    override fun onDragStart(start: Boolean) {
        mTrackPause = true
        mMotionPauseDetector.clear()
        super.onDragStart(start)

        mAnimateToRecents = false
        if (start && handlingOverviewAnim()) {
            mMotionPauseDetector.setOnMotionPauseListener { isPaused ->
                if (isPaused) {
                    Log.d(TAG, "Pause detected, opening recents")
                    mAnimateToRecents = true
                    setBlockTouch(true)
                    simulateLiftFinger()
                }
            }
        }
    }

    private fun simulateLiftFinger() {
        val ev = MotionEvent.obtain(uptimeMillis(), uptimeMillis(),
                MotionEvent.ACTION_UP, mDetector.downX.toFloat(), mDetector.downY.toFloat(), 0)
        mDetector.onTouchEvent(ev)
        ev.recycle()
    }

    /**
     * @return Whether we are handling the overview animation, rather than
     * having it as part of the existing animation to the target state.
     */
    private fun handlingOverviewAnim(): Boolean {
        return mStartState === NORMAL && GlobalActionService.isRunning() &&
                GesturePrefs.isOn(mLauncher, GesturePrefs.SWIPE_HOLD)
    }

    override fun getAnimatorSetBuilderForStates(
        fromState: LauncherState,
        toState: LauncherState
    ): AnimatorSetBuilder {
        if (fromState === NORMAL && toState === ALL_APPS) {
            val builder = AnimatorSetBuilder()
            // Get workspace out of the way quickly, to prepare for potential pause.
            builder.setInterpolator(ANIM_WORKSPACE_SCALE, DEACCEL_3)
            builder.setInterpolator(ANIM_WORKSPACE_TRANSLATE, DEACCEL_3)
            builder.setInterpolator(ANIM_WORKSPACE_FADE, DEACCEL_3)
            return builder
        }
        return super.getAnimatorSetBuilderForStates(fromState, toState)
    }

    override fun onDrag(displacement: Float, event: MotionEvent): Boolean {
        val upDisplacement = -displacement
        if (upDisplacement > mMotionPauseMaxDisplacement) {
            mTrackPause = false
            mMotionPauseDetector.clear()
        } else if (mTrackPause) {
            mMotionPauseDetector.setDisallowPause(upDisplacement < mMotionPauseMinDisplacement)
            mMotionPauseDetector.addPosition(displacement, event.eventTime)
        }
        return super.onDrag(displacement, event)
    }

    override fun onDragEnd(velocity: Float) {
        if (mAnimateToRecents) {
            Log.d(TAG, "Starting recents launch animation")
            val builder = AnimatorSetBuilder()
            builder.setInterpolator(ANIM_VERTICAL_PROGRESS, DEACCEL_3)
            builder.setInterpolator(ANIM_ALL_APPS_FADE, DEACCEL_3)
            val stateManager = mLauncher.stateManager
            val overviewAnim = stateManager.createAtomicAnimation(
                    stateManager.currentStableState, OVERVIEW, builder,
                    ANIM_ALL, ATOMIC_DURATION_FROM_PAUSED_TO_OVERVIEW)
            overviewAnim.addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    mLauncher.stateManager.goToState(NORMAL)
                    setBlockTouch(false)
                }
            })
            overviewAnim.start()
            HapticFeedback.vibrate(mLauncher)
            Handler(Looper.getMainLooper()).postDelayed({ GlobalActionService.openRecents() },
                    ATOMIC_DURATION_FROM_PAUSED_TO_RECENTS)
        } else {
            super.onDragEnd(velocity)
        }
        mMotionPauseDetector.clear()
    }

    override fun updateAnimatorBuilderOnReinit(builder: AnimatorSetBuilder) {
        if (handlingOverviewAnim()) {
            // We don't want the state transition to all apps to animate overview,
            // as that will cause a jump after our atomic animation.
            builder.addFlag(AnimatorSetBuilder.FLAG_DONT_ANIMATE_OVERVIEW)
        }
    }

    companion object {
        private const val TAG = "FlingAndHoldTouchController"

        private const val ATOMIC_DURATION_FROM_PAUSED_TO_OVERVIEW = 295L
        private const val ATOMIC_DURATION_FROM_PAUSED_TO_RECENTS = 120L

        private const val MAX_DISPLACEMENT_PERCENT = 0.25f
    }
}
