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

import android.content.Context

abstract class WallpaperManagerCompat {

    abstract fun getWallpaperColors(which: Int): WallpaperColorsCompat?

    abstract fun addOnColorsChangedListener(listener: OnColorsChangedListenerCompat)

    /**
     * Interface definition for a callback to be invoked when colors change on a wallpaper.
     */
    fun interface OnColorsChangedListenerCompat {
        fun onColorsChanged(colors: WallpaperColorsCompat?, which: Int)
    }

    companion object {
        private val sInstanceLock = Any()
        private var sInstance: WallpaperManagerCompat? = null

        @JvmStatic
        fun getInstance(context: Context): WallpaperManagerCompat {
            synchronized(sInstanceLock) {
                return sInstance ?: try {
                    WallpaperManagerCompatVOMR1(context.applicationContext)
                } catch (e: Throwable) {
                    throw IllegalStateException(
                        "Wallpaper color APIs are unavailable on the supported Android version", e)
                }.also { sInstance = it }
            }
        }
    }
}
