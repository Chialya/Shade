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
import android.animation.AnimatorListenerAdapter
import android.animation.ObjectAnimator
import android.animation.TimeInterpolator
import android.animation.ValueAnimator
import android.os.Handler
import android.os.Looper
import android.util.FloatProperty
import android.util.Log
import androidx.dynamicanimation.animation.DynamicAnimation.OnAnimationEndListener
import androidx.dynamicanimation.animation.FloatPropertyCompat.createFloatPropertyCompat
import androidx.dynamicanimation.animation.SpringAnimation
import androidx.dynamicanimation.animation.SpringForce
import com.android.launcher3.config.BaseFlags.Companion.QUICKSTEP_SPRINGS

/**
 * This animator allows for an object's property to be be controlled by an [ObjectAnimator] or
 * a [SpringAnimation]. It extends ValueAnimator so it can be used in an AnimatorSet.
 */
open class SpringObjectAnimator<T>(
    `object`: T, property: FloatProperty<T>, minimumVisibleChange: Float,
    damping: Float, stiffness: Float, vararg values: Float
) : ValueAnimator() {

    private val mObjectAnimator: ObjectAnimator
    private val mValues: FloatArray = values
    private val mSpring: SpringAnimation = SpringAnimation(`object`, createFloatPropertyCompat(property))
    private val mProperty: SpringProperty<T>

    private val mListeners: ArrayList<AnimatorListener> = ArrayList()
    private var mSpringEnded = true
    private var mAnimatorEnded = true
    private var mEnded = true

    init {
        mSpring.setMinimumVisibleChange(minimumVisibleChange)
        mSpring.setSpring(SpringForce(0f)
            .setDampingRatio(damping)
            .setStiffness(stiffness))
        mSpring.setStartVelocity(0.01f)
        mProperty = SpringProperty(property, mSpring)
        mObjectAnimator = ObjectAnimator.ofFloat(`object`, mProperty, *values)
        setFloatValues(*values)

        // We use this listener and track mListeners so that we can sync the animator and spring
        // listeners.
        mObjectAnimator.addListener(object : AnimatorListenerAdapter() {
            override fun onAnimationStart(animation: Animator) {
                mAnimatorEnded = false
                mEnded = false
                for (l in mListeners) {
                    l.onAnimationStart(animation)
                }
            }

            override fun onAnimationEnd(animation: Animator) {
                mAnimatorEnded = true
                tryEnding()
            }

            override fun onAnimationCancel(animation: Animator) {
                for (l in mListeners) {
                    l.onAnimationCancel(animation)
                }
                mSpring.cancel()
            }
        })

        mSpring.addUpdateListener { _, _, _ ->
            mSpringEnded = false
            mEnded = false
        }
        mSpring.addEndListener { _, _, _, _ ->
            mSpringEnded = true
            tryEnding()
        }
    }

    private fun tryEnding() {
        if (DEBUG) {
            Log.d(TAG, "tryEnding#mAnimatorEnded=" + mAnimatorEnded + ", mSpringEnded=" +
                mSpringEnded + ", mEnded=" + mEnded)
        }

        // If springs are disabled, ignore value of mSpringEnded
        if (mAnimatorEnded && (mSpringEnded || !QUICKSTEP_SPRINGS.get()) && !mEnded) {
            for (l in mListeners) {
                l.onAnimationEnd(this)
            }
            mEnded = true
        }
    }

    val spring: SpringAnimation
        get() = mSpring

    /**
     * Initializes and sets up the spring to take over controlling the object.
     */
    fun startSpring(end: Float, velocity: Float, endListener: OnAnimationEndListener?) {
        // Cancel the spring so we can set new start velocity and final position. We need to remove
        // the listener since the spring is not actually ending.
        mSpring.removeEndListener(endListener)
        mSpring.cancel()
        mSpring.addEndListener(endListener)

        mProperty.switchToSpring()

        mSpring.setStartVelocity(velocity)

        val startValue = if (end == 0f) mValues[1] else mValues[0]
        val endValue = if (end == 0f) mValues[0] else mValues[1]
        mSpring.setStartValue(startValue)
        Handler(Looper.getMainLooper()).postDelayed({
            mSpring.animateToFinalPosition(endValue)
        }, startDelay)
    }

    override fun addListener(listener: AnimatorListener) {
        mListeners.add(listener)
    }

    val objectAnimatorListeners: ArrayList<AnimatorListener>?
        get() = mObjectAnimator.listeners

    override fun getListeners(): ArrayList<AnimatorListener> = mListeners

    override fun removeAllListeners() {
        mListeners.clear()
    }

    override fun removeListener(listener: AnimatorListener) {
        mListeners.remove(listener)
    }

    override fun addPauseListener(listener: AnimatorPauseListener) {
        mObjectAnimator.addPauseListener(listener)
    }

    override fun cancel() {
        mObjectAnimator.cancel()
        mSpring.cancel()
    }

    override fun end() {
        mObjectAnimator.end()
    }

    override fun getDuration(): Long = mObjectAnimator.duration

    override fun getInterpolator(): TimeInterpolator? = mObjectAnimator.interpolator

    override fun getStartDelay(): Long = mObjectAnimator.startDelay

    override fun getTotalDuration(): Long = mObjectAnimator.totalDuration

    override fun isPaused(): Boolean = mObjectAnimator.isPaused

    override fun isRunning(): Boolean = mObjectAnimator.isRunning

    override fun isStarted(): Boolean = mObjectAnimator.isStarted

    override fun pause() {
        mObjectAnimator.pause()
    }

    override fun removePauseListener(listener: AnimatorPauseListener) {
        mObjectAnimator.removePauseListener(listener)
    }

    override fun resume() {
        mObjectAnimator.resume()
    }

    override fun setDuration(duration: Long): ValueAnimator = mObjectAnimator.setDuration(duration)

    override fun setInterpolator(value: TimeInterpolator?) {
        mObjectAnimator.interpolator = value
    }

    override fun setStartDelay(startDelay: Long) {
        mObjectAnimator.startDelay = startDelay
    }

    override fun setTarget(target: Any?) {
        mObjectAnimator.setTarget(target)
    }

    override fun start() {
        mObjectAnimator.start()
    }

    override fun setCurrentFraction(fraction: Float) {
        mObjectAnimator.setCurrentFraction(fraction)
    }

    override fun setCurrentPlayTime(playTime: Long) {
        mObjectAnimator.currentPlayTime = playTime
    }

    open class SpringProperty<T>(
        internal val mProperty: FloatProperty<T>, internal val mSpring: SpringAnimation
    ) : FloatProperty<T>(mProperty.name) {

        internal var useSpring = false

        fun switchToSpring() {
            useSpring = true
        }

        override fun get(`object`: T): Float? = mProperty.get(`object`)

        override fun setValue(`object`: T, progress: Float) {
            if (useSpring) {
                mSpring.animateToFinalPosition(progress)
            } else {
                mProperty.setValue(`object`, progress)
            }
        }
    }

    companion object {
        private const val TAG = "SpringObjectAnimator"
        private const val DEBUG = false
    }
}
