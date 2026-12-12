/*
 * Copyright (C) 2010 The Android Open Source Project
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

package com.android.launcher3

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.util.Property
import com.android.launcher3.util.Thunk

/**
 * A convenience class for two-way animations, e.g. a fadeIn/fadeOut animation.
 * With a regular ValueAnimator, if you call reverse to show the 'out' animation, you'll get
 * a frame-by-frame mirror of the 'in' animation -- i.e., the interpolated values will
 * be exactly reversed. Using this class, both the 'in' and the 'out' animation use the
 * interpolator in the same direction.
 */
class InterruptibleInOutAnimator(duration: Long, fromValue: Float, toValue: Float) {

    private val mOriginalDuration: Long = duration
    private val mOriginalFromValue: Float = fromValue
    private val mOriginalToValue: Float = toValue
    val animator: ValueAnimator =
        ObjectAnimator.ofFloat(this, VALUE, fromValue, toValue).setDuration(duration)

    private var mValue = 0f

    private var mFirstRun = true

    var tag: Any? = null

    // TODO: This isn't really necessary, but is here to help diagnose a bug in the drag viz
    @Thunk
    @JvmField
    var mDirection = STOPPED

    init {
        animator.addListener(object : AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: Animator) {
                mDirection = STOPPED
            }
        })
    }

    private fun animate(direction: Int) {
        val currentPlayTime = animator.currentPlayTime
        val toValue = if (direction == IN) mOriginalToValue else mOriginalFromValue
        val startValue = if (mFirstRun) mOriginalFromValue else mValue

        // Make sure it's stopped before we modify any values
        cancel()

        // TODO: We don't really need to do the animation if startValue == toValue, but
        // somehow that doesn't seem to work, possibly a quirk of the animation framework
        mDirection = direction

        // Ensure we don't calculate a non-sensical duration
        val duration = mOriginalDuration - currentPlayTime
        animator.duration = Math.max(0, Math.min(duration, mOriginalDuration))

        animator.setFloatValues(startValue, toValue)
        animator.start()
        mFirstRun = false
    }

    fun cancel() {
        animator.cancel()
        mDirection = STOPPED
    }

    fun end() {
        animator.end()
        mDirection = STOPPED
    }

    /**
     * Return true when the animation is not running and it hasn't even been started.
     */
    val isStopped: Boolean
        get() = mDirection == STOPPED

    /**
     * This is the equivalent of calling Animator.start(), except that it can be called when
     * the animation is running in the opposite direction, in which case we reverse
     * direction and animate for a correspondingly shorter duration.
     */
    fun animateIn() {
        animate(IN)
    }

    /**
     * This is the roughly the equivalent of calling Animator.reverse(), except that it uses the
     * same interpolation curve as animateIn(), rather than mirroring it. Also, like animateIn(),
     * if the animation is currently running in the opposite direction, we reverse
     * direction and animate for a correspondingly shorter duration.
     */
    fun animateOut() {
        animate(OUT)
    }

    companion object {
        private val VALUE: Property<InterruptibleInOutAnimator, Float> =
            object : Property<InterruptibleInOutAnimator, Float>(Float::class.javaPrimitiveType, "value") {
                override fun get(anim: InterruptibleInOutAnimator): Float {
                    return anim.mValue
                }

                override fun set(anim: InterruptibleInOutAnimator, value: Float) {
                    anim.mValue = value
                }
            }

        private const val STOPPED = 0
        private const val IN = 1
        private const val OUT = 2
    }
}
