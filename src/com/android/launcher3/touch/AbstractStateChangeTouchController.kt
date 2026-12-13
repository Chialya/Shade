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
package com.android.launcher3.touch

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.AnimatorSet
import android.animation.ValueAnimator
import android.os.SystemClock
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import com.android.launcher3.Launcher
import com.android.launcher3.LauncherAnimUtils
import com.android.launcher3.LauncherAnimUtils.MIN_PROGRESS_TO_ALL_APPS
import com.android.launcher3.LauncherState
import com.android.launcher3.LauncherState.Companion.ALL_APPS
import com.android.launcher3.LauncherState.Companion.NORMAL
import com.android.launcher3.LauncherState.Companion.OVERVIEW
import com.android.launcher3.LauncherStateManager.Companion.ANIM_ALL
import com.android.launcher3.LauncherStateManager.Companion.ATOMIC_OVERVIEW_SCALE_COMPONENT
import com.android.launcher3.LauncherStateManager.AnimationComponents
import com.android.launcher3.LauncherStateManager.Companion.NON_ATOMIC_COMPONENT
import com.android.launcher3.Utilities
import com.android.launcher3.anim.AnimationSuccessListener
import com.android.launcher3.anim.AnimatorPlaybackController
import com.android.launcher3.anim.AnimatorSetBuilder
import com.android.launcher3.anim.Interpolators.scrollInterpolatorForVelocity
import com.android.launcher3.config.BaseFlags.Companion.QUICKSTEP_SPRINGS
import com.android.launcher3.util.DefaultDisplay.Companion.getSingleFrameMs
import com.android.launcher3.util.FlingBlockCheck
import com.android.launcher3.util.PendingAnimation
import com.android.launcher3.util.TouchController
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sign

/**
 * TouchController for handling state changes
 */
abstract class AbstractStateChangeTouchController(
    @JvmField protected val mLauncher: Launcher,
    dir: SingleAxisSwipeDetector.Direction
) : TouchController, SingleAxisSwipeDetector.Listener {

    @JvmField
    protected val ATOMIC_DURATION: Long = getAtomicDuration()

    @JvmField
    protected val mDetector: SingleAxisSwipeDetector = SingleAxisSwipeDetector(mLauncher, this, dir)
    @JvmField
    protected val mSwipeDirection: SingleAxisSwipeDetector.Direction = dir

    private var mNoIntercept = false

    @JvmField
    protected var mStartState: LauncherState? = null
    @JvmField
    protected var mFromState: LauncherState? = null
    @JvmField
    protected var mToState: LauncherState? = null
    @JvmField
    protected var mCurrentAnimation: AnimatorPlaybackController? = null
    @JvmField
    protected var mPendingAnimation: PendingAnimation? = null

    private var mStartProgress = 0f
    // Ratio of transition process [0, 1] to drag displacement (px)
    private var mProgressMultiplier = 0f
    private var mDisplacementShift = 0f
    private var mCanBlockFling = false
    private val mFlingBlockCheck = FlingBlockCheck()

    @JvmField
    protected var mAtomicAnim: AnimatorSet? = null
    // True if we want to resume playing atomic components when mAtomicAnim completes.
    private var mScheduleResumeAtomicComponent = false
    private var mAtomicAnimAutoPlayInfo: AutoPlayAtomicAnimationInfo? = null

    private var mPassedOverviewAtomicThreshold = false
    // mAtomicAnim plays the atomic components of the state animations when we pass the threshold.
    // However, if we reinit to transition to a new state (e.g. OVERVIEW -> ALL_APPS) before the
    // atomic animation finishes, we only control the non-atomic components so that we don't
    // interfere with the atomic animation. When the atomic animation ends, we start controlling
    // the atomic components as well, using this controller.
    private var mAtomicComponentsController: AnimatorPlaybackController? = null
    private var mAtomicComponentsTargetState: LauncherState? = NORMAL

    private var mAtomicComponentsStartProgress = 0f

    protected open fun getAtomicDuration(): Long {
        return 200
    }

    protected abstract fun canInterceptTouch(ev: MotionEvent): Boolean

    final override fun onControllerInterceptTouchEvent(ev: MotionEvent): Boolean {
        if (ev.action == MotionEvent.ACTION_DOWN) {
            mNoIntercept = !canInterceptTouch(ev)
            if (mNoIntercept) {
                return false
            }

            // Now figure out which direction scroll events the controller will start
            // calling the callbacks.
            val directionsToDetectScroll: Int
            var ignoreSlopWhenSettling = false

            if (mCurrentAnimation != null) {
                directionsToDetectScroll = SingleAxisSwipeDetector.DIRECTION_BOTH
                ignoreSlopWhenSettling = true
            } else {
                directionsToDetectScroll = getSwipeDirection()
                if (directionsToDetectScroll == 0) {
                    mNoIntercept = true
                    return false
                }
            }
            mDetector.setDetectableScrollConditions(
                directionsToDetectScroll, ignoreSlopWhenSettling
            )
        }

        if (mNoIntercept) {
            return false
        }

        onControllerTouchEvent(ev)
        return mDetector.isDraggingOrSettling
    }

    private fun getSwipeDirection(): Int {
        val fromState = mLauncher.stateManager.state
        var swipeDirection = 0
        if (getTargetState(fromState, true /* isDragTowardPositive */) !== fromState) {
            swipeDirection = swipeDirection or SingleAxisSwipeDetector.DIRECTION_POSITIVE
        }
        if (getTargetState(fromState, false /* isDragTowardPositive */) !== fromState) {
            swipeDirection = swipeDirection or SingleAxisSwipeDetector.DIRECTION_NEGATIVE
        }
        return swipeDirection
    }

    final override fun onControllerTouchEvent(ev: MotionEvent): Boolean {
        return mDetector.onTouchEvent(ev)
    }

    protected open val shiftRange: Float
        get() = mLauncher.allAppsController.shiftRange

    /**
     * Returns the state to go to from fromState given the drag direction. If there is no state in
     * that direction, returns fromState.
     */
    protected abstract fun getTargetState(
        fromState: LauncherState,
        isDragTowardPositive: Boolean
    ): LauncherState

    protected abstract fun initCurrentAnimation(@AnimationComponents animComponents: Int): Float

    private fun reinitCurrentAnimation(reachedToState: Boolean, isDragTowardPositive: Boolean): Boolean {
        val newFromState = if (mFromState == null) mLauncher.stateManager.state
        else if (reachedToState) mToState!! else mFromState!!
        val newToState = getTargetState(newFromState, isDragTowardPositive)

        if (newFromState === mFromState && newToState === mToState || (newFromState === newToState)) {
            return false
        }

        mFromState = newFromState
        mToState = newToState

        mStartProgress = 0f
        mPassedOverviewAtomicThreshold = false
        mCurrentAnimation?.setOnCancelRunnable(null)
        var animComponents = if (goingBetweenNormalAndOverview(mFromState, mToState))
            NON_ATOMIC_COMPONENT else ANIM_ALL
        mScheduleResumeAtomicComponent = false
        if (mAtomicAnim != null) {
            animComponents = NON_ATOMIC_COMPONENT
            // Control the non-atomic components until the atomic animation finishes, then control
            // the atomic components as well.
            mScheduleResumeAtomicComponent = true
        }
        if (goingBetweenNormalAndOverview(mFromState, mToState)
            || mAtomicComponentsTargetState !== mToState
        ) {
            cancelAtomicComponentsController()
        }

        if (mAtomicComponentsController != null) {
            animComponents = animComponents and ATOMIC_OVERVIEW_SCALE_COMPONENT.inv()
        }
        mProgressMultiplier = initCurrentAnimation(animComponents)
        mCurrentAnimation!!.dispatchOnStart()
        return true
    }

    protected open fun goingBetweenNormalAndOverview(
        fromState: LauncherState?,
        toState: LauncherState?
    ): Boolean {
        return ((fromState === NORMAL || fromState === OVERVIEW)
                && (toState === NORMAL || toState === OVERVIEW)
                && mPendingAnimation == null)
    }

    override fun onDragStart(start: Boolean) {
        mStartState = mLauncher.stateManager.state
        if (mCurrentAnimation == null) {
            mFromState = mStartState
            mToState = null
            cancelAnimationControllers()
            reinitCurrentAnimation(false, mDetector.wasInitialTouchPositive())
            mDisplacementShift = 0f
        } else {
            mCurrentAnimation!!.pause()
            mStartProgress = mCurrentAnimation!!.progressFraction

            mAtomicAnimAutoPlayInfo = null
            mAtomicComponentsController?.pause()
        }
        mCanBlockFling = mFromState === NORMAL
        mFlingBlockCheck.unblockFling()
    }

    override fun onDrag(displacement: Float): Boolean {
        val deltaProgress = mProgressMultiplier * (displacement - mDisplacementShift)
        val progress = deltaProgress + mStartProgress
        updateProgress(progress)
        val isDragTowardPositive = mSwipeDirection.isPositive(
            displacement - mDisplacementShift
        )
        if (progress <= 0) {
            if (reinitCurrentAnimation(false, isDragTowardPositive)) {
                mDisplacementShift = displacement
                if (mCanBlockFling) {
                    mFlingBlockCheck.blockFling()
                }
            }
        } else if (progress >= 1) {
            if (reinitCurrentAnimation(true, isDragTowardPositive)) {
                mDisplacementShift = displacement
                if (mCanBlockFling) {
                    mFlingBlockCheck.blockFling()
                }
            }
        } else {
            mFlingBlockCheck.onEvent()
        }

        return true
    }

    override fun onDrag(displacement: Float, event: MotionEvent): Boolean {
        return onDrag(displacement)
    }

    protected open fun updateProgress(fraction: Float) {
        mCurrentAnimation!!.setPlayFraction(fraction)
        mAtomicComponentsController?.let {
            // Make sure we don't divide by 0, and have at least a small runway.
            val start = min(mAtomicComponentsStartProgress, 0.9f)
            it.setPlayFraction((fraction - start) / (1 - start))
        }
        maybeUpdateAtomicAnim(mFromState, mToState, fraction)
    }

    /**
     * When going between normal and overview states, see if we passed the overview threshold and
     * play the appropriate atomic animation if so.
     */
    private fun maybeUpdateAtomicAnim(
        fromState: LauncherState?, toState: LauncherState?,
        progress: Float
    ) {
        if (!goingBetweenNormalAndOverview(fromState, toState)) {
            return
        }
        val threshold = if (toState === OVERVIEW) ATOMIC_OVERVIEW_ANIM_THRESHOLD
        else 1f - ATOMIC_OVERVIEW_ANIM_THRESHOLD
        val passedThreshold = progress >= threshold
        if (passedThreshold != mPassedOverviewAtomicThreshold) {
            val atomicFromState = if (passedThreshold) fromState else toState
            val atomicToState = if (passedThreshold) toState else fromState
            mPassedOverviewAtomicThreshold = passedThreshold
            mAtomicAnim?.cancel()
            val atomicAnim = createAtomicAnimForState(atomicFromState!!, atomicToState!!, ATOMIC_DURATION)
            mAtomicAnim = atomicAnim
            atomicAnim.addListener(object : AnimationSuccessListener() {
                override fun onAnimationEnd(animation: Animator) {
                    super.onAnimationEnd(animation)
                    mAtomicAnim = null
                    mScheduleResumeAtomicComponent = false
                }

                override fun onAnimationSuccess(animator: Animator) {
                    if (!mScheduleResumeAtomicComponent) {
                        return
                    }
                    cancelAtomicComponentsController()

                    mCurrentAnimation?.let { current ->
                        mAtomicComponentsStartProgress = current.progressFraction
                        val duration = (shiftRange * 2).toLong()
                        val controller = AnimatorPlaybackController.wrap(
                            createAtomicAnimForState(mFromState!!, mToState!!, duration), duration
                        )
                        mAtomicComponentsController = controller
                        controller.dispatchOnStart()
                        mAtomicComponentsTargetState = mToState
                        maybeAutoPlayAtomicComponentsAnim()
                    }
                }
            })
            atomicAnim.start()
            mLauncher.dragLayer.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
        }
    }

    private fun createAtomicAnimForState(
        fromState: LauncherState, targetState: LauncherState,
        duration: Long
    ): AnimatorSet {
        val builder = getAnimatorSetBuilderForStates(fromState, targetState)
        return mLauncher.stateManager.createAtomicAnimation(
            fromState, targetState, builder,
            ATOMIC_OVERVIEW_SCALE_COMPONENT, duration
        )
    }

    protected open fun getAnimatorSetBuilderForStates(
        fromState: LauncherState,
        toState: LauncherState
    ): AnimatorSetBuilder {
        return AnimatorSetBuilder()
    }

    override fun onDragEnd(velocity: Float) {
        var fling = mDetector.isFling(velocity)

        val blockedFling = fling && mFlingBlockCheck.isBlocked
        if (blockedFling) {
            fling = false
        }

        // Animation was aborted, do not continue.
        val currentAnimation = mCurrentAnimation ?: return

        val targetState: LauncherState?
        val progress = currentAnimation.progressFraction
        val interpolatedProgress = currentAnimation.interpolatedProgress
        if (fling) {
            targetState =
                if (sign(velocity).compareTo(sign(mProgressMultiplier)) == 0)
                    mToState else mFromState
            // snap to top or bottom using the release velocity
        } else {
            val successProgress = if (mToState === ALL_APPS)
                MIN_PROGRESS_TO_ALL_APPS else SUCCESS_TRANSITION_PROGRESS
            targetState = if (interpolatedProgress > successProgress) mToState else mFromState
        }

        val endProgress: Float
        val startProgress: Float
        val duration: Long
        // Increase the duration if we prevented the fling, as we are going against a high
        // velocity.
        val durationMultiplier = if (blockedFling && targetState === mFromState)
            LauncherAnimUtils.blockedFlingDurationFactor(velocity) else 1

        if (targetState === mToState) {
            endProgress = 1f
            if (progress >= 1) {
                duration = 0
                startProgress = 1f
            } else {
                startProgress = Utilities.boundToRange(
                    progress
                            + velocity * getSingleFrameMs(mLauncher) * mProgressMultiplier, 0f, 1f
                )
                duration = BaseSwipeDetector.calculateDuration(
                    velocity,
                    endProgress - max(progress, 0f)
                ) * durationMultiplier
            }
        } else {
            // Let the state manager know that the animation didn't go to the target state,
            // but don't cancel ourselves (we already clean up when the animation completes).
            currentAnimation.dispatchOnCancelWithoutCancelRunnable()

            endProgress = 0f
            if (progress <= 0) {
                duration = 0
                startProgress = 0f
            } else {
                startProgress = Utilities.boundToRange(
                    progress
                            + velocity * getSingleFrameMs(mLauncher) * mProgressMultiplier, 0f, 1f
                )
                duration = BaseSwipeDetector.calculateDuration(
                    velocity,
                    min(progress, 1f) - endProgress
                ) * durationMultiplier
            }
        }

        currentAnimation.setEndAction { onSwipeInteractionCompleted(targetState!!) }
        val anim = currentAnimation.animationPlayer
        anim.setFloatValues(startProgress, endProgress)
        maybeUpdateAtomicAnim(mFromState, targetState, if (targetState === mToState) 1f else 0f)
        updateSwipeCompleteAnimation(
            anim, max(duration, getRemainingAtomicDuration()),
            targetState!!, velocity, fling
        )
        currentAnimation.dispatchOnStartWithVelocity(endProgress, velocity)
        if (fling && targetState === LauncherState.ALL_APPS && !QUICKSTEP_SPRINGS.get()) {
            mLauncher.appsView.addSpringFromFlingUpdateListener(anim, velocity)
        }
        anim.start()
        mAtomicAnimAutoPlayInfo = AutoPlayAtomicAnimationInfo(endProgress, anim.duration)
        maybeAutoPlayAtomicComponentsAnim()
    }

    /**
     * Animates the atomic components from the current progress to the final progress.
     *
     * Note that this only applies when we are controlling the atomic components separately from
     * the non-atomic components, which only happens if we reinit before the atomic animation
     * finishes.
     */
    private fun maybeAutoPlayAtomicComponentsAnim() {
        val controller = mAtomicComponentsController ?: return
        val autoPlayInfo = mAtomicAnimAutoPlayInfo ?: return

        val atomicAnim = controller.animationPlayer
        atomicAnim.setFloatValues(controller.progressFraction, autoPlayInfo.toProgress)
        val duration = autoPlayInfo.endTime - SystemClock.elapsedRealtime()
        mAtomicAnimAutoPlayInfo = null
        if (duration <= 0) {
            atomicAnim.start()
            atomicAnim.end()
            mAtomicComponentsController = null
        } else {
            atomicAnim.duration = duration
            atomicAnim.addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    if (mAtomicComponentsController === controller) {
                        mAtomicComponentsController = null
                    }
                }
            })
            atomicAnim.start()
        }
    }

    private fun getRemainingAtomicDuration(): Long {
        val atomicAnim = mAtomicAnim ?: return 0
        return atomicAnim.totalDuration - atomicAnim.currentPlayTime
    }

    protected open fun updateSwipeCompleteAnimation(
        animator: ValueAnimator, expectedDuration: Long,
        targetState: LauncherState, velocity: Float, isFling: Boolean
    ) {
        animator.setDuration(expectedDuration)
            .setInterpolator(scrollInterpolatorForVelocity(velocity))
    }

    protected open fun onSwipeInteractionCompleted(targetState: LauncherState) {
        mAtomicComponentsController?.let {
            it.animationPlayer.end()
            mAtomicComponentsController = null
        }
        cancelAnimationControllers()
        var shouldGoToTargetState = true
        mPendingAnimation?.let {
            val reachedTarget = mToState === targetState
            it.finish(reachedTarget)
            mPendingAnimation = null
            shouldGoToTargetState = !reachedTarget
        }
        if (shouldGoToTargetState) {
            goToTargetState(targetState)
        }
    }

    protected open fun goToTargetState(targetState: LauncherState) {
        mLauncher.stateManager.goToState(targetState, false /* animated */)
        mLauncher.dragLayer.scrim.animateToSysuiMultiplier(1f, 0, 0)
    }

    protected open fun clearState() {
        cancelAnimationControllers()
        mAtomicAnim?.let {
            it.cancel()
            mAtomicAnim = null
        }
        mScheduleResumeAtomicComponent = false
    }

    private fun cancelAnimationControllers() {
        mCurrentAnimation = null
        cancelAtomicComponentsController()
        mDetector.finishedScrolling()
        mDetector.setDetectableScrollConditions(0, false)
    }

    private fun cancelAtomicComponentsController() {
        mAtomicComponentsController?.let {
            it.animationPlayer.cancel()
            mAtomicComponentsController = null
        }
        mAtomicAnimAutoPlayInfo = null
    }

    private class AutoPlayAtomicAnimationInfo(
        @JvmField val toProgress: Float,
        duration: Long
    ) {
        @JvmField
        val endTime: Long = duration + SystemClock.elapsedRealtime()
    }

    companion object {
        // Progress after which the transition is assumed to be a success in case user does not
        // fling
        const val SUCCESS_TRANSITION_PROGRESS = 0.5f

        /**
         * Play an atomic recents animation when the progress from NORMAL to OVERVIEW reaches this.
         */
        const val ATOMIC_OVERVIEW_ANIM_THRESHOLD = 0.5f
    }
}
