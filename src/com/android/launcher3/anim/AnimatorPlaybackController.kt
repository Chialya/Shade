/*
 * Copyright (C) 2017 The Android Open Source Project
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
package com.android.launcher3.anim

import android.animation.Animator
import android.animation.Animator.AnimatorListener
import android.animation.AnimatorListenerAdapter
import android.animation.AnimatorSet
import android.animation.TimeInterpolator
import android.animation.ValueAnimator
import android.util.Log
import androidx.dynamicanimation.animation.DynamicAnimation
import androidx.dynamicanimation.animation.SpringAnimation
import com.android.launcher3.anim.Interpolators.LINEAR
import com.android.launcher3.config.BaseFlags.Companion.QUICKSTEP_SPRINGS

/**
 * Helper class to control the playback of an [AnimatorSet], with custom interpolators
 * and durations.
 *
 * Note: The implementation does not support start delays on child animations or
 * sequential playbacks.
 */
abstract class AnimatorPlaybackController protected constructor(
    anim: AnimatorSet, duration: Long, onCancelRunnable: Runnable?
) : ValueAnimator.AnimatorUpdateListener {

    /**
     * Returns the underlying animation used for controlling the set.
     */
    val animationPlayer: ValueAnimator
    val duration: Long = duration

    @JvmField
    protected val mAnim: AnimatorSet = anim
    private val mSprings: MutableSet<SpringAnimation>

    @JvmField
    protected var mCurrentFraction = 0f
    private var mEndAction: Runnable? = null

    @JvmField
    protected var mTargetCancelled = false
    @JvmField
    protected var mOnCancelRunnable: Runnable? = onCancelRunnable

    private val mEndListener: OnAnimationEndDispatcher
    private val mSpringEndListener: DynamicAnimation.OnAnimationEndListener
    // We need this variable to ensure the end listener is called immediately, otherwise we run into
    // issues where the callback interferes with the states of the swipe detector.
    private var mSkipToEnd = false

    init {
        animationPlayer = ValueAnimator.ofFloat(0f, 1f)
        animationPlayer.interpolator = LINEAR
        mEndListener = OnAnimationEndDispatcher()
        animationPlayer.addListener(mEndListener)
        animationPlayer.addUpdateListener(this)

        mAnim.addListener(object : AnimatorListenerAdapter() {
            override fun onAnimationCancel(animation: Animator) {
                mTargetCancelled = true
                mOnCancelRunnable?.let {
                    it.run()
                    mOnCancelRunnable = null
                }
            }

            override fun onAnimationEnd(animation: Animator) {
                mTargetCancelled = false
                mOnCancelRunnable = null
            }

            override fun onAnimationStart(animation: Animator) {
                mTargetCancelled = false
            }
        })

        mSprings = HashSet()
        mSpringEndListener = DynamicAnimation.OnAnimationEndListener { _, canceled, _, _ ->
            if (canceled) {
                mEndListener.onAnimationCancel(animationPlayer)
            } else {
                mEndListener.onAnimationEnd(animationPlayer)
            }
        }
    }

    val target: AnimatorSet
        get() = mAnim

    val interpolator: TimeInterpolator
        get() = mAnim.interpolator ?: LINEAR

    /**
     * Starts playing the animation forward from current position.
     */
    fun start() {
        animationPlayer.setFloatValues(mCurrentFraction, 1f)
        animationPlayer.duration = clampDuration(1 - mCurrentFraction)
        animationPlayer.start()
    }

    /**
     * Starts playing the animation backwards from current position
     */
    fun reverse() {
        animationPlayer.setFloatValues(mCurrentFraction, 0f)
        animationPlayer.duration = clampDuration(mCurrentFraction)
        animationPlayer.start()
    }

    /**
     * Pauses the currently playing animation.
     */
    fun pause() {
        animationPlayer.cancel()
    }

    /**
     * Sets the current animation position and updates all the child animators accordingly.
     */
    abstract fun setPlayFraction(fraction: Float)

    val progressFraction: Float
        get() = mCurrentFraction

    val interpolatedProgress: Float
        get() = interpolator.getInterpolation(mCurrentFraction)

    /**
     * Sets the action to be called when the animation is completed. Also clears any
     * previously set action.
     */
    fun setEndAction(runnable: Runnable?) {
        mEndAction = runnable
    }

    override fun onAnimationUpdate(valueAnimator: ValueAnimator) {
        setPlayFraction(valueAnimator.animatedValue as Float)
    }

    protected fun clampDuration(fraction: Float): Long {
        val playPos = duration * fraction
        return if (playPos <= 0) {
            0
        } else {
            Math.min(playPos.toLong(), duration)
        }
    }

    /**
     * Starts playback and sets the spring.
     */
    fun dispatchOnStartWithVelocity(end: Float, velocity: Float) {
        if (!QUICKSTEP_SPRINGS.get()) {
            dispatchOnStart()
            return
        }

        if (DEBUG) Log.d(TAG, "dispatchOnStartWithVelocity#end=$end, velocity=$velocity")

        for (a in mAnim.childAnimations) {
            if (a is SpringObjectAnimator<*>) {
                if (DEBUG) Log.d(TAG, "Found springAnimator=$a")
                mSprings.add(a.spring)
                a.startSpring(end, velocity, mSpringEndListener)
            }
        }

        dispatchOnStart()
    }

    fun dispatchOnStart() {
        dispatchOnStartRecursively(mAnim)
    }

    private fun dispatchOnStartRecursively(animator: Animator) {
        val listeners: List<AnimatorListener> = if (animator is SpringObjectAnimator<*>)
            nonNullList(animator.objectAnimatorListeners)
        else
            nonNullList(animator.listeners)

        for (l in listeners) {
            l.onAnimationStart(animator)
        }

        if (animator is AnimatorSet) {
            for (anim in nonNullList(animator.childAnimations)) {
                dispatchOnStartRecursively(anim)
            }
        }
    }

    /**
     * Sets mOnCancelRunnable = null before dispatching the cancel and restoring the runnable. This
     * is intended to be used only if you need to cancel but want to defer cleaning up yourself.
     */
    fun dispatchOnCancelWithoutCancelRunnable() {
        val onCancel = mOnCancelRunnable
        setOnCancelRunnable(null)
        dispatchOnCancel()
        setOnCancelRunnable(onCancel)
    }

    fun dispatchOnCancel() {
        dispatchOnCancelRecursively(mAnim)
    }

    private fun dispatchOnCancelRecursively(animator: Animator) {
        for (l in nonNullList(animator.listeners)) {
            l.onAnimationCancel(animator)
        }

        if (animator is AnimatorSet) {
            for (anim in nonNullList(animator.childAnimations)) {
                dispatchOnCancelRecursively(anim)
            }
        }
    }

    fun dispatchSetInterpolator(interpolator: TimeInterpolator?) {
        dispatchSetInterpolatorRecursively(mAnim, interpolator)
    }

    private fun dispatchSetInterpolatorRecursively(anim: Animator, interpolator: TimeInterpolator?) {
        anim.interpolator = interpolator
        if (anim is AnimatorSet) {
            for (child in nonNullList(anim.childAnimations)) {
                dispatchSetInterpolatorRecursively(child, interpolator)
            }
        }
    }

    fun setOnCancelRunnable(runnable: Runnable?) {
        mOnCancelRunnable = runnable
    }

    fun skipToEnd() {
        mSkipToEnd = true
        for (spring in mSprings) {
            if (spring.canSkipToEnd()) {
                spring.skipToEnd()
            }
        }
        animationPlayer.end()
        mSkipToEnd = false
    }

    class AnimatorPlaybackControllerVL internal constructor(
        anim: AnimatorSet, duration: Long, onCancelRunnable: Runnable?
    ) : AnimatorPlaybackController(anim, duration, onCancelRunnable) {

        private val mChildAnimations: Array<ValueAnimator>

        init {
            // Build animation list
            val childAnims = ArrayList<ValueAnimator>()
            getAnimationsRecur(mAnim, childAnims)
            mChildAnimations = childAnims.toTypedArray()
        }

        private fun getAnimationsRecur(anim: AnimatorSet, out: ArrayList<ValueAnimator>) {
            val forceDuration = anim.duration
            val forceInterpolator = anim.interpolator
            for (child in anim.childAnimations) {
                if (forceDuration > 0) {
                    child.duration = forceDuration
                }
                if (forceInterpolator != null) {
                    child.interpolator = forceInterpolator
                }
                if (child is ValueAnimator) {
                    out.add(child)
                } else if (child is AnimatorSet) {
                    getAnimationsRecur(child, out)
                } else {
                    throw RuntimeException("Unknown animation type $child")
                }
            }
        }

        override fun setPlayFraction(fraction: Float) {
            mCurrentFraction = fraction
            // Let the animator report the progress but don't apply the progress to child
            // animations if it has been cancelled.
            if (mTargetCancelled) {
                return
            }
            val playPos = clampDuration(fraction)
            for (anim in mChildAnimations) {
                anim.currentPlayTime = Math.min(playPos, anim.duration)
            }
        }
    }

    private fun isAnySpringRunning(): Boolean {
        for (spring in mSprings) {
            if (spring.isRunning) {
                return true
            }
        }
        return false
    }

    /**
     * Only dispatches the on end actions once the animator and all springs have completed running.
     */
    private inner class OnAnimationEndDispatcher : AnimationSuccessListener() {

        var mAnimatorDone = false
        var mSpringsDone = false
        var mDispatched = false

        override fun onAnimationStart(animation: Animator) {
            mCancelled = false
            mDispatched = false
        }

        override fun onAnimationSuccess(animator: Animator) {
            if (mSprings.isEmpty()) {
                mAnimatorDone = true
                mSpringsDone = true
            }
            if (isAnySpringRunning()) {
                mAnimatorDone = true
            } else {
                mSpringsDone = true
            }

            // We wait for the spring (if any) to finish running before completing the end callback.
            if (!mDispatched && (mSkipToEnd || (mAnimatorDone && mSpringsDone))) {
                dispatchOnEndRecursively(mAnim)
                mEndAction?.run()
                mDispatched = true
            }
        }

        private fun dispatchOnEndRecursively(animator: Animator) {
            for (l in nonNullList(animator.listeners)) {
                l.onAnimationEnd(animator)
            }

            if (animator is AnimatorSet) {
                for (anim in nonNullList(animator.childAnimations)) {
                    dispatchOnEndRecursively(anim)
                }
            }
        }
    }

    companion object {
        private const val TAG = "AnimatorPlaybackCtrler"
        private const val DEBUG = false

        @JvmStatic
        @JvmOverloads
        fun wrap(
            anim: AnimatorSet, duration: Long, onCancelRunnable: Runnable? = null
        ): AnimatorPlaybackController {
            /**
             * TODO: use [AnimatorSet.setCurrentPlayTime] once b/68382377 is fixed.
             */
            return AnimatorPlaybackControllerVL(anim, duration, onCancelRunnable)
        }

        private fun <T> nonNullList(list: ArrayList<T>?): List<T> = list ?: emptyList()
    }
}
