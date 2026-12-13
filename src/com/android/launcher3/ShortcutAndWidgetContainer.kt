/*
 * Copyright (C) 2008 The Android Open Source Project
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

import android.app.WallpaperManager
import android.content.Context
import android.graphics.Rect
import android.view.MotionEvent
import android.view.MotionEvent.ACTION_DOWN
import android.view.View
import android.view.ViewGroup
import com.android.launcher3.CellLayout.ContainerType
import com.android.launcher3.views.ActivityContext
import com.android.launcher3.widget.LauncherAppWidgetHostView

open class ShortcutAndWidgetContainer(context: Context, @ContainerType containerType: Int) :
    ViewGroup(context) {

    // These are temporary variables to prevent having to allocate a new object just to
    // return an (x, y) value from helper functions. Do NOT use them to maintain other state.
    private val mTmpCellXY = IntArray(2)

    @ContainerType
    private val mContainerType: Int = containerType
    private val mWallpaperManager: WallpaperManager = WallpaperManager.getInstance(context)

    private var mCellWidth = 0
    private var mCellHeight = 0

    private var mCountX = 0

    private val mActivity: ActivityContext = ActivityContext.lookupContext(context)
    private var mInvertIfRtl = false

    fun setCellDimensions(cellWidth: Int, cellHeight: Int, countX: Int, countY: Int) {
        mCellWidth = cellWidth
        mCellHeight = cellHeight
        mCountX = countX
    }

    fun getChildAt(x: Int, y: Int): View? {
        val count = childCount
        for (i in 0 until count) {
            val child = getChildAt(i)
            val lp = child.layoutParams as CellLayout.LayoutParams

            if ((lp.cellX <= x) && (x < lp.cellX + lp.cellHSpan) &&
                (lp.cellY <= y) && (y < lp.cellY + lp.cellVSpan)
            ) {
                return child
            }
        }
        return null
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val count = childCount

        val widthSpecSize = MeasureSpec.getSize(widthMeasureSpec)
        val heightSpecSize = MeasureSpec.getSize(heightMeasureSpec)
        setMeasuredDimension(widthSpecSize, heightSpecSize)

        for (i in 0 until count) {
            val child = getChildAt(i)
            if (child.visibility != GONE) {
                measureChild(child)
            }
        }
    }

    fun setupLp(child: View) {
        val lp = child.layoutParams as CellLayout.LayoutParams
        if (child is LauncherAppWidgetHostView) {
            val profile = mActivity.wallpaperDeviceProfile
            lp.setup(
                mCellWidth, mCellHeight, invertLayoutHorizontally(), mCountX,
                profile.appWidgetScale.x, profile.appWidgetScale.y
            )
        } else {
            lp.setup(mCellWidth, mCellHeight, invertLayoutHorizontally(), mCountX)
        }
    }

    // Set whether or not to invert the layout horizontally if the layout is in RTL mode.
    fun setInvertIfRtl(invert: Boolean) {
        mInvertIfRtl = invert
    }

    val cellContentHeight: Int
        get() = Math.min(
            measuredHeight,
            mActivity.wallpaperDeviceProfile.getCellHeight(mContainerType)
        )

    fun measureChild(child: View) {
        val lp = child.layoutParams as CellLayout.LayoutParams
        val profile = mActivity.wallpaperDeviceProfile

        if (child is LauncherAppWidgetHostView) {
            lp.setup(
                mCellWidth, mCellHeight, invertLayoutHorizontally(), mCountX,
                profile.appWidgetScale.x, profile.appWidgetScale.y
            )
            // Widgets have their own padding
        } else {
            lp.setup(mCellWidth, mCellHeight, invertLayoutHorizontally(), mCountX)
            // Center the icon/folder
            val cHeight = cellContentHeight
            val cellPaddingY = Math.max(0f, ((lp.height - cHeight) / 2f)).toInt()
            val cellPaddingX = if (mContainerType == CellLayout.WORKSPACE)
                profile.workspaceCellPaddingXPx
            else
                (profile.edgeMarginPx / 2f).toInt()
            child.setPadding(cellPaddingX, cellPaddingY, cellPaddingX, 0)
        }
        val childWidthMeasureSpec = MeasureSpec.makeMeasureSpec(lp.width, MeasureSpec.EXACTLY)
        val childheightMeasureSpec = MeasureSpec.makeMeasureSpec(lp.height, MeasureSpec.EXACTLY)
        child.measure(childWidthMeasureSpec, childheightMeasureSpec)
    }

    fun invertLayoutHorizontally(): Boolean {
        return mInvertIfRtl && Utilities.isRtl(resources)
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val count = childCount
        for (i in 0 until count) {
            val child = getChildAt(i)
            if (child.visibility != GONE) {
                val lp = child.layoutParams as CellLayout.LayoutParams

                if (child is LauncherAppWidgetHostView) {
                    // Scale and center the widget to fit within its cells.
                    val profile = mActivity.deviceProfile
                    val scaleX = profile.appWidgetScale.x
                    val scaleY = profile.appWidgetScale.y

                    child.scaleToFit = Math.min(scaleX, scaleY)
                    child.setTranslationForCentering(
                        -(lp.width - (lp.width * scaleX)) / 2.0f,
                        -(lp.height - (lp.height * scaleY)) / 2.0f
                    )
                }

                val childLeft = lp.x
                val childTop = lp.y
                child.layout(childLeft, childTop, childLeft + lp.width, childTop + lp.height)

                if (lp.dropped) {
                    lp.dropped = false

                    val cellXY = mTmpCellXY
                    getLocationOnScreen(cellXY)
                    mWallpaperManager.sendWallpaperCommand(
                        windowToken,
                        WallpaperManager.COMMAND_DROP,
                        cellXY[0] + childLeft + lp.width / 2,
                        cellXY[1] + childTop + lp.height / 2, 0, null
                    )
                }
            }
        }
    }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        if (ev.action == ACTION_DOWN && alpha == 0f) {
            // Dont let children handle touch, if we are not visible.
            return true
        }
        return super.onInterceptTouchEvent(ev)
    }

    override fun shouldDelayChildPressedState(): Boolean {
        return false
    }

    override fun requestChildFocus(child: View?, focused: View?) {
        super.requestChildFocus(child, focused)
        if (child != null) {
            val r = Rect()
            child.getDrawingRect(r)
            requestRectangleOnScreen(r)
        }
    }

    override fun cancelLongPress() {
        super.cancelLongPress()

        // Cancel long press for all children
        val count = childCount
        for (i in 0 until count) {
            val child = getChildAt(i)
            child.cancelLongPress()
        }
    }

    companion object {
        const val TAG = "ShortcutAndWidgetContainer"
    }
}
