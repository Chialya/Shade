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

package com.android.launcher3

import android.animation.Animator
import android.app.ActivityOptions
import android.content.Context
import android.view.View
import com.android.launcher3.util.ResourceBasedOverride

/**
 * Manages the opening and closing app transitions from Launcher.
 */
open class LauncherAppTransitionManager : ResourceBasedOverride {

    open fun getActivityLaunchOptions(launcher: Launcher, v: View?): ActivityOptions {
        if (v == null) {
            return ActivityOptions.makeBasic()
        }
        var left = 0
        var top = 0
        var width = v.measuredWidth
        var height = v.measuredHeight
        if (v is BubbleTextView) {
            // Launch from center of icon, not entire view
            val icon = v.icon
            if (icon != null) {
                val bounds = icon.bounds
                left = (width - bounds.width()) / 2
                top = v.paddingTop
                width = bounds.width()
                height = bounds.height()
            }
        }
        return ActivityOptions.makeClipRevealAnimation(v, left, top, width, height)
    }

    open fun supportsAdaptiveIconAnimation(): Boolean {
        return false
    }

    /**
     * Number of animations which run on state properties.
     */
    open val stateElementAnimationsCount: Int
        get() = 0

    open fun createStateElementAnimation(index: Int, vararg values: Float): Animator {
        throw RuntimeException("Unknown gesture animation $index")
    }

    companion object {
        @JvmStatic
        fun newInstance(context: Context): LauncherAppTransitionManager {
            return ResourceBasedOverride.Overrides.getObject(
                LauncherAppTransitionManager::class.java,
                context, R.string.app_transition_manager_class
            )
        }
    }
}
