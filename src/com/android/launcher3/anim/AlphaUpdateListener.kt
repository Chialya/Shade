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

package com.android.launcher3.anim

import android.animation.Animator
import android.animation.ValueAnimator
import android.animation.ValueAnimator.AnimatorUpdateListener
import android.view.View
import android.view.ViewGroup

/**
 * A convenience class to update a view's visibility state after an alpha animation.
 */
open class AlphaUpdateListener(private val mView: View) : AnimationSuccessListener(),
    AnimatorUpdateListener {

    override fun onAnimationUpdate(arg0: ValueAnimator) {
        updateVisibility(mView)
    }

    override fun onAnimationSuccess(animator: Animator) {
        updateVisibility(mView)
    }

    override fun onAnimationStart(arg0: Animator) {
        // We want the views to be visible for animation, so fade-in/out is visible
        mView.visibility = View.VISIBLE
    }

    companion object {
        const val ALPHA_CUTOFF_THRESHOLD = 0.01f

        @JvmStatic
        fun updateVisibility(view: View) {
            if (view.alpha < ALPHA_CUTOFF_THRESHOLD && view.visibility != View.INVISIBLE) {
                view.visibility = View.INVISIBLE
            } else if (view.alpha > ALPHA_CUTOFF_THRESHOLD
                && view.visibility != View.VISIBLE) {
                if (view is ViewGroup) {
                    val oldFocusability = view.descendantFocusability
                    view.descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
                    view.visibility = View.VISIBLE
                    view.descendantFocusability = oldFocusability
                } else {
                    view.visibility = View.VISIBLE
                }
            }
        }
    }
}
