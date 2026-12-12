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

import android.view.View
import android.view.ViewConfiguration
import com.android.launcher3.util.Thunk

open class CheckLongPressHelper @JvmOverloads constructor(
    @Thunk @JvmField var mView: View,
    @Thunk @JvmField var mListener: View.OnLongClickListener? = null
) {
    @Thunk @JvmField var mHasPerformedLongPress = false
    private var mLongPressTimeoutFactor = DEFAULT_LONG_PRESS_TIMEOUT_FACTOR
    private var mPendingCheckForLongPress: CheckForLongPress? = null

    internal inner class CheckForLongPress : Runnable {
        override fun run() {
            if (mView.parent != null && mView.hasWindowFocus() && !mHasPerformedLongPress) {
                val handled: Boolean = mListener?.onLongClick(mView) ?: mView.performLongClick()
                if (handled) {
                    mView.isPressed = false
                    mHasPerformedLongPress = true
                }
            }
        }
    }

    /**
     * Overrides the default long press timeout.
     */
    fun setLongPressTimeoutFactor(longPressTimeoutFactor: Float) {
        mLongPressTimeoutFactor = longPressTimeoutFactor
    }

    fun postCheckForLongPress() {
        mHasPerformedLongPress = false

        val check = mPendingCheckForLongPress ?: CheckForLongPress().also {
            mPendingCheckForLongPress = it
        }
        mView.postDelayed(
            check,
            (ViewConfiguration.getLongPressTimeout() * mLongPressTimeoutFactor).toLong()
        )
    }

    fun cancelLongPress() {
        mHasPerformedLongPress = false
        mPendingCheckForLongPress?.let {
            mView.removeCallbacks(it)
            mPendingCheckForLongPress = null
        }
    }

    fun hasPerformedLongPress(): Boolean {
        return mHasPerformedLongPress
    }

    companion object {
        const val DEFAULT_LONG_PRESS_TIMEOUT_FACTOR = 0.75f
    }
}
