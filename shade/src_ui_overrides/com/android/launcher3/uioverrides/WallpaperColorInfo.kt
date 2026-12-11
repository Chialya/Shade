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

package com.android.launcher3.uioverrides

import android.app.WallpaperManager.FLAG_SYSTEM
import android.content.Context
import android.graphics.Color
import com.android.launcher3.uioverrides.dynamicui.ColorExtractionAlgorithm
import com.android.launcher3.uioverrides.dynamicui.WallpaperColorsCompat
import com.android.launcher3.uioverrides.dynamicui.WallpaperManagerCompat

class WallpaperColorInfo private constructor(context: Context) :
    WallpaperManagerCompat.OnColorsChangedListenerCompat {

    private val mListeners = ArrayList<OnChangeListener>()
    private val mWallpaperManager: WallpaperManagerCompat = WallpaperManagerCompat.getInstance(context)
    private val mExtractionType = ColorExtractionAlgorithm()
    private var mMainColor = 0
    private var mSecondaryColor = 0
    private var mIsDark = false
    private var mSupportsDarkText = false

    private var mTempListeners: Array<OnChangeListener>? = null

    init {
        mWallpaperManager.addOnColorsChangedListener(this)
        update(mWallpaperManager.getWallpaperColors(FLAG_SYSTEM))
    }

    fun getMainColor(): Int = mMainColor

    fun getSecondaryColor(): Int = mSecondaryColor

    fun isDark(): Boolean = mIsDark

    fun supportsDarkText(): Boolean = mSupportsDarkText

    fun isMainColorDark(): Boolean = mMainColor == MAIN_COLOR_DARK

    override fun onColorsChanged(colors: WallpaperColorsCompat?, which: Int) {
        if ((which and FLAG_SYSTEM) != 0) {
            update(colors)
            notifyChange()
        }
    }

    private fun update(wallpaperColors: WallpaperColorsCompat?) {
        val colors = mExtractionType.extractInto(wallpaperColors)
        if (colors != null) {
            mMainColor = colors.first
            mSecondaryColor = colors.second
        } else {
            mMainColor = FALLBACK_COLOR
            mSecondaryColor = FALLBACK_COLOR
        }
        mSupportsDarkText = wallpaperColors != null &&
                (wallpaperColors.colorHints and WallpaperColorsCompat.HINT_SUPPORTS_DARK_TEXT) > 0
        mIsDark = wallpaperColors != null &&
                (wallpaperColors.colorHints and WallpaperColorsCompat.HINT_SUPPORTS_DARK_THEME) > 0
    }

    fun addOnChangeListener(listener: OnChangeListener) {
        mListeners.add(listener)
    }

    fun removeOnChangeListener(listener: OnChangeListener) {
        mListeners.remove(listener)
    }

    private fun notifyChange() {
        // Create a new array to avoid concurrent modification when the activity destroys itself.
        val listeners = mListeners.toTypedArray()
        mTempListeners = listeners
        for (listener in listeners) {
            listener.onExtractedColorsChanged(this)
        }
    }

    fun interface OnChangeListener {
        fun onExtractedColorsChanged(wallpaperColorInfo: WallpaperColorInfo)
    }

    companion object {
        private const val MAIN_COLOR_LIGHT = 0xffdadce0.toInt()
        private const val MAIN_COLOR_DARK = 0xff202124.toInt()
        private const val MAIN_COLOR_REGULAR = 0xff000000.toInt()

        private const val FALLBACK_COLOR = Color.WHITE

        private val sInstanceLock = Any()
        private var sInstance: WallpaperColorInfo? = null

        @JvmStatic
        fun getInstance(context: Context): WallpaperColorInfo {
            synchronized(sInstanceLock) {
                return sInstance ?: WallpaperColorInfo(context.applicationContext)
                    .also { sInstance = it }
            }
        }
    }
}
