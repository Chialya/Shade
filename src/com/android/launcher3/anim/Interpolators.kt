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

import android.content.Context
import android.graphics.Path
import android.view.animation.AccelerateDecelerateInterpolator
import android.view.animation.AccelerateInterpolator
import android.view.animation.DecelerateInterpolator
import android.view.animation.Interpolator
import android.view.animation.LinearInterpolator
import android.view.animation.OvershootInterpolator
import android.view.animation.PathInterpolator
import com.android.launcher3.Utilities
import com.android.launcher3.util.DefaultDisplay.Companion.getSingleFrameMs

/**
 * Common interpolators used in Launcher
 */
object Interpolators {

    @JvmField val LINEAR: Interpolator = LinearInterpolator()

    @JvmField val ACCEL: Interpolator = AccelerateInterpolator()
    @JvmField val ACCEL_0_75: Interpolator = AccelerateInterpolator(0.75f)
    @JvmField val ACCEL_1_5: Interpolator = AccelerateInterpolator(1.5f)
    @JvmField val ACCEL_2: Interpolator = AccelerateInterpolator(2f)

    @JvmField val DEACCEL: Interpolator = DecelerateInterpolator()
    @JvmField val DEACCEL_1_5: Interpolator = DecelerateInterpolator(1.5f)
    @JvmField val DEACCEL_1_7: Interpolator = DecelerateInterpolator(1.7f)
    @JvmField val DEACCEL_2: Interpolator = DecelerateInterpolator(2f)
    @JvmField val DEACCEL_2_5: Interpolator = DecelerateInterpolator(2.5f)
    @JvmField val DEACCEL_3: Interpolator = DecelerateInterpolator(3f)
    @JvmField val DEACCEL_5: Interpolator = DecelerateInterpolator(5f)

    @JvmField val ACCEL_DEACCEL: Interpolator = AccelerateDecelerateInterpolator()

    @JvmField val FAST_OUT_SLOW_IN: Interpolator = PathInterpolator(0.4f, 0f, 0.2f, 1f)

    @JvmField val AGGRESSIVE_EASE: Interpolator = PathInterpolator(0.2f, 0f, 0f, 1f)
    @JvmField val AGGRESSIVE_EASE_IN_OUT: Interpolator = PathInterpolator(0.6f, 0f, 0.4f, 1f)

    @JvmField val EXAGGERATED_EASE: Interpolator

    @JvmField val INSTANT = Interpolator { 1f }

    private const val MIN_SETTLE_DURATION = 200
    private const val OVERSHOOT_FACTOR = 0.9f

    init {
        val exaggeratedEase = Path()
        exaggeratedEase.moveTo(0f, 0f)
        exaggeratedEase.cubicTo(0.05f, 0f, 0.133333f, 0.08f, 0.166666f, 0.4f)
        exaggeratedEase.cubicTo(0.225f, 0.94f, 0.5f, 1f, 1f, 1f)
        EXAGGERATED_EASE = PathInterpolator(exaggeratedEase)
    }

    @JvmField val OVERSHOOT_1_2: Interpolator = OvershootInterpolator(1.2f)
    @JvmField val OVERSHOOT_1_7: Interpolator = OvershootInterpolator(1.7f)

    @JvmField val TOUCH_RESPONSE_INTERPOLATOR: Interpolator =
        PathInterpolator(0.3f, 0f, 0.1f, 1f)

    /**
     * Inversion of ZOOM_OUT, compounded with an ease-out.
     */
    @JvmField
    val ZOOM_IN = Interpolator { v ->
        DEACCEL_3.getInterpolation(1 - ZOOM_OUT.getInterpolation(1 - v))
    }

    @JvmField
    val ZOOM_OUT: Interpolator = object : Interpolator {

        private val FOCAL_LENGTH = 0.35f

        override fun getInterpolation(v: Float): Float = zInterpolate(v)

        /**
         * This interpolator emulates the rate at which the perceived scale of an object changes
         * as its distance from a camera increases. When this interpolator is applied to a scale
         * animation on a view, it evokes the sense that the object is shrinking due to moving away
         * from the camera.
         */
        private fun zInterpolate(input: Float): Float {
            return (1.0f - FOCAL_LENGTH / (FOCAL_LENGTH + input)) /
                (1.0f - FOCAL_LENGTH / (FOCAL_LENGTH + 1.0f))
        }
    }

    @JvmField
    val SCROLL = Interpolator { tIn ->
        val t = tIn - 1.0f
        t * t * t * t * t + 1
    }

    @JvmField
    val SCROLL_CUBIC = Interpolator { tIn ->
        val t = tIn - 1.0f
        t * t * t + 1
    }

    private const val FAST_FLING_PX_MS = 10f

    @JvmStatic
    fun scrollInterpolatorForVelocity(velocity: Float): Interpolator =
        if (Math.abs(velocity) > FAST_FLING_PX_MS) SCROLL else SCROLL_CUBIC

    /**
     * Create an OvershootInterpolator with tension directly related to the velocity (in px/ms).
     * @param velocity The start velocity of the animation we want to overshoot.
     */
    @JvmStatic
    fun overshootInterpolatorForVelocity(velocity: Float): Interpolator =
        OvershootInterpolator(Math.min(Math.abs(velocity), 3f))

    /**
     * Runs the given interpolator such that the entire progress is set between the given bounds.
     * That is, we set the interpolation to 0 until lowerBound and reach 1 by upperBound.
     */
    @JvmStatic
    fun clampToProgress(
        interpolator: Interpolator, lowerBound: Float, upperBound: Float
    ): Interpolator {
        if (upperBound <= lowerBound) {
            throw IllegalArgumentException(String.format(
                "lowerBound (%f) must be less than upperBound (%f)", lowerBound, upperBound))
        }
        return Interpolator { t ->
            if (t < lowerBound) {
                return@Interpolator 0f
            }
            if (t > upperBound) {
                return@Interpolator 1f
            }
            interpolator.getInterpolation((t - lowerBound) / (upperBound - lowerBound))
        }
    }

    /**
     * Runs the given interpolator such that the interpolated value is mapped to the given range.
     * This is useful, for example, if we only use this interpolator for part of the animation,
     * such as to take over a user-controlled animation when they let go.
     */
    @JvmStatic
    fun mapToProgress(
        interpolator: Interpolator, lowerBound: Float, upperBound: Float
    ): Interpolator = Interpolator { t ->
        Utilities.mapRange(interpolator.getInterpolation(t), lowerBound, upperBound)
    }

    /**
     * Computes parameters necessary for an overshoot effect.
     */
    class OvershootParams(
        startProgress: Float, overshootPastProgress: Float,
        endProgress: Float, velocityPxPerMs: Float, totalDistancePx: Int, context: Context
    ) {
        @JvmField var interpolator: Interpolator
        @JvmField var start: Float
        @JvmField var end: Float
        @JvmField var duration: Long

        /**
         * Given the input params, sets OvershootParams variables to be used by the caller.
         * @param startProgress The progress from 0 to 1 that the overshoot starts from.
         * @param overshootPastProgress The progress from 0 to 1 where we overshoot past (should
         *        either be equal to startProgress or endProgress, depending on if we want to
         *        overshoot immediately or only once we reach the end).
         * @param endProgress The final progress from 0 to 1 that we will settle to.
         * @param velocityPxPerMs The initial velocity that causes this overshoot.
         * @param totalDistancePx The distance against which progress is calculated.
         */
        init {
            val velocity = Math.abs(velocityPxPerMs)
            start = startProgress
            val startPx = (start * totalDistancePx).toInt()
            // Overshoot by about half a frame.
            var overshootBy = OVERSHOOT_FACTOR * velocity *
                getSingleFrameMs(context) / totalDistancePx / 2
            overshootBy = Utilities.boundToRange(overshootBy, 0.02f, 0.15f)
            end = overshootPastProgress + overshootBy
            val endPx = (end * totalDistancePx).toInt()
            val overshootDistance = endPx - startPx
            // Calculate deceleration necessary to reach overshoot distance.
            // Formula: velocityFinal^2 = velocityInitial^2 + 2 * acceleration * distance
            //          0 = v^2 + 2ad (velocityFinal == 0)
            //          a = v^2 / -2d
            val decelerationPxPerMs = velocity * velocity / (2 * overshootDistance)
            // Calculate time necessary to reach peak of overshoot.
            // Formula: acceleration = velocity / time
            //          time = velocity / acceleration
            duration = (velocity / decelerationPxPerMs).toLong()

            // Now that we're at the top of the overshoot, need to settle back to endProgress.
            val settleDistance = end - endProgress
            val settleDistancePx = (settleDistance * totalDistancePx).toInt()
            // Calculate time necessary for the settle.
            // Formula: distance = velocityInitial * time + 1/2 * acceleration * time^2
            //          d = 1/2at^2 (velocityInitial = 0, since we just stopped at the top)
            //          t = sqrt(2d/a)
            // Above formula assumes constant acceleration. Since we use ACCEL_DEACCEL, we actually
            // have acceleration to halfway then deceleration the rest. So the formula becomes:
            //          t = sqrt(d/a) * 2 (half the distance for accel, half for deaccel)
            var settleDuration =
                Math.sqrt((settleDistancePx / decelerationPxPerMs).toDouble()).toLong() * 4

            settleDuration = Math.max(MIN_SETTLE_DURATION.toLong(), settleDuration)
            // How much of the animation to devote to playing the overshoot (the rest is for settle).
            val overshootFraction = duration.toFloat() / (duration + settleDuration)
            duration += settleDuration
            // Finally, create the interpolator, composed of two interpolators: an overshoot, which
            // reaches end > 1, and then a settle to endProgress.
            val overshoot = clampToProgress(DEACCEL, 0f, overshootFraction)
            // The settle starts at 1, where 1 is the top of the overshoot, and maps to a fraction
            // such that final progress is endProgress. For example, if we overshot to 1.1 but want
            // to end at 1, we need to map to 1/1.1.
            val settle = clampToProgress(mapToProgress(
                ACCEL_DEACCEL, 1f, (endProgress - start) / (end - start)), overshootFraction, 1f)

            interpolator = Interpolator { t ->
                if (t <= overshootFraction) overshoot.getInterpolation(t)
                else settle.getInterpolation(t)
            }
        }
    }
}
