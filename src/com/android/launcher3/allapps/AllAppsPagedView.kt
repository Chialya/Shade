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
package com.android.launcher3.allapps

import android.content.Context
import android.util.AttributeSet
import android.view.MotionEvent
import com.android.launcher3.PagedView
import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.sqrt

class AllAppsPagedView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyle: Int = 0
) : PagedView<PersonalWorkSlidingTabStrip>(context, attrs, defStyle) {

    override fun getCurrentPageDescription(): String {
        // Not necessary, tab-bar already has two tabs with their own descriptions.
        return ""
    }

    override fun onScrollChanged(l: Int, t: Int, oldl: Int, oldt: Int) {
        super.onScrollChanged(l, t, oldl, oldt)
        mPageIndicator?.setScroll(l, mMaxScrollX)
    }

    override fun determineScrollingStart(ev: MotionEvent) {
        val absDeltaX = abs(ev.x - downMotionX)
        val absDeltaY = abs(ev.y - downMotionY)

        if (absDeltaX.compareTo(0f) == 0) return

        val slope = absDeltaY / absDeltaX
        var theta = atan(slope.toDouble()).toFloat()

        if (absDeltaX > mTouchSlop || absDeltaY > mTouchSlop) {
            cancelCurrentPageLongPress()
        }

        if (theta > MAX_SWIPE_ANGLE) {
            return
        } else if (theta > START_DAMPING_TOUCH_SLOP_ANGLE) {
            theta -= START_DAMPING_TOUCH_SLOP_ANGLE
            val extraRatio =
                sqrt((theta / (MAX_SWIPE_ANGLE - START_DAMPING_TOUCH_SLOP_ANGLE)).toDouble())
                    .toFloat()
            super.determineScrollingStart(ev, 1 + TOUCH_SLOP_DAMPING_FACTOR * extraRatio)
        } else {
            super.determineScrollingStart(ev)
        }
    }

    override fun hasOverlappingRendering(): Boolean = false

    override fun isVerticalScrollable(): Boolean = false

    companion object {
        private val START_DAMPING_TOUCH_SLOP_ANGLE = Math.PI.toFloat() / 6
        private val MAX_SWIPE_ANGLE = Math.PI.toFloat() / 3
        private const val TOUCH_SLOP_DAMPING_FACTOR = 4f
    }
}
