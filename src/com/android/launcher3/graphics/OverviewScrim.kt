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

import android.graphics.Rect
import android.view.View
import android.view.View.VISIBLE
import android.view.ViewGroup
import com.android.launcher3.LauncherState.Companion.HOTSEAT_ICONS
import com.android.launcher3.LauncherState.Companion.OVERVIEW

/**
 * View scrim which draws behind overview (recent apps).
 */
open class OverviewScrim(view: View) : Scrim(view) {

    private var mStableScrimmedView: View? = mLauncher.getOverviewPanel<View?>()
    // Might be higher up if mStableScrimmedView is invisible.
    private var mCurrentScrimmedView: View? = mStableScrimmedView

    init {
        onExtractedColorsChanged(mWallpaperColorInfo)
    }

    fun onInsetsChanged(insets: Rect) {
        mStableScrimmedView = if ((OVERVIEW.getVisibleElements(mLauncher) and HOTSEAT_ICONS) != 0)
            mLauncher.hotseat as View?
        else
            mLauncher.getOverviewPanel<View?>()
    }

    fun updateCurrentScrimmedView(root: ViewGroup) {
        // Find the lowest view that is at or above the view we want to show the scrim behind.
        mCurrentScrimmedView = mStableScrimmedView
        var currentIndex = root.indexOfChild(mCurrentScrimmedView)
        val childCount = root.childCount
        while (mCurrentScrimmedView!!.visibility != VISIBLE && currentIndex < childCount) {
            currentIndex++
            mCurrentScrimmedView = root.getChildAt(currentIndex)
        }
    }

    /**
     * @return The view to draw the scrim behind.
     */
    val scrimmedView: View?
        get() = mCurrentScrimmedView
}
