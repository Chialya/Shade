/*
 * Copyright (C) 2012 The Android Open Source Project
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

import android.graphics.drawable.Drawable
import android.util.FloatProperty
import android.util.Property
import android.view.View
import android.view.ViewGroup.LayoutParams

object LauncherAnimUtils {
    /**
     * Durations for various state animations. These are not defined in resources to allow
     * easier access from static classes and enums
     */
    const val ALL_APPS_TRANSITION_MS = 320
    const val OVERVIEW_TRANSITION_MS = 250
    const val SPRING_LOADED_TRANSITION_MS = 150
    const val SPRING_LOADED_EXIT_DELAY = 500

    // The progress of an animation to all apps must be at least this far along to snap to all apps.
    const val MIN_PROGRESS_TO_ALL_APPS = 0.5f

    @JvmField
    val DRAWABLE_ALPHA: Property<Drawable, Int> =
        object : Property<Drawable, Int>(Int::class.javaPrimitiveType, "drawableAlpha") {
            override fun get(drawable: Drawable): Int {
                return drawable.alpha
            }

            override fun set(drawable: Drawable, alpha: Int) {
                drawable.alpha = alpha
            }
        }

    @JvmField
    val SCALE_PROPERTY: FloatProperty<View> = object : FloatProperty<View>("scale") {
        override fun get(view: View): Float {
            return view.scaleX
        }

        override fun setValue(view: View, scale: Float) {
            view.scaleX = scale
            view.scaleY = scale
        }
    }

    /** Increase the duration if we prevented the fling, as we are going against a high velocity. */
    @JvmStatic
    fun blockedFlingDurationFactor(velocity: Float): Int {
        return Utilities.boundToRange(Math.abs(velocity) / 2, 2f, 6f).toInt()
    }

    @JvmField
    val LAYOUT_WIDTH: Property<LayoutParams, Int> =
        object : Property<LayoutParams, Int>(Int::class.javaPrimitiveType, "width") {
            override fun get(lp: LayoutParams): Int {
                return lp.width
            }

            override fun set(lp: LayoutParams, width: Int) {
                lp.width = width
            }
        }

    @JvmField
    val LAYOUT_HEIGHT: Property<LayoutParams, Int> =
        object : Property<LayoutParams, Int>(Int::class.javaPrimitiveType, "height") {
            override fun get(lp: LayoutParams): Int {
                return lp.height
            }

            override fun set(lp: LayoutParams, height: Int) {
                lp.height = height
            }
        }

    @JvmField
    val VIEW_TRANSLATE_X: FloatProperty<View> =
        View.TRANSLATION_X as? FloatProperty<View> ?: object : FloatProperty<View>("translateX") {
            override fun setValue(view: View, v: Float) {
                view.translationX = v
            }

            override fun get(view: View): Float {
                return view.translationX
            }
        }

    @JvmField
    val VIEW_TRANSLATE_Y: FloatProperty<View> =
        View.TRANSLATION_Y as? FloatProperty<View> ?: object : FloatProperty<View>("translateY") {
            override fun setValue(view: View, v: Float) {
                view.translationY = v
            }

            override fun get(view: View): Float {
                return view.translationY
            }
        }
}
