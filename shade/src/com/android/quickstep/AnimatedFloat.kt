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

package com.android.quickstep

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ObjectAnimator
import android.util.FloatProperty

/**
 * A mutable float which allows animating the value
 */
class AnimatedFloat(private val mUpdateCallback: Runnable) {
    private var mValueAnimator: ObjectAnimator? = null

    @JvmField
    var value = 0f

    fun animateToValue(start: Float, end: Float): ObjectAnimator {
        cancelAnimation()
        val animator = ObjectAnimator.ofFloat(this, VALUE, start, end)
        animator.addListener(object : AnimatorListenerAdapter() {
            override fun onAnimationEnd(a: Animator) {
                if (mValueAnimator === a) {
                    mValueAnimator = null
                }
            }
        })
        mValueAnimator = animator
        return animator
    }

    /**
     * Changes the value and calls the callback.
     * Note that the value can be directly accessed as well to avoid notifying the callback.
     */
    fun updateValue(v: Float) {
        if (v.compareTo(value) != 0) {
            value = v
            mUpdateCallback.run()
        }
    }

    fun cancelAnimation() {
        mValueAnimator?.cancel()
    }

    fun finishAnimation() {
        mValueAnimator?.let { if (it.isRunning) it.end() }
    }

    fun getCurrentAnimation(): ObjectAnimator? = mValueAnimator

    companion object {
        @JvmField
        val VALUE: FloatProperty<AnimatedFloat> = object : FloatProperty<AnimatedFloat>("value") {
            override fun setValue(obj: AnimatedFloat, v: Float) {
                obj.updateValue(v)
            }

            override fun get(obj: AnimatedFloat): Float = obj.value
        }
    }
}
