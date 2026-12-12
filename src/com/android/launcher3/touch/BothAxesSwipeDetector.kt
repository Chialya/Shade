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
package com.android.launcher3.touch

import android.content.Context
import android.graphics.PointF
import android.view.MotionEvent
import android.view.ViewConfiguration
import androidx.annotation.VisibleForTesting
import com.android.launcher3.Utilities

/**
 * Two dimensional scroll/drag/swipe gesture detector that reports x and y displacement/velocity.
 */
open class BothAxesSwipeDetector @VisibleForTesting protected constructor(
    config: ViewConfiguration,
    /* Client of this gesture detector can register a callback. */
    private val mListener: Listener,
    isRtl: Boolean
) : BaseSwipeDetector(config, isRtl) {

    private var mScrollDirections = 0

    constructor(context: Context, l: Listener) :
            this(ViewConfiguration.get(context), l, Utilities.isRtl(context.resources))

    fun setDetectableScrollConditions(scrollDirectionFlags: Int, ignoreSlop: Boolean) {
        mScrollDirections = scrollDirectionFlags
        mIgnoreSlopWhenSettling = ignoreSlop
    }

    override fun shouldScrollStart(displacement: PointF): Boolean {
        // Check if the client is interested in scroll in current direction.
        val canScrollUp = (mScrollDirections and DIRECTION_UP) > 0
                && displacement.y <= -mTouchSlop
        val canScrollRight = (mScrollDirections and DIRECTION_RIGHT) > 0
                && displacement.x >= mTouchSlop
        val canScrollDown = (mScrollDirections and DIRECTION_DOWN) > 0
                && displacement.y >= mTouchSlop
        val canScrollLeft = (mScrollDirections and DIRECTION_LEFT) > 0
                && displacement.x <= -mTouchSlop
        return canScrollUp || canScrollRight || canScrollDown || canScrollLeft
    }

    override fun reportDragStartInternal(recatch: Boolean) {
        mListener.onDragStart(!recatch)
    }

    override fun reportDraggingInternal(displacement: PointF, event: MotionEvent) {
        mListener.onDrag(displacement, event)
    }

    override fun reportDragEndInternal(velocity: PointF) {
        mListener.onDragEnd(velocity)
    }

    /** Listener to receive updates on the swipe.  */
    interface Listener {
        /** @param start whether this was the original drag start, as opposed to a recatch. */
        fun onDragStart(start: Boolean)

        fun onDrag(displacement: PointF, motionEvent: MotionEvent): Boolean

        fun onDragEnd(velocity: PointF)
    }

    companion object {
        const val DIRECTION_UP = 1 shl 0
        // Note that this will track left instead of right in RTL.
        const val DIRECTION_RIGHT = 1 shl 1
        const val DIRECTION_DOWN = 1 shl 2
        // Note that this will track right instead of left in RTL.
        const val DIRECTION_LEFT = 1 shl 3
    }
}
