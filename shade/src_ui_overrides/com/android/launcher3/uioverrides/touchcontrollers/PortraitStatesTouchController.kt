/*
 * Copyright (C) 2018 The Android Open Source Project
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

import android.animation.TimeInterpolator
import android.animation.ValueAnimator
import android.view.MotionEvent
import android.view.animation.Interpolator
import com.android.launcher3.AbstractFloatingView
import com.android.launcher3.AbstractFloatingView.Companion.TYPE_ACCESSIBLE
import com.android.launcher3.Launcher
import com.android.launcher3.LauncherState
import com.android.launcher3.LauncherState.Companion.ALL_APPS
import com.android.launcher3.LauncherState.Companion.NORMAL
import com.android.launcher3.LauncherState.Companion.OVERVIEW
import com.android.launcher3.LauncherStateManager.AnimationComponents
import com.android.launcher3.anim.AnimatorSetBuilder
import com.android.launcher3.anim.AnimatorSetBuilder.Companion.ANIM_ALL_APPS_FADE
import com.android.launcher3.anim.AnimatorSetBuilder.Companion.ANIM_OVERVIEW_FADE
import com.android.launcher3.anim.AnimatorSetBuilder.Companion.ANIM_VERTICAL_PROGRESS
import com.android.launcher3.anim.Interpolators
import com.android.launcher3.anim.Interpolators.ACCEL
import com.android.launcher3.anim.Interpolators.DEACCEL
import com.android.launcher3.anim.Interpolators.LINEAR
import com.android.launcher3.config.BaseFlags.Companion.QUICKSTEP_SPRINGS
import com.android.launcher3.touch.AbstractStateChangeTouchController
import com.android.launcher3.touch.SingleAxisSwipeDetector
import com.android.launcher3.uioverrides.states.OverviewState
import kotlin.math.min
import kotlin.math.sign

/**
 * Touch controller for handling various state transitions in portrait UI.
 */
open class PortraitStatesTouchController(
    l: Launcher,
    private val mAllowDragToOverview: Boolean
) : AbstractStateChangeTouchController(l, SingleAxisSwipeDetector.VERTICAL) {

    private val mAllAppsInterpolatorWrapper = InterpolatorWrapper()

    // If true, we will finish the current animation instantly on second touch.
    private var mFinishFastOnSecondTouch = false

    private var mBlockTouch = false

    protected fun setBlockTouch(blockTouch: Boolean) {
        mBlockTouch = blockTouch
    }

    override fun canInterceptTouch(ev: MotionEvent): Boolean {
        if (mBlockTouch) {
            return false
        }
        if (mCurrentAnimation != null) {
            if (mFinishFastOnSecondTouch) {
                // TODO: Animate to finish instead.
                mCurrentAnimation!!.skipToEnd()
            }

            // If we are already animating from a previous state, we can intercept.
            return true
        }
        if (mLauncher.isInState(ALL_APPS)) {
            // In all-apps only listen if the container cannot scroll itself
            if (!mLauncher.appsView.shouldContainerScroll(ev)) {
                return false
            }
        } else {
            // If we are swiping to all apps instead of overview, allow it from anywhere.
            val interceptAnywhere = mLauncher.isInState(NORMAL) && !mAllowDragToOverview
            // For all other states, only listen if the event originated below the hotseat height
            if (!interceptAnywhere && !isTouchOverHotseat(mLauncher, ev)) {
                return false
            }
        }
        return AbstractFloatingView.getTopOpenViewWithType(mLauncher, TYPE_ACCESSIBLE) == null
    }

    override fun getTargetState(fromState: LauncherState, isDragTowardPositive: Boolean): LauncherState {
        return if (fromState === ALL_APPS && !isDragTowardPositive) {
            mLauncher.stateManager.lastState
        } else if (fromState === OVERVIEW) {
            if (isDragTowardPositive) ALL_APPS else NORMAL
        } else if (fromState === NORMAL && isDragTowardPositive) {
            if (mAllowDragToOverview) OVERVIEW else ALL_APPS
        } else {
            fromState
        }
    }

    private fun getNormalToOverviewAnimation(): AnimatorSetBuilder {
        mAllAppsInterpolatorWrapper.baseInterpolator = LINEAR

        val builder = AnimatorSetBuilder()
        builder.setInterpolator(ANIM_VERTICAL_PROGRESS, mAllAppsInterpolatorWrapper)
        return builder
    }

    private fun getAllAppsToOverviewAnimation(): AnimatorSetBuilder {
        val builder = AnimatorSetBuilder()
        builder.setInterpolator(ANIM_ALL_APPS_FADE, Interpolators.clampToProgress(DEACCEL,
                1 - ALL_APPS_CONTENT_FADE_THRESHOLD, 1f))
        builder.setInterpolator(ANIM_OVERVIEW_FADE, Interpolators.clampToProgress(ACCEL,
                0f, 1 - RECENTS_FADE_THRESHOLD))
        return builder
    }

    private fun getNormalToAllAppsAnimation(): AnimatorSetBuilder {
        val builder = AnimatorSetBuilder()
        builder.setInterpolator(ANIM_ALL_APPS_FADE, Interpolators.clampToProgress(ACCEL,
                0f, ALL_APPS_CONTENT_FADE_THRESHOLD))
        return builder
    }

    private fun getAllAppsToNormalAnimation(): AnimatorSetBuilder {
        val builder = AnimatorSetBuilder()
        builder.setInterpolator(ANIM_ALL_APPS_FADE, Interpolators.clampToProgress(DEACCEL,
                0f, 1f))
        return builder
    }

    override fun getAnimatorSetBuilderForStates(
        fromState: LauncherState,
        toState: LauncherState
    ): AnimatorSetBuilder {
        return if (fromState === NORMAL && toState === OVERVIEW) {
            getNormalToOverviewAnimation()
        } else if (fromState === OVERVIEW && toState === ALL_APPS) {
            getOverviewToAllAppsAnimation()
        } else if (fromState === ALL_APPS && toState === OVERVIEW) {
            getAllAppsToOverviewAnimation()
        } else if (fromState === NORMAL && toState === ALL_APPS) {
            getNormalToAllAppsAnimation()
        } else if (fromState === ALL_APPS && toState === NORMAL) {
            getAllAppsToNormalAnimation()
        } else {
            AnimatorSetBuilder()
        }
    }

    override fun initCurrentAnimation(@AnimationComponents animComponents: Int): Float {
        val range = shiftRange
        val maxAccuracy = (2 * range).toLong()

        val startVerticalShift = mFromState!!.getVerticalProgress(mLauncher) * range
        val endVerticalShift = mToState!!.getVerticalProgress(mLauncher) * range

        var totalShift = endVerticalShift - startVerticalShift

        val builder = if (totalShift == 0f) AnimatorSetBuilder()
                else getAnimatorSetBuilderForStates(mFromState!!, mToState!!)
        updateAnimatorBuilderOnReinit(builder)

        cancelPendingAnim()

        mCurrentAnimation = mLauncher.stateManager
                .createAnimationToNewWorkspace(mToState!!, builder, maxAccuracy, { clearState() },
                        animComponents)

        if (totalShift == 0f) {
            totalShift = (mFromState!!.ordinal - mToState!!.ordinal).toFloat().sign *
                    OverviewState.getDefaultSwipeHeight(mLauncher)
        }
        return 1 / totalShift
    }

    /**
     * Give subclasses the chance to update the animation when we re-initialize towards a new state.
     */
    protected open fun updateAnimatorBuilderOnReinit(builder: AnimatorSetBuilder) {
    }

    private fun cancelPendingAnim() {
        mPendingAnimation?.let {
            it.finish(false)
            mPendingAnimation = null
        }
    }

    override fun updateSwipeCompleteAnimation(
        animator: ValueAnimator, expectedDuration: Long,
        targetState: LauncherState, velocity: Float, isFling: Boolean
    ) {
        super.updateSwipeCompleteAnimation(animator, expectedDuration, targetState,
                velocity, isFling)
        handleFirstSwipeToOverview(animator, expectedDuration, targetState, velocity, isFling)
    }

    private fun handleFirstSwipeToOverview(
        animator: ValueAnimator, expectedDuration: Long,
        targetState: LauncherState, velocity: Float, isFling: Boolean
    ) {
        if (QUICKSTEP_SPRINGS.get() && mFromState === OVERVIEW && mToState === ALL_APPS
                && targetState === OVERVIEW) {
            mFinishFastOnSecondTouch = true
        } else if (mFromState === NORMAL && mToState === OVERVIEW && targetState === OVERVIEW) {
            mFinishFastOnSecondTouch = true
            if (isFling && expectedDuration != 0L) {
                // Update all apps interpolator to add a bit of overshoot starting from currFraction
                val currFraction = mCurrentAnimation!!.progressFraction
                mAllAppsInterpolatorWrapper.baseInterpolator = Interpolators.clampToProgress(
                        Interpolators.overshootInterpolatorForVelocity(velocity), currFraction, 1f)
                animator.setDuration(min(expectedDuration, ATOMIC_DURATION))
                        .setInterpolator(LINEAR)
            }
        } else {
            mFinishFastOnSecondTouch = false
        }
    }

    override fun onSwipeInteractionCompleted(targetState: LauncherState) {
        super.onSwipeInteractionCompleted(targetState)
        if (mStartState === NORMAL && targetState === OVERVIEW) {
            mLauncher.stateManager.goToState(NORMAL, true /* animate */)
        }
    }

    private class InterpolatorWrapper : Interpolator {

        @JvmField
        var baseInterpolator: TimeInterpolator = LINEAR

        override fun getInterpolation(v: Float): Float {
            return baseInterpolator.getInterpolation(v)
        }
    }

    companion object {
        private const val TAG = "PortraitStatesTouchCtrl"

        /**
         * The progress at which all apps content will be fully visible when swiping up from overview.
         */
        const val ALL_APPS_CONTENT_FADE_THRESHOLD = 0.08f

        /**
         * The progress at which recents will begin fading out when swiping up from overview.
         */
        private const val RECENTS_FADE_THRESHOLD = 0.88f

        @JvmStatic
        fun getOverviewToAllAppsAnimation(): AnimatorSetBuilder {
            val builder = AnimatorSetBuilder()
            builder.setInterpolator(ANIM_ALL_APPS_FADE, Interpolators.clampToProgress(ACCEL,
                    0f, ALL_APPS_CONTENT_FADE_THRESHOLD))
            builder.setInterpolator(ANIM_OVERVIEW_FADE, Interpolators.clampToProgress(DEACCEL,
                    RECENTS_FADE_THRESHOLD, 1f))
            return builder
        }

        /**
         * Whether the motion event is over the hotseat.
         *
         * @param launcher the launcher activity
         * @param ev the event to check
         * @return true if the event is over the hotseat
         */
        @JvmStatic
        fun isTouchOverHotseat(launcher: Launcher, ev: MotionEvent): Boolean {
            return ev.y >= getHotseatTop(launcher)
        }

        @JvmStatic
        fun getHotseatTop(launcher: Launcher): Int {
            val dp = launcher.deviceProfile
            val hotseatHeight = dp.hotseatBarSizePx + dp.insets.bottom
            return launcher.dragLayer.height - hotseatHeight
        }
    }
}
