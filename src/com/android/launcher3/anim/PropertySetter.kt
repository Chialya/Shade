/*
 * Copyright (C) 2016 The Android Open Source Project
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
import android.animation.TimeInterpolator
import android.util.Property
import android.view.View

/**
 * Utility class for setting a property with or without animation
 */
open class PropertySetter {

    open fun setViewAlpha(view: View?, alpha: Float, interpolator: TimeInterpolator?) {
        if (view != null) {
            view.alpha = alpha
            AlphaUpdateListener.updateVisibility(view)
        }
    }

    open fun <T> setFloat(
        target: T, property: Property<T, Float>, value: Float, interpolator: TimeInterpolator?
    ) {
        property.set(target, value)
    }

    open fun <T> setInt(
        target: T, property: Property<T, Int>, value: Int, interpolator: TimeInterpolator?
    ) {
        property.set(target, value)
    }

    open class AnimatedPropertySetter(
        private val mDuration: Long, private val mStateAnimator: AnimatorSetBuilder
    ) : PropertySetter() {

        override fun setViewAlpha(view: View?, alpha: Float, interpolator: TimeInterpolator?) {
            if (view == null || view.alpha == alpha) {
                return
            }
            val anim = ObjectAnimator.ofFloat(view, View.ALPHA, alpha)
            anim.addListener(AlphaUpdateListener(view))
            anim.setDuration(mDuration).interpolator = interpolator
            mStateAnimator.play(anim)
        }

        override fun <T> setFloat(
            target: T, property: Property<T, Float>, value: Float, interpolator: TimeInterpolator?
        ) {
            if (property.get(target) == value) {
                return
            }
            val anim: Animator = ObjectAnimator.ofFloat(target, property, value)
            anim.setDuration(mDuration).interpolator = interpolator
            mStateAnimator.play(anim)
        }

        override fun <T> setInt(
            target: T, property: Property<T, Int>, value: Int, interpolator: TimeInterpolator?
        ) {
            if (property.get(target) == value) {
                return
            }
            val anim: Animator = ObjectAnimator.ofInt(target, property, value)
            anim.setDuration(mDuration).interpolator = interpolator
            mStateAnimator.play(anim)
        }
    }

    companion object {
        @JvmField
        val NO_ANIM_PROPERTY_SETTER = PropertySetter()
    }
}
