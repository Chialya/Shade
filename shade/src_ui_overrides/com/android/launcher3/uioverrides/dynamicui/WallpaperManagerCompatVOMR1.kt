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

package com.android.launcher3.uioverrides.dynamicui

import android.app.WallpaperColors
import android.app.WallpaperManager
import android.content.Context
import android.os.Handler
import android.os.Looper

class WallpaperManagerCompatVOMR1 internal constructor(context: Context) : WallpaperManagerCompat() {
    private val mWm: WallpaperManager = context.getSystemService(WallpaperManager::class.java)

    override fun getWallpaperColors(which: Int): WallpaperColorsCompat? =
        convertColorsObject(mWm.getWallpaperColors(which))

    override fun addOnColorsChangedListener(listener: OnColorsChangedListenerCompat) {
        val onChangeListener = WallpaperManager.OnColorsChangedListener { colors, which ->
            listener.onColorsChanged(convertColorsObject(colors), which)
        }
        // Main thread, as before (null handler meant the main looper).
        mWm.addOnColorsChangedListener(onChangeListener, Handler(Looper.getMainLooper()))
    }

    private fun convertColorsObject(colors: WallpaperColors?): WallpaperColorsCompat? {
        if (colors == null) {
            return null
        }
        val primaryVal = colors.primaryColor.toArgb()
        val secondaryVal = colors.secondaryColor?.toArgb() ?: 0
        val tertiaryVal = colors.tertiaryColor?.toArgb() ?: 0
        // Public API since Android 12 (API 31); previously only reachable via reflection.
        return WallpaperColorsCompat(primaryVal, secondaryVal, tertiaryVal, colors.colorHints)
    }
}
