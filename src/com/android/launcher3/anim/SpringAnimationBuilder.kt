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
package com.android.launcher3.anim

import android.animation.Animator
import android.animation.ObjectAnimator
import android.content.Context
import android.util.FloatProperty
import androidx.annotation.FloatRange
import androidx.dynamicanimation.animation.SpringForce
import com.android.launcher3.util.DefaultDisplay

/**
 * Utility class to build an object animator which follows the same path as a spring animation for
 * an underdamped spring.
 */
open class SpringAnimationBuilder<T>(
    private val mTarget: T, private val mProperty: FloatProperty<T>
) : FloatProperty<T>("dynamic-spring-property") {

    private var mStartValue: Float = mProperty.get(mTarget)!!
    private var mEndValue = 0f
    private var mVelocity = 0f

    private var mStiffness = SpringForce.STIFFNESS_MEDIUM
    private var mDampingRatio = SpringForce.DAMPING_RATIO_MEDIUM_BOUNCY
    private var mMinVisibleChange = 1f

    /**
     * The spring equation is given as
     *   x = e^(-beta*t/2) * (a cos(gamma * t) + b sin(gamma * t)
     *   v = e^(-beta*t/2) * ((2 * a * gamma + beta * b) * sin(gamma * t)
     *                  + (a * beta - 2 * b * gamma) * cos(gamma * t)) / 2
     *
     *   a = x(0)
     *   b = beta * x(0) / (2 * gamma) + v(0) / gamma
     */
    private var beta = 0.0
    private var gamma = 0.0

    private var a = 0.0
    private var b = 0.0
    private var va = 0.0
    private var vb = 0.0

    // Threshold for velocity and value to determine when it's reasonable to assume that the spring
    // is approximately at rest.
    private var mValueThreshold = 0.0
    private var mVelocityThreshold = 0.0

    private var mCurrentTime = 0f

    fun setEndValue(value: Float): SpringAnimationBuilder<T> {
        mEndValue = value
        return this
    }

    fun setStartValue(value: Float): SpringAnimationBuilder<T> {
        mStartValue = value
        return this
    }

    fun setValues(vararg values: Float): SpringAnimationBuilder<T> {
        if (values.size > 1) {
            mStartValue = values[0]
            mEndValue = values[values.size - 1]
        } else {
            mEndValue = values[0]
        }
        return this
    }

    fun setStiffness(
        @FloatRange(from = 0.0, fromInclusive = false) stiffness: Float
    ): SpringAnimationBuilder<T> {
        if (stiffness <= 0) {
            throw IllegalArgumentException("Spring stiffness constant must be positive.")
        }
        mStiffness = stiffness
        return this
    }

    fun setDampingRatio(
        @FloatRange(from = 0.0, to = 1.0, fromInclusive = false, toInclusive = false)
        dampingRatio: Float
    ): SpringAnimationBuilder<T> {
        if (dampingRatio <= 0 || dampingRatio >= 1) {
            throw IllegalArgumentException("Damping ratio must be between 0 and 1")
        }
        mDampingRatio = dampingRatio
        return this
    }

    fun setMinimumVisibleChange(
        @FloatRange(from = 0.0, fromInclusive = false) minimumVisibleChange: Float
    ): SpringAnimationBuilder<T> {
        if (minimumVisibleChange <= 0) {
            throw IllegalArgumentException("Minimum visible change must be positive.")
        }
        mMinVisibleChange = minimumVisibleChange
        return this
    }

    fun setStartVelocity(startVelocity: Float): SpringAnimationBuilder<T> {
        mVelocity = startVelocity
        return this
    }

    override fun setValue(`object`: T, time: Float) {
        mCurrentTime = time
        mProperty.setValue(
            `object`, (exponentialComponent(time.toDouble()) * cosSinX(time.toDouble())).toFloat() + mEndValue)
    }

    override fun get(t: T): Float = mCurrentTime

    fun build(context: Context): ObjectAnimator {
        val singleFrameMs = DefaultDisplay.getSingleFrameMs(context)
        val naturalFreq = Math.sqrt(mStiffness.toDouble())
        val dampedFreq = naturalFreq * Math.sqrt((1 - mDampingRatio * mDampingRatio).toDouble())

        // All the calculations assume the stable position to be 0, shift the values accordingly.
        beta = 2 * mDampingRatio * naturalFreq
        gamma = dampedFreq
        a = (mStartValue - mEndValue).toDouble()
        b = beta * a / (2 * gamma) + mVelocity / gamma

        va = a * beta / 2 - b * gamma
        vb = a * gamma + beta * b / 2

        mValueThreshold = (mMinVisibleChange * THRESHOLD_MULTIPLIER).toDouble()

        // This multiplier is used to calculate the velocity threshold given a certain value
        // threshold. The idea is that if it takes >= 1 frame to move the value threshold amount,
        // then the velocity is a reasonable threshold.
        mVelocityThreshold = mValueThreshold * 1000.0 / singleFrameMs

        // Find the duration (in seconds) for the spring to reach equilibrium.
        // equilibrium is reached when x = 0
        var duration = Math.atan2(-a, b) / gamma

        // Keep moving ahead until the velocity reaches equilibrium.
        val piByG = Math.PI / gamma
        while (duration < 0 || Math.abs(exponentialComponent(duration) * cosSinV(duration))
            >= mVelocityThreshold) {
            duration += piByG
        }

        // Find the shortest time
        var edgeTime = Math.max(0.0, duration - piByG / 2)
        val minDiff = singleFrameMs / 2000.0    // Half frame time in seconds

        while (true) {
            if ((duration - edgeTime) < minDiff) {
                break
            }
            val mid = (edgeTime + duration) / 2
            if (isAtEquilibrium(mid)) {
                duration = mid
            } else {
                edgeTime = mid
            }
        }

        val durationMs = (1000.0 * duration).toLong()
        val animator = ObjectAnimator.ofFloat(mTarget, this, 0f, duration.toFloat())
        animator.setDuration(durationMs).interpolator = Interpolators.LINEAR
        animator.addListener(object : AnimationSuccessListener() {
            override fun onAnimationSuccess(animator: Animator) {
                mProperty.setValue(mTarget, mEndValue)
            }
        })
        return animator
    }

    private fun isAtEquilibrium(t: Double): Boolean {
        val ec = exponentialComponent(t)

        if (Math.abs(ec * cosSinX(t)) >= mValueThreshold) {
            return false
        }
        return Math.abs(ec * cosSinV(t)) < mVelocityThreshold
    }

    private fun exponentialComponent(t: Double): Double = Math.pow(Math.E, -beta * t / 2)

    private fun cosSinX(t: Double): Double = cosSin(t, a, b)

    private fun cosSinV(t: Double): Double = cosSin(t, va, vb)

    private fun cosSin(t: Double, cosFactor: Double, sinFactor: Double): Double {
        val angle = t * gamma
        return cosFactor * Math.cos(angle) + sinFactor * Math.sin(angle)
    }

    companion object {
        // Multiplier to the min visible change value for value threshold
        private const val THRESHOLD_MULTIPLIER = 0.65f
    }
}
