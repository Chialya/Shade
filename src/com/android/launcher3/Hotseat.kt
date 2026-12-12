/*
 * Copyright (C) 2011 The Android Open Source Project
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

import android.content.Context
import android.graphics.Rect
import android.util.AttributeSet
import android.view.Gravity
import android.view.MotionEvent
import android.view.ViewDebug
import android.view.ViewGroup
import android.widget.FrameLayout
import com.android.launcher3.graphics.RotationMode
import com.android.launcher3.views.Transposable

open class Hotseat @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null, defStyle: Int = 0
) : CellLayout(context, attrs, defStyle), Insettable, Transposable {

    @ViewDebug.ExportedProperty(category = "launcher")
    private var mHasVerticalHotseat = false

    /* Get the orientation specific coordinates given an invariant order in the hotseat. */
    fun getCellXFromOrder(rank: Int): Int {
        return if (mHasVerticalHotseat) 0 else rank
    }

    fun getCellYFromOrder(rank: Int): Int {
        return if (mHasVerticalHotseat) countY - (rank + 1) else 0
    }

    fun resetLayout(hasVerticalHotseat: Boolean) {
        removeAllViewsInLayout()
        mHasVerticalHotseat = hasVerticalHotseat
        val idp = mActivity.deviceProfile.inv
        if (hasVerticalHotseat) {
            setGridSize(1, idp.numHotseatIcons)
        } else {
            setGridSize(idp.numHotseatIcons, 1)
        }
    }

    override fun setInsets(insets: Rect) {
        val lp = layoutParams as FrameLayout.LayoutParams
        val grid = mActivity.wallpaperDeviceProfile
        val gridInsets = grid.insets

        if (grid.isVerticalBarLayout) {
            lp.height = ViewGroup.LayoutParams.MATCH_PARENT
            if (grid.isSeascape) {
                lp.gravity = Gravity.LEFT
                lp.width = grid.hotseatBarSizePx + gridInsets.left
            } else {
                lp.gravity = Gravity.RIGHT
                lp.width = grid.hotseatBarSizePx + gridInsets.right
            }
        } else {
            lp.gravity = Gravity.BOTTOM
            lp.width = ViewGroup.LayoutParams.MATCH_PARENT
            lp.height = grid.hotseatBarSizePx + gridInsets.bottom
        }
        val padding = grid.hotseatLayoutPadding
        setPadding(padding.left, padding.top, padding.right, padding.bottom)

        layoutParams = lp
        InsettableFrameLayout.dispatchInsets(this, gridInsets)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        return event.y > cellHeight
    }

    override val rotationMode: RotationMode
        get() = Launcher.getLauncher(context).rotationMode
}
