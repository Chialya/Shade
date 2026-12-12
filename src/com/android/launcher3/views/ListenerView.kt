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
package com.android.launcher3.views

import android.content.Context
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import com.android.launcher3.AbstractFloatingView

/**
 * An invisible AbstractFloatingView that can run a callback when it is being closed.
 */
class ListenerView(context: Context, attrs: AttributeSet?) : AbstractFloatingView(context, attrs) {

    @JvmField
    var mCloseListener: Runnable? = null

    init {
        visibility = View.GONE
    }

    fun setListener(listener: Runnable?) {
        mCloseListener = listener
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        mIsOpen = true
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        mIsOpen = false
    }

    override fun handleClose(animate: Boolean) {
        if (mIsOpen) {
            val listener = mCloseListener
            if (listener != null) {
                listener.run()
            } else {
                (parent as? ViewGroup)?.removeView(this)
            }
        }
        mIsOpen = false
    }

    override fun isOfType(type: Int): Boolean = (type and TYPE_LISTENER) != 0

    override fun onControllerInterceptTouchEvent(ev: MotionEvent): Boolean {
        if (ev.action == MotionEvent.ACTION_DOWN) {
            handleClose(false)
        }
        // We want other views to be able to intercept the touch so we return false here.
        return false
    }
}
