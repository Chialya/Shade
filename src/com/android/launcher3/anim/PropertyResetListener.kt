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
import android.animation.AnimatorListenerAdapter
import android.animation.ObjectAnimator
import android.util.Property

/**
 * An AnimatorListener that sets the given property to the given value at the end of the animation.
 */
open class PropertyResetListener<T, V>(
    private val mPropertyToReset: Property<T, V>, private val mResetToValue: V
) : AnimatorListenerAdapter() {

    override fun onAnimationEnd(animation: Animator) {
        @Suppress("UNCHECKED_CAST")
        mPropertyToReset.set((animation as ObjectAnimator).target as T, mResetToValue)
    }
}
