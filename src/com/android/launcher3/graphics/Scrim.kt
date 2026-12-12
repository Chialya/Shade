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

package com.android.launcher3.graphics

import android.graphics.Canvas
import android.util.Property
import android.view.View
import com.android.launcher3.Launcher
import com.android.launcher3.icons.GraphicsUtils.setColorAlphaBound
import com.android.launcher3.uioverrides.WallpaperColorInfo

/**
 * Contains general scrim properties such as wallpaper-extracted color that subclasses can use.
 */
open class Scrim(view: View) : View.OnAttachStateChangeListener,
    WallpaperColorInfo.OnChangeListener {

    @JvmField
    protected val mRoot: View = view
    @JvmField
    protected val mLauncher: Launcher = Launcher.getLauncher(view.context)
    @JvmField
    protected val mWallpaperColorInfo: WallpaperColorInfo = WallpaperColorInfo.getInstance(mLauncher)

    @JvmField
    protected var mScrimProgress = 0f
    @JvmField
    protected var mScrimColor = 0
    @JvmField
    protected var mScrimAlpha = 0

    init {
        view.addOnAttachStateChangeListener(this)
    }

    open fun draw(canvas: Canvas) {
        canvas.drawColor(setColorAlphaBound(mScrimColor, mScrimAlpha))
    }

    private fun setScrimProgress(progress: Float) {
        if (mScrimProgress != progress) {
            mScrimProgress = progress
            mScrimAlpha = Math.round(255 * mScrimProgress)
            invalidate()
        }
    }

    override fun onViewAttachedToWindow(view: View) {
        mWallpaperColorInfo.addOnChangeListener(this)
        onExtractedColorsChanged(mWallpaperColorInfo)
    }

    override fun onViewDetachedFromWindow(view: View) {
        mWallpaperColorInfo.removeOnChangeListener(this)
    }

    override fun onExtractedColorsChanged(wallpaperColorInfo: WallpaperColorInfo) {
        mScrimColor = wallpaperColorInfo.getMainColor()
        if (mScrimAlpha > 0) {
            invalidate()
        }
    }

    open fun invalidate() {
        mRoot.invalidate()
    }

    companion object {
        @JvmField
        var SCRIM_PROGRESS: Property<Scrim, Float> =
            object : Property<Scrim, Float>(java.lang.Float.TYPE, "scrimProgress") {
                override fun get(scrim: Scrim): Float = scrim.mScrimProgress

                override fun set(scrim: Scrim, value: Float) {
                    scrim.setScrimProgress(value)
                }
            }
    }
}
