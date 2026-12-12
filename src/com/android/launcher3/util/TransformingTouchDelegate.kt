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
package com.android.launcher3.util

import android.graphics.Rect
import android.graphics.RectF
import android.view.MotionEvent
import android.view.TouchDelegate
import android.view.View

/**
 * This class differs from the framework [TouchDelegate] in that it transforms the
 * coordinates of the motion event to the provided bounds.
 *
 * You can also modify the bounds post construction. Since the bounds are available during layout,
 * this avoids new object creation during every layout.
 */
open class TransformingTouchDelegate(private var mDelegateView: View) :
    TouchDelegate(sTempRect, mDelegateView) {

    private val mBounds = RectF()
    private val mTouchCheckBounds = RectF()

    private var mTouchExtension = 0f
    private var mWasTouchOutsideBounds = false

    private var mDelegateTargeted = false

    fun setBounds(left: Int, top: Int, right: Int, bottom: Int) {
        mBounds.set(left.toFloat(), top.toFloat(), right.toFloat(), bottom.toFloat())
        updateTouchBounds()
    }

    fun extendTouchBounds(extension: Float) {
        mTouchExtension = extension
        updateTouchBounds()
    }

    private fun updateTouchBounds() {
        mTouchCheckBounds.set(mBounds)
        mTouchCheckBounds.inset(-mTouchExtension, -mTouchExtension)
    }

    fun setDelegateView(view: View) {
        mDelegateView = view
    }

    /**
     * Will forward touch events to the delegate view if the event is within the bounds
     * specified in the constructor.
     *
     * @param event The touch event to forward
     * @return True if the event was forwarded to the delegate, false otherwise.
     */
    override fun onTouchEvent(event: MotionEvent): Boolean {
        var sendToDelegate = false
        when (event.action) {
            MotionEvent.ACTION_DOWN -> {
                mDelegateTargeted = mTouchCheckBounds.contains(event.x, event.y)
                if (mDelegateTargeted) {
                    mWasTouchOutsideBounds = !mBounds.contains(event.x, event.y)
                    sendToDelegate = true
                }
            }
            MotionEvent.ACTION_MOVE -> sendToDelegate = mDelegateTargeted
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                sendToDelegate = mDelegateTargeted
                mDelegateTargeted = false
            }
        }
        var handled = false
        if (sendToDelegate) {
            val x = event.x
            val y = event.y
            if (mWasTouchOutsideBounds) {
                event.setLocation(mBounds.centerX(), mBounds.centerY())
            } else {
                event.offsetLocation(-mBounds.left, -mBounds.top)
            }
            handled = mDelegateView.dispatchTouchEvent(event)
            event.setLocation(x, y)
        }
        return handled
    }

    private companion object {
        val sTempRect = Rect()
    }
}
