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
package com.android.launcher3.dragndrop

import android.graphics.PointF
import android.os.SystemClock
import android.view.DragEvent
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.ViewConfiguration
import com.android.launcher3.ButtonDropTarget
import com.android.launcher3.DropTarget
import com.android.launcher3.Launcher
import com.android.launcher3.R
import com.android.launcher3.util.FlingAnimation
import kotlin.math.acos

/**
 * Utility class to manage fling to delete action during drag and drop.
 */
class FlingToDeleteHelper(private val mLauncher: Launcher) {

    private val mFlingToDeleteThresholdVelocity: Int = mLauncher.resources
        .getDimensionPixelSize(R.dimen.drag_flingToDeleteMinVelocity)

    private var mDropTarget: ButtonDropTarget? = null
    private var mVelocityTracker: VelocityTracker? = null

    fun recordMotionEvent(ev: MotionEvent) {
        val tracker = mVelocityTracker ?: VelocityTracker.obtain().also { mVelocityTracker = it }
        tracker.addMovement(ev)
    }

    /**
     * Same as [recordMotionEvent]. It creates a temporary [MotionEvent] object
     * using {@param event} for tracking velocity.
     */
    fun recordDragEvent(dragStartTime: Long, event: DragEvent) {
        val motionAction: Int = when (event.action) {
            DragEvent.ACTION_DRAG_STARTED -> MotionEvent.ACTION_DOWN
            DragEvent.ACTION_DRAG_LOCATION -> MotionEvent.ACTION_MOVE
            DragEvent.ACTION_DRAG_ENDED -> MotionEvent.ACTION_UP
            else -> return
        }
        val emulatedEvent = MotionEvent.obtain(dragStartTime, SystemClock.uptimeMillis(),
            motionAction, event.x, event.y, 0)
        recordMotionEvent(emulatedEvent)
        emulatedEvent.recycle()
    }

    fun releaseVelocityTracker() {
        mVelocityTracker?.recycle()
        mVelocityTracker = null
    }

    val dropTarget: DropTarget?
        get() = mDropTarget

    fun getFlingAnimation(dragObject: DropTarget.DragObject, options: DragOptions): Runnable? {
        val vel = isFlingingToDelete()
        options.isFlingToDelete = vel != null
        if (vel == null) {
            return null
        }
        return FlingAnimation(dragObject, vel, mDropTarget!!, mLauncher, options)
    }

    /**
     * Determines whether the user flung the current item to delete it.
     *
     * @return the vector at which the item was flung, or null if no fling was detected.
     */
    private fun isFlingingToDelete(): PointF? {
        val tracker = mVelocityTracker ?: return null
        if (mDropTarget == null) {
            mDropTarget = mLauncher.findViewById<ButtonDropTarget>(R.id.delete_target_text)
        }
        val dropTarget = mDropTarget
        if (dropTarget == null || !dropTarget.isDropEnabled()) return null
        val config = ViewConfiguration.get(mLauncher)
        tracker.computeCurrentVelocity(1000, config.scaledMaximumFlingVelocity.toFloat())
        val vel = PointF(tracker.xVelocity, tracker.yVelocity)
        var theta = MAX_FLING_DEGREES + 1
        if (tracker.yVelocity < mFlingToDeleteThresholdVelocity) {
            // Do a quick dot product test to ensure that we are flinging upwards
            val upVec = PointF(0f, -1f)
            theta = getAngleBetweenVectors(vel, upVec)
        } else if (mLauncher.deviceProfile.isVerticalBarLayout &&
            tracker.xVelocity < mFlingToDeleteThresholdVelocity) {
            // Remove icon is on left side instead of top, so check if we are flinging to the
            // left.
            val leftVec = PointF(-1f, 0f)
            theta = getAngleBetweenVectors(vel, leftVec)
        }
        if (theta <= Math.toRadians(MAX_FLING_DEGREES.toDouble())) {
            return vel
        }
        return null
    }

    private fun getAngleBetweenVectors(vec1: PointF, vec2: PointF): Float {
        return acos(((vec1.x * vec2.x) + (vec1.y * vec2.y)) /
                (vec1.length() * vec2.length()))
    }

    companion object {
        private const val MAX_FLING_DEGREES = 35f
    }
}
