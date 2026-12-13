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

package com.android.launcher3

import android.content.res.Resources
import android.util.DisplayMetrics
import android.util.TypedValue

object ResourceUtils {
    const val NAVBAR_LANDSCAPE_LEFT_RIGHT_SIZE = "navigation_bar_width"
    const val NAVBAR_BOTTOM_GESTURE_SIZE = "navigation_bar_gesture_height"

    @JvmStatic
    fun getNavbarSize(resName: String, res: Resources): Int {
        return getDimenByName(resName, res, 48)
    }

    private fun getDimenByName(resName: String, res: Resources, defaultValue: Int): Int {
        val frameSizeResID = res.getIdentifier(resName, "dimen", "android")
        return if (frameSizeResID != 0) {
            res.getDimensionPixelSize(frameSizeResID)
        } else {
            pxFromDp(defaultValue.toFloat(), res.displayMetrics)
        }
    }

    @JvmStatic
    fun pxFromDp(size: Float, metrics: DisplayMetrics): Int {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, size, metrics))
    }
}
