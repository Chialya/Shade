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
package com.android.launcher3.touch

import android.graphics.PointF
import android.graphics.Rect
import android.view.GestureDetector
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.MotionEvent.ACTION_CANCEL
import android.view.MotionEvent.ACTION_DOWN
import android.view.MotionEvent.ACTION_MOVE
import android.view.MotionEvent.ACTION_POINTER_UP
import android.view.MotionEvent.ACTION_UP
import android.view.View
import android.view.View.OnTouchListener
import android.view.ViewConfiguration
import com.android.launcher3.AbstractFloatingView
import com.android.launcher3.CellLayout
import com.android.launcher3.Launcher
import com.android.launcher3.LauncherState.Companion.NORMAL
import com.android.launcher3.Workspace
import com.android.launcher3.views.OptionsPopupView

/**
 * Helper class to handle touch on empty space in workspace and show options popup on long press
 */
open class WorkspaceTouchListener(
    private val mLauncher: Launcher,
    private val mWorkspace: Workspace
) : GestureDetector.SimpleOnGestureListener(), OnTouchListener {

    private val mTempRect = Rect()
    private val mTouchDownPoint = PointF()
    // Use twice the touch slop as we are looking for long press which is more
    // likely to cause movement.
    private val mTouchSlop: Float =
        (2 * ViewConfiguration.get(mLauncher).scaledTouchSlop).toFloat()

    private var mLongPressState = STATE_CANCELLED

    private val mGestureDetector = GestureDetector(mWorkspace.context, this)

    override fun onTouch(view: View, ev: MotionEvent): Boolean {
        mGestureDetector.onTouchEvent(ev)

        val action = ev.actionMasked
        if (action == ACTION_DOWN) {
            // Check if we can handle long press.
            var handleLongPress = canHandleLongPress()

            if (handleLongPress) {
                // Check if the event is not near the edges
                val dp = mLauncher.deviceProfile
                val dl = mLauncher.dragLayer
                val insets = dp.insets

                mTempRect.set(
                    insets.left, insets.top, dl.width - insets.right,
                    dl.height - insets.bottom
                )
                mTempRect.inset(dp.edgeMarginPx, dp.edgeMarginPx)
                handleLongPress = mTempRect.contains(ev.x.toInt(), ev.y.toInt())
            }

            if (handleLongPress) {
                mLongPressState = STATE_REQUESTED
                mTouchDownPoint.set(ev.x, ev.y)
            }

            mWorkspace.onTouchEvent(ev)
            // Return true to keep receiving touch events
            return true
        }

        if (mLongPressState == STATE_PENDING_PARENT_INFORM) {
            // Inform the workspace to cancel touch handling
            ev.action = ACTION_CANCEL
            mWorkspace.onTouchEvent(ev)

            ev.action = action
            mLongPressState = STATE_COMPLETED
        }

        val result: Boolean
        if (mLongPressState == STATE_COMPLETED) {
            // We have handled the touch, so workspace does not need to know anything anymore.
            result = true
        } else if (mLongPressState == STATE_REQUESTED) {
            mWorkspace.onTouchEvent(ev)
            if (mWorkspace.isHandlingTouch) {
                cancelLongPress()
            } else if (action == ACTION_MOVE && PointF.length(
                    mTouchDownPoint.x - ev.x, mTouchDownPoint.y - ev.y
                ) > mTouchSlop
            ) {
                cancelLongPress()
            }

            result = true
        } else {
            // We don't want to handle touch, let workspace handle it as usual.
            result = false
        }

        if (action == ACTION_UP || action == ACTION_POINTER_UP) {
            if (!mWorkspace.isHandlingTouch) {
                val currentPage = mWorkspace.getChildAt(mWorkspace.currentPage) as CellLayout?
                if (currentPage != null) {
                    mWorkspace.onWallpaperTap(ev)
                }
            }
        }

        if (action == ACTION_UP || action == ACTION_CANCEL) {
            cancelLongPress()
        }

        return result
    }

    private fun canHandleLongPress(): Boolean {
        return (AbstractFloatingView.getTopOpenView(mLauncher) == null
                && mLauncher.isInState(NORMAL))
    }

    private fun cancelLongPress() {
        mLongPressState = STATE_CANCELLED
    }

    override fun onLongPress(event: MotionEvent) {
        if (mLongPressState == STATE_REQUESTED) {
            if (canHandleLongPress()) {
                mLongPressState = STATE_PENDING_PARENT_INFORM
                mWorkspace.parent.requestDisallowInterceptTouchEvent(true)

                mWorkspace.performHapticFeedback(
                    HapticFeedbackConstants.LONG_PRESS,
                    HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING
                )
                OptionsPopupView.showDefaultOptions(mLauncher, mTouchDownPoint.x, mTouchDownPoint.y)
            } else {
                cancelLongPress()
            }
        }
    }

    companion object {
        /**
         * STATE_PENDING_PARENT_INFORM is the state between longPress performed & the next
         * motionEvent. This next event is used to send an ACTION_CANCEL to Workspace, to that it
         * clears any temporary scroll state. After that, the state is set to COMPLETED, and we
         * just eat up all subsequent motion events.
         */
        private const val STATE_CANCELLED = 0
        private const val STATE_REQUESTED = 1
        private const val STATE_PENDING_PARENT_INFORM = 2
        private const val STATE_COMPLETED = 3
    }
}
