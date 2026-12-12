/*
 * Copyright (C) 2017 The Android Open Source Project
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

package com.android.launcher3.icons

import android.graphics.Bitmap
import android.graphics.Bitmap.Config

open class BitmapInfo {

    @JvmField
    var icon: Bitmap? = null

    @JvmField
    var color: Int = 0

    open fun applyTo(info: BitmapInfo) {
        info.icon = icon
        info.color = color
    }

    fun isLowRes(): Boolean = LOW_RES_ICON === icon

    companion object {
        @JvmField
        val LOW_RES_ICON: Bitmap = Bitmap.createBitmap(1, 1, Config.ALPHA_8)

        @JvmStatic
        @JvmOverloads
        fun fromBitmap(bitmap: Bitmap?, dominantColorExtractor: ColorExtractor? = null): BitmapInfo {
            val info = BitmapInfo()
            info.icon = bitmap
            info.color = dominantColorExtractor?.findDominantColorByHue(bitmap!!) ?: 0
            return info
        }
    }
}
