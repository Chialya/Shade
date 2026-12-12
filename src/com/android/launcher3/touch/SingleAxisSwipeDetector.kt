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
import kotlin.math.abs
import kotlin.math.max

/**
 * One dimensional scroll/drag/swipe gesture detector (either HORIZONTAL or VERTICAL).
 */
open class SingleAxisSwipeDetector @VisibleForTesting protected constructor(
    config: ViewConfiguration,
    /* Client of this gesture detector can register a callback. */
    private val mListener: Listener,
    private val mDir: Direction,
    isRtl: Boolean
) : BaseSwipeDetector(config, isRtl) {

    var scrollDirections = 0
        private set

    constructor(context: Context, l: Listener, dir: Direction) :
            this(ViewConfiguration.get(context), l, dir, Utilities.isRtl(context.resources))

    fun setDetectableScrollConditions(scrollDirectionFlags: Int, ignoreSlop: Boolean) {
        scrollDirections = scrollDirectionFlags
        mIgnoreSlopWhenSettling = ignoreSlop
    }

    /**
     * Returns if the start drag was towards the positive direction or negative.
     *
     * @see setDetectableScrollConditions
     * @see DIRECTION_BOTH
     */
    fun wasInitialTouchPositive(): Boolean {
        return mDir.isPositive(mDir.extractDirection(mSubtractDisplacement))
    }

    override fun shouldScrollStart(displacement: PointF): Boolean {
        // Reject cases where the angle or slop condition is not met.
        if (!mDir.canScrollStart(displacement, mTouchSlop)) {
            return false
        }

        // Check if the client is interested in scroll in current direction.
        val displacementComponent = mDir.extractDirection(displacement)
        return canScrollNegative(displacementComponent) || canScrollPositive(displacementComponent)
    }

    private fun canScrollNegative(displacement: Float): Boolean {
        return (scrollDirections and DIRECTION_NEGATIVE) > 0 && mDir.isNegative(displacement)
    }

    private fun canScrollPositive(displacement: Float): Boolean {
        return (scrollDirections and DIRECTION_POSITIVE) > 0 && mDir.isPositive(displacement)
    }

    override fun reportDragStartInternal(recatch: Boolean) {
        mListener.onDragStart(!recatch)
    }

    override fun reportDraggingInternal(displacement: PointF, event: MotionEvent) {
        mListener.onDrag(mDir.extractDirection(displacement), event)
    }

    override fun reportDragEndInternal(velocity: PointF) {
        val velocityComponent = mDir.extractDirection(velocity)
        mListener.onDragEnd(velocityComponent)
    }

    /** Listener to receive updates on the swipe.  */
    interface Listener {
        /** @param start whether this was the original drag start, as opposed to a recatch. */
        fun onDragStart(start: Boolean)

        // TODO remove
        fun onDrag(displacement: Float): Boolean

        fun onDrag(displacement: Float, event: MotionEvent): Boolean {
            return onDrag(displacement)
        }

        fun onDragEnd(velocity: Float)
    }

    abstract class Direction {

        internal abstract fun isPositive(displacement: Float): Boolean

        internal abstract fun isNegative(displacement: Float): Boolean

        /** Returns the part of the given [PointF] that is relevant to this direction.  */
        internal abstract fun extractDirection(point: PointF): Float

        /** Reject cases where the angle or slop condition is not met.  */
        internal abstract fun canScrollStart(displacement: PointF, touchSlop: Float): Boolean
    }

    companion object {
        const val DIRECTION_POSITIVE = 1 shl 0
        const val DIRECTION_NEGATIVE = 1 shl 1
        const val DIRECTION_BOTH = DIRECTION_NEGATIVE or DIRECTION_POSITIVE

        @JvmField
        val VERTICAL: Direction = object : Direction() {

            override fun isPositive(displacement: Float): Boolean {
                // Up
                return displacement < 0
            }

            override fun isNegative(displacement: Float): Boolean {
                // Down
                return displacement > 0
            }

            override fun extractDirection(point: PointF): Float {
                return point.y
            }

            override fun canScrollStart(displacement: PointF, touchSlop: Float): Boolean {
                return abs(displacement.y) >= max(abs(displacement.x), touchSlop)
            }
        }

        @JvmField
        val HORIZONTAL: Direction = object : Direction() {

            override fun isPositive(displacement: Float): Boolean {
                // Right
                return displacement > 0
            }

            override fun isNegative(displacement: Float): Boolean {
                // Left
                return displacement < 0
            }

            override fun extractDirection(point: PointF): Float {
                return point.x
            }

            override fun canScrollStart(displacement: PointF, touchSlop: Float): Boolean {
                return abs(displacement.x) >= max(abs(displacement.y), touchSlop)
            }
        }
    }
}
