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
package com.android.launcher3.util

import android.animation.TimeInterpolator
import android.content.Context
import android.hardware.SensorManager
import android.util.Log
import android.view.ViewConfiguration
import android.view.animation.AnimationUtils
import android.view.animation.Interpolator
import androidx.dynamicanimation.animation.FloatPropertyCompat
import androidx.dynamicanimation.animation.SpringAnimation
import androidx.dynamicanimation.animation.SpringForce
import com.android.launcher3.anim.Interpolators.SCROLL
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.sign
import kotlin.math.sqrt

/**
 * Based on [android.widget.OverScroller] supporting only 1-d scrolling and with more
 * customization options.
 */
open class OverScroller @JvmOverloads constructor(
    context: Context,
    interpolator: Interpolator? = null,
    private val mFlywheel: Boolean = true
) {
    private var mMode = 0

    private val mScroller: SplineOverScroller = SplineOverScroller(context)

    private var mInterpolator: TimeInterpolator = interpolator ?: SCROLL

    fun setInterpolator(interpolator: TimeInterpolator?) {
        mInterpolator = interpolator ?: SCROLL
    }

    /**
     * The amount of friction applied to flings. The default value
     * is [ViewConfiguration.getScrollFriction].
     *
     * @param friction A scalar dimension-less value representing the coefficient of
     * friction.
     */
    fun setFriction(friction: Float) {
        mScroller.setFriction(friction)
    }

    /**
     * Returns whether the scroller has finished scrolling.
     *
     * @return True if the scroller has finished scrolling, false otherwise.
     */
    val isFinished: Boolean
        get() = mScroller.mFinished

    /**
     * Force the finished field to a particular value. Contrary to
     * [abortAnimation], forcing the animation to finished
     * does NOT cause the scroller to move to the final x and y
     * position.
     *
     * @param finished The new finished value.
     */
    fun forceFinished(finished: Boolean) {
        mScroller.mFinished = finished
    }

    /**
     * Returns the current offset in the scroll.
     *
     * @return The new offset as an absolute distance from the origin.
     */
    val currPos: Int
        get() = mScroller.mCurrentPosition

    /**
     * Returns the absolute value of the current velocity.
     *
     * @return The original velocity less the deceleration, norm of the X and Y velocity vector.
     */
    val currVelocity: Float
        get() = mScroller.mCurrVelocity

    /**
     * Returns the start offset in the scroll.
     *
     * @return The start offset as an absolute distance from the origin.
     */
    val startPos: Int
        get() = mScroller.mStart

    /**
     * Returns where the scroll will end. Valid only for "fling" scrolls.
     * Setting it sets the final position for this scroller.
     *
     * @return The final offset as an absolute distance from the origin.
     * @see extendDuration
     */
    var finalPos: Int
        get() = mScroller.mFinal
        set(newPos) {
            mScroller.setFinalPosition(newPos)
        }

    /**
     * Returns how long the scroll event will take, in milliseconds.
     *
     * @return The duration of the scroll in milliseconds.
     */
    val duration: Int
        get() = mScroller.mDuration

    /**
     * Extend the scroll animation. This allows a running animation to scroll
     * further and longer, when used with [finalPos].
     *
     * @param extend Additional time to scroll in milliseconds.
     */
    fun extendDuration(extend: Int) {
        mScroller.extendDuration(extend)
    }

    /**
     * Call this when you want to know the new location. If it returns true, the
     * animation is not yet finished.
     */
    fun computeScrollOffset(): Boolean {
        if (isFinished) {
            return false
        }

        when (mMode) {
            SCROLL_MODE -> {
                if (isSpringing) {
                    return true
                }
                val time = AnimationUtils.currentAnimationTimeMillis()
                // Any scroller can be used for time, since they were started
                // together in scroll mode. We use X here.
                val elapsedTime = time - mScroller.mStartTime

                val duration = mScroller.mDuration
                if (elapsedTime < duration) {
                    val q = mInterpolator.getInterpolation(elapsedTime / duration.toFloat())
                    mScroller.updateScroll(q)
                } else {
                    abortAnimation()
                }
            }

            FLING_MODE -> if (!mScroller.mFinished) {
                if (!mScroller.update()) {
                    if (!mScroller.continueWhenFinished()) {
                        mScroller.finish()
                    }
                }
            }
        }

        return true
    }

    /**
     * Start scrolling by providing a starting point and the distance to travel.
     *
     * @param start Starting scroll offset in pixels. Positive
     * numbers will scroll the content to the left.
     * @param delta Distance to travel. Positive numbers will scroll the
     * content to the left.
     * @param duration Duration of the scroll in milliseconds, 250 by default.
     */
    @JvmOverloads
    fun startScroll(start: Int, delta: Int, duration: Int = DEFAULT_DURATION) {
        mMode = SCROLL_MODE
        mScroller.startScroll(start, delta, duration)
    }

    /**
     * Start scrolling using a spring by providing a starting point and the distance to travel.
     *
     * @param start Starting scroll offset in pixels. Positive
     * numbers will scroll the content to the left.
     * @param delta Distance to travel. Positive numbers will scroll the
     * content to the left.
     * @param duration Duration of the scroll in milliseconds.
     * @param velocity The starting velocity for the spring in px per ms.
     */
    fun startScrollSpring(start: Int, delta: Int, duration: Int, velocity: Float) {
        mMode = SCROLL_MODE
        mScroller.mState = SplineOverScroller.SPRING
        mScroller.startScroll(start, delta, duration, velocity)
    }

    /**
     * Call this when you want to 'spring back' into a valid coordinate range.
     *
     * @param start Starting X coordinate
     * @param min Minimum valid X value
     * @param max Maximum valid X value
     * @return true if a springback was initiated, false if startX and startY were
     * already within the valid range.
     */
    fun springBack(start: Int, min: Int, max: Int): Boolean {
        mMode = FLING_MODE
        return mScroller.springback(start, min, max)
    }

    /**
     * Start scrolling based on a fling gesture. The distance traveled will
     * depend on the initial velocity of the fling.
     * @param start Starting point of the scroll (X)
     * @param velocity Initial velocity of the fling (X) measured in pixels per
     * second.
     * @param min Minimum X value. The scroller will not scroll past this point
     * unless overX > 0. If overfling is allowed, it will use minX as
     * a springback boundary.
     * @param max Maximum X value. The scroller will not scroll past this point
     * unless overX > 0. If overfling is allowed, it will use maxX as
     * a springback boundary.
     * @param over Overfling range. If > 0, horizontal overfling in either
     * direction will be possible.
     */
    @JvmOverloads
    fun fling(start: Int, velocity: Int, min: Int, max: Int, over: Int = 0) {
        var v = velocity
        // Continue a scroll or fling in progress
        if (mFlywheel && !isFinished) {
            val oldVelocityX = mScroller.mCurrVelocity
            if (sign(v.toFloat()) == sign(oldVelocityX)) {
                v = (v + oldVelocityX).toInt()
            }
        }

        mMode = FLING_MODE
        mScroller.fling(start, v, min, max, over)
    }

    /**
     * Notify the scroller that we've reached a horizontal boundary.
     * Normally the information to handle this will already be known
     * when the animation is started, such as in a call to one of the
     * fling functions. However there are cases where this cannot be known
     * in advance. This function will transition the current motion and
     * animate from startX to finalX as appropriate.
     * @param start Starting/current X position
     * @param finalPos Desired final X position
     * @param over Magnitude of overscroll allowed. This should be the maximum
     */
    fun notifyEdgeReached(start: Int, finalPos: Int, over: Int) {
        mScroller.notifyEdgeReached(start, finalPos, over)
    }

    /**
     * Returns whether the current Scroller is currently returning to a valid position.
     * Valid bounds were provided by the [fling] method.
     *
     * One should check this value before calling [startScroll] as the interpolation currently
     * in progress to restore a valid position will then be stopped. The caller has to take into
     * account the fact that the started scroll will start from an overscrolled position.
     *
     * @return true when the current position is overscrolled and in the process of
     * interpolating back to a valid value.
     */
    val isOverScrolled: Boolean
        get() = !mScroller.mFinished && mScroller.mState != SplineOverScroller.SPLINE

    /**
     * Stops the animation. Contrary to [forceFinished],
     * aborting the animating causes the scroller to move to the final x and y
     * positions.
     *
     * @see forceFinished
     */
    fun abortAnimation() {
        mScroller.finish()
    }

    /**
     * Returns the time elapsed since the beginning of the scrolling.
     *
     * @return The elapsed time in milliseconds.
     *
     * @hide
     */
    fun timePassed(): Int {
        val time = AnimationUtils.currentAnimationTimeMillis()
        return (time - mScroller.mStartTime).toInt()
    }

    val isSpringing: Boolean
        get() = mScroller.mState == SplineOverScroller.SPRING && !isFinished

    internal class SplineOverScroller(context: Context) {
        // Initial position
        var mStart = 0

        // Current position
        var mCurrentPosition = 0

        // Final position
        var mFinal = 0

        // Initial velocity
        private var mVelocity = 0

        // Current velocity
        var mCurrVelocity = 0f

        // Constant current deceleration
        private var mDeceleration = 0f

        // Animation starting time, in system milliseconds
        var mStartTime: Long = 0

        // Animation duration, in milliseconds
        var mDuration = 0

        // Duration to complete spline component of animation
        private var mSplineDuration = 0

        // Distance to travel along spline animation
        private var mSplineDistance = 0

        // Whether the animation is currently in progress
        var mFinished = true

        // The allowed overshot distance before boundary is reached.
        private var mOver = 0

        // Fling friction
        private var mFlingFriction = ViewConfiguration.getScrollFriction()

        // Current state of the animation.
        var mState = SPLINE

        private var mSpring: SpringAnimation? = null

        // A context-specific coefficient adjusted to physical values.
        private val mPhysicalCoeff: Float

        init {
            val ppi = context.resources.displayMetrics.density * 160.0f
            mPhysicalCoeff = (SensorManager.GRAVITY_EARTH // g (m/s^2)
                    * 39.37f // inch/meter
                    * ppi
                    * 0.84f) // look and feel tuning
        }

        fun setFriction(friction: Float) {
            mFlingFriction = friction
        }

        fun updateScroll(q: Float) {
            if (mState == SPRING) {
                return
            }
            mCurrentPosition = mStart + Math.round(q * (mFinal - mStart))
        }

        /*
         * Modifies mDuration to the duration it takes to get from start to newFinal using the
         * spline interpolation. The previous duration was needed to get to oldFinal.
         */
        private fun adjustDuration(start: Int, oldFinal: Int, newFinal: Int) {
            val oldDistance = oldFinal - start
            val newDistance = newFinal - start
            val x = abs(newDistance.toFloat() / oldDistance)
            val index = (NB_SAMPLES * x).toInt()
            if (index < NB_SAMPLES) {
                val xInf = index.toFloat() / NB_SAMPLES
                val xSup = (index + 1).toFloat() / NB_SAMPLES
                val tInf = SPLINE_TIME[index]
                val tSup = SPLINE_TIME[index + 1]
                val timeCoef = tInf + (x - xInf) / (xSup - xInf) * (tSup - tInf)
                mDuration = (mDuration * timeCoef).toInt()
            }
        }

        @JvmOverloads
        fun startScroll(start: Int, distance: Int, duration: Int, velocity: Float = 0f) {
            mFinished = false

            mStart = start
            mCurrentPosition = start
            mFinal = start + distance

            mStartTime = AnimationUtils.currentAnimationTimeMillis()
            mDuration = duration

            if (mState == SPRING) {
                mSpring?.cancel()
                val spring = SpringAnimation(this, SPRING_PROPERTY)
                mSpring = spring

                spring.setSpring(SpringForce(mFinal.toFloat())
                    .setStiffness(SpringForce.STIFFNESS_LOW)
                    .setDampingRatio(SpringForce.DAMPING_RATIO_LOW_BOUNCY))
                spring.setStartVelocity(velocity)
                spring.animateToFinalPosition(mFinal.toFloat())
                spring.addEndListener { _, _, _, _ ->
                    finish()
                    mState = SPLINE
                    mSpring = null
                }
            }
            // Unused
            mDeceleration = 0.0f
            mVelocity = 0
        }

        fun finish() {
            val spring = mSpring
            if (spring != null && spring.isRunning) spring.cancel()

            mCurrentPosition = mFinal
            // Not reset since WebView relies on this value for fast fling.
            // TODO: restore when WebView uses the fast fling implemented in this class.
            // mCurrVelocity = 0.0f;
            mFinished = true
        }

        fun setFinalPosition(position: Int) {
            mFinal = position
            if (mState == SPRING) {
                mSpring?.animateToFinalPosition(mFinal.toFloat())
            }
            mSplineDistance = mFinal - mStart
            mFinished = false
        }

        fun extendDuration(extend: Int) {
            val time = AnimationUtils.currentAnimationTimeMillis()
            val elapsedTime = (time - mStartTime).toInt()
            mSplineDuration = elapsedTime + extend
            mDuration = mSplineDuration
            mFinished = false
        }

        fun springback(start: Int, min: Int, max: Int): Boolean {
            mFinished = true

            mFinal = start
            mStart = start
            mCurrentPosition = start
            mVelocity = 0

            mStartTime = AnimationUtils.currentAnimationTimeMillis()
            mDuration = 0

            if (start < min) {
                startSpringback(start, min, 0)
            } else if (start > max) {
                startSpringback(start, max, 0)
            }

            return !mFinished
        }

        private fun startSpringback(start: Int, end: Int, velocity: Int) {
            // mStartTime has been set
            mFinished = false
            mState = CUBIC
            mStart = start
            mCurrentPosition = start
            mFinal = end
            val delta = start - end
            mDeceleration = getDeceleration(delta)
            // TODO take velocity into account
            mVelocity = -delta // only sign is used
            mOver = abs(delta)
            mDuration = (1000.0 * sqrt(-2.0 * delta / mDeceleration)).toInt()
        }

        fun fling(start: Int, velocity: Int, min: Int, max: Int, over: Int) {
            mOver = over
            mFinished = false
            mVelocity = velocity
            mCurrVelocity = velocity.toFloat()
            mSplineDuration = 0
            mDuration = 0
            mStartTime = AnimationUtils.currentAnimationTimeMillis()
            mStart = start
            mCurrentPosition = start

            if (start > max || start < min) {
                startAfterEdge(start, min, max, velocity)
                return
            }

            mState = SPLINE
            var totalDistance = 0.0

            if (velocity != 0) {
                mSplineDuration = getSplineFlingDuration(velocity)
                mDuration = mSplineDuration
                totalDistance = getSplineFlingDistance(velocity)
            }

            mSplineDistance = (totalDistance * sign(velocity.toFloat())).toInt()
            mFinal = start + mSplineDistance

            // Clamp to a valid final position
            if (mFinal < min) {
                adjustDuration(mStart, mFinal, min)
                mFinal = min
            }

            if (mFinal > max) {
                adjustDuration(mStart, mFinal, max)
                mFinal = max
            }
        }

        private fun getSplineDeceleration(velocity: Int): Double {
            return ln((INFLEXION * abs(velocity) / (mFlingFriction * mPhysicalCoeff)).toDouble())
        }

        private fun getSplineFlingDistance(velocity: Int): Double {
            val l = getSplineDeceleration(velocity)
            val decelMinusOne = DECELERATION_RATE - 1.0
            return mFlingFriction * mPhysicalCoeff * exp(DECELERATION_RATE / decelMinusOne * l)
        }

        /* Returns the duration, expressed in milliseconds */
        private fun getSplineFlingDuration(velocity: Int): Int {
            val l = getSplineDeceleration(velocity)
            val decelMinusOne = DECELERATION_RATE - 1.0
            return (1000.0 * exp(l / decelMinusOne)).toInt()
        }

        private fun fitOnBounceCurve(start: Int, end: Int, velocity: Int) {
            // Simulate a bounce that started from edge
            val durationToApex = -velocity / mDeceleration
            // The float cast below is necessary to avoid integer overflow.
            val velocitySquared = velocity.toFloat() * velocity
            val distanceToApex = velocitySquared / 2.0f / abs(mDeceleration)
            val distanceToEdge = abs(end - start).toFloat()
            val totalDuration = sqrt(
                2.0 * (distanceToApex + distanceToEdge) / abs(mDeceleration)).toFloat()
            mStartTime -= (1000.0f * (totalDuration - durationToApex)).toInt().toLong()
            mStart = end
            mCurrentPosition = end
            mVelocity = (-mDeceleration * totalDuration).toInt()
        }

        private fun startBounceAfterEdge(start: Int, end: Int, velocity: Int) {
            mDeceleration = getDeceleration(if (velocity == 0) start - end else velocity)
            fitOnBounceCurve(start, end, velocity)
            onEdgeReached()
        }

        private fun startAfterEdge(start: Int, min: Int, max: Int, velocity: Int) {
            if (start in (min + 1) until max) {
                Log.e("OverScroller", "startAfterEdge called from a valid position")
                mFinished = true
                return
            }
            val positive = start > max
            val edge = if (positive) max else min
            val overDistance = start - edge
            val keepIncreasing = overDistance * velocity >= 0
            if (keepIncreasing) {
                // Will result in a bounce or a to_boundary depending on velocity.
                startBounceAfterEdge(start, edge, velocity)
            } else {
                val totalDistance = getSplineFlingDistance(velocity)
                if (totalDistance > abs(overDistance)) {
                    fling(start, velocity, if (positive) min else start,
                        if (positive) start else max, mOver)
                } else {
                    startSpringback(start, edge, velocity)
                }
            }
        }

        fun notifyEdgeReached(start: Int, end: Int, over: Int) {
            // mState is used to detect successive notifications
            if (mState == SPLINE) {
                mOver = over
                mStartTime = AnimationUtils.currentAnimationTimeMillis()
                // We were in fling/scroll mode before: current velocity is such that distance to
                // edge is increasing. This ensures that startAfterEdge will not start a new fling.
                startAfterEdge(start, end, end, mCurrVelocity.toInt())
            }
        }

        private fun onEdgeReached() {
            // mStart, mVelocity and mStartTime were adjusted to their values when edge was reached.
            // The float cast below is necessary to avoid integer overflow.
            val velocitySquared = mVelocity.toFloat() * mVelocity
            var distance = velocitySquared / (2.0f * abs(mDeceleration))
            val sign = sign(mVelocity.toFloat())

            if (distance > mOver) {
                // Default deceleration is not sufficient to slow us down before boundary
                mDeceleration = -sign * velocitySquared / (2.0f * mOver)
                distance = mOver.toFloat()
            }

            mOver = distance.toInt()
            mState = BALLISTIC
            mFinal = mStart + (if (mVelocity > 0) distance else -distance).toInt()
            mDuration = -(1000.0f * mVelocity / mDeceleration).toInt()
        }

        fun continueWhenFinished(): Boolean {
            when (mState) {
                SPLINE -> {
                    // Duration from start to null velocity
                    if (mDuration < mSplineDuration) {
                        // If the animation was clamped, we reached the edge
                        mStart = mFinal
                        mCurrentPosition = mFinal
                        // TODO Better compute speed when edge was reached
                        mVelocity = mCurrVelocity.toInt()
                        mDeceleration = getDeceleration(mVelocity)
                        mStartTime += mDuration.toLong()
                        onEdgeReached()
                    } else {
                        // Normal stop, no need to continue
                        return false
                    }
                }
                BALLISTIC -> {
                    mStartTime += mDuration.toLong()
                    startSpringback(mFinal, mStart, 0)
                }
                CUBIC -> return false
            }

            update()
            return true
        }

        /*
         * Update the current position and velocity for current time. Returns
         * true if update has been done and false if animation duration has been
         * reached.
         */
        fun update(): Boolean {
            if (mState == SPRING) {
                return mFinished
            }

            val time = AnimationUtils.currentAnimationTimeMillis()
            val currentTime = time - mStartTime

            if (currentTime == 0L) {
                // Skip work but report that we're still going if we have a nonzero duration.
                return mDuration > 0
            }
            if (currentTime > mDuration) {
                return false
            }

            var distance = 0.0
            when (mState) {
                SPLINE -> {
                    val t = currentTime.toFloat() / mSplineDuration
                    val index = (NB_SAMPLES * t).toInt()
                    var distanceCoef = 1f
                    var velocityCoef = 0f
                    if (index < NB_SAMPLES) {
                        val tInf = index.toFloat() / NB_SAMPLES
                        val tSup = (index + 1).toFloat() / NB_SAMPLES
                        val dInf = SPLINE_POSITION[index]
                        val dSup = SPLINE_POSITION[index + 1]
                        velocityCoef = (dSup - dInf) / (tSup - tInf)
                        distanceCoef = dInf + (t - tInf) * velocityCoef
                    }

                    distance = (distanceCoef * mSplineDistance).toDouble()
                    mCurrVelocity = velocityCoef * mSplineDistance / mSplineDuration * 1000.0f
                }

                BALLISTIC -> {
                    val t = currentTime / 1000.0f
                    mCurrVelocity = mVelocity + mDeceleration * t
                    distance = (mVelocity * t + mDeceleration * t * t / 2.0f).toDouble()
                }

                CUBIC -> {
                    val t = currentTime.toFloat() / mDuration
                    val t2 = t * t
                    val sign = sign(mVelocity.toFloat())
                    distance = (sign * mOver * (3.0f * t2 - 2.0f * t * t2)).toDouble()
                    mCurrVelocity = sign * mOver * 6.0f * (-t + t2)
                }
            }

            mCurrentPosition = mStart + Math.round(distance).toInt()

            return true
        }

        companion object {
            // Constant gravity value, used in the deceleration phase.
            private const val GRAVITY = 2000.0f

            private val DECELERATION_RATE = (ln(0.78) / ln(0.9)).toFloat()
            private const val INFLEXION = 0.35f // Tension lines cross at (INFLEXION, 1)
            private const val START_TENSION = 0.5f
            private const val END_TENSION = 1.0f
            private const val P1 = START_TENSION * INFLEXION
            private const val P2 = 1.0f - END_TENSION * (1.0f - INFLEXION)

            private const val NB_SAMPLES = 100
            private val SPLINE_POSITION = FloatArray(NB_SAMPLES + 1)
            private val SPLINE_TIME = FloatArray(NB_SAMPLES + 1)

            const val SPLINE = 0
            const val CUBIC = 1
            const val BALLISTIC = 2
            const val SPRING = 3

            private val SPRING_PROPERTY: FloatPropertyCompat<SplineOverScroller> =
                object : FloatPropertyCompat<SplineOverScroller>("splineOverScrollerSpring") {
                    override fun getValue(scroller: SplineOverScroller): Float {
                        return scroller.mCurrentPosition.toFloat()
                    }

                    override fun setValue(scroller: SplineOverScroller, value: Float) {
                        scroller.mCurrentPosition = value.toInt()
                    }
                }

            init {
                var xMin = 0.0f
                var yMin = 0.0f
                for (i in 0 until NB_SAMPLES) {
                    val alpha = i.toFloat() / NB_SAMPLES

                    var xMax = 1.0f
                    var x: Float
                    var tx: Float
                    var coef: Float
                    while (true) {
                        x = xMin + (xMax - xMin) / 2.0f
                        coef = 3.0f * x * (1.0f - x)
                        tx = coef * ((1.0f - x) * P1 + x * P2) + x * x * x
                        if (abs(tx - alpha) < 1E-5) break
                        if (tx > alpha) xMax = x else xMin = x
                    }
                    SPLINE_POSITION[i] = coef * ((1.0f - x) * START_TENSION + x) + x * x * x

                    var yMax = 1.0f
                    var y: Float
                    var dy: Float
                    while (true) {
                        y = yMin + (yMax - yMin) / 2.0f
                        coef = 3.0f * y * (1.0f - y)
                        dy = coef * ((1.0f - y) * START_TENSION + y) + y * y * y
                        if (abs(dy - alpha) < 1E-5) break
                        if (dy > alpha) yMax = y else yMin = y
                    }
                    SPLINE_TIME[i] = coef * ((1.0f - y) * P1 + y * P2) + y * y * y
                }
                SPLINE_TIME[NB_SAMPLES] = 1.0f
                SPLINE_POSITION[NB_SAMPLES] = 1.0f
            }

            /*
             * Get a signed deceleration that will reduce the velocity.
             */
            private fun getDeceleration(velocity: Int): Float {
                return if (velocity > 0) -GRAVITY else GRAVITY
            }
        }
    }

    private companion object {
        const val DEFAULT_DURATION = 250
        const val SCROLL_MODE = 0
        const val FLING_MODE = 1
    }
}
