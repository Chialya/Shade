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

import androidx.dynamicanimation.animation.DynamicAnimation.OnAnimationEndListener
import androidx.dynamicanimation.animation.FlingAnimation
import androidx.dynamicanimation.animation.FloatPropertyCompat
import androidx.dynamicanimation.animation.SpringAnimation
import androidx.dynamicanimation.animation.SpringForce

/**
 * Given a property to animate and a target value and starting velocity, first apply friction to
 * the fling until we pass the target, then apply a spring force to pull towards the target.
 *
 * Kotlin constructors cannot declare type parameters, so the object/property pair is typed
 * loosely here; FlingAnimation and SpringAnimation only use them together.
 */
open class FlingSpringAnim(
    `object`: Any?, property: FloatPropertyCompat<*>, startPosition: Float,
    targetPosition: Float, startVelocity: Float, minVisChange: Float, minValue: Float,
    maxValue: Float, springVelocityFactor: Float, onEndListener: OnAnimationEndListener?
) {

    private val mFlingAnim: FlingAnimation
    private var mSpringAnim: SpringAnimation? = null

    var targetPosition: Float = targetPosition
        private set

    init {
        @Suppress("UNCHECKED_CAST")
        val typedProperty = property as FloatPropertyCompat<Any?>
        mFlingAnim = FlingAnimation(`object`, typedProperty)
            .setFriction(FLING_FRICTION)
            // Have the spring pull towards the target if we've slowed down too much before
            // reaching it.
            .setMinimumVisibleChange(minVisChange)
            .setStartVelocity(startVelocity)
            .setMinValue(minValue)
            .setMaxValue(maxValue)
        mFlingAnim.addEndListener { _, _, value, velocity ->
            val spring = SpringAnimation(`object`, typedProperty)
                .setStartValue(value)
                .setStartVelocity(velocity * springVelocityFactor)
                .setSpring(SpringForce(this.targetPosition)
                    .setStiffness(SPRING_STIFFNESS)
                    .setDampingRatio(SPRING_DAMPING))
            mSpringAnim = spring
            spring.addEndListener(onEndListener)
            spring.animateToFinalPosition(this.targetPosition)
        }
    }

    fun updatePosition(startPosition: Float, targetPosition: Float) {
        mFlingAnim.setMinValue(Math.min(startPosition, targetPosition))
            .setMaxValue(Math.max(startPosition, targetPosition))
        this.targetPosition = targetPosition
        mSpringAnim?.animateToFinalPosition(this.targetPosition)
    }

    fun start() {
        mFlingAnim.start()
    }

    fun end() {
        mFlingAnim.cancel()
        val spring = mSpringAnim!!
        if (spring.canSkipToEnd()) {
            spring.skipToEnd()
        }
    }

    companion object {
        private const val FLING_FRICTION = 1.5f
        private const val SPRING_STIFFNESS = 200f
        private const val SPRING_DAMPING = 0.8f
    }
}
