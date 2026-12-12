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
package com.android.launcher3.allapps

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Canvas
import android.graphics.Paint
import android.util.AttributeSet
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import com.android.launcher3.Launcher
import com.android.launcher3.R
import com.android.launcher3.Utilities
import com.android.launcher3.pageindicators.PageIndicator
import com.android.launcher3.util.Themes

/**
 * Supports two indicator colors, dedicated for personal and work tabs.
 */
class PersonalWorkSlidingTabStrip(context: Context, attrs: AttributeSet?) :
    LinearLayout(context, attrs), PageIndicator {

    private val mSelectedIndicatorPaint: Paint
    private val mDividerPaint: Paint
    private val mSharedPreferences: SharedPreferences

    private val mSelectedIndicatorHeight: Int
    private var mIndicatorLeft = -1
    private var mIndicatorRight = -1
    private var mScrollOffset = 0f
    private var mSelectedPosition = 0

    private var mContainerView: AllAppsContainerView? = null
    private var mLastActivePage = 0
    private val mIsRtl: Boolean

    init {
        orientation = HORIZONTAL
        setWillNotDraw(false)

        mSelectedIndicatorHeight =
            resources.getDimensionPixelSize(R.dimen.all_apps_tabs_indicator_height)

        mSelectedIndicatorPaint = Paint()
        mSelectedIndicatorPaint.color = Themes.getAttrColor(context, android.R.attr.colorAccent)

        mDividerPaint = Paint()
        mDividerPaint.color = Themes.getAttrColor(context, android.R.attr.colorControlHighlight)
        mDividerPaint.strokeWidth =
            resources.getDimensionPixelSize(R.dimen.all_apps_divider_height).toFloat()

        mSharedPreferences = Launcher.getLauncher(getContext()).sharedPrefs
        mIsRtl = Utilities.isRtl(resources)
    }

    fun resetIndicatorPosition() {
        updateIndicatorPosition(0f)
    }

    private fun updateIndicatorPosition(scrollOffset: Float) {
        mScrollOffset = scrollOffset
        updateIndicatorPosition()
    }

    private fun updateTabTextColor(pos: Int) {
        mSelectedPosition = pos
        for (i in 0 until childCount) {
            val tab = getChildAt(i) as Button
            tab.isSelected = i == pos
        }
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        super.onLayout(changed, l, t, r, b)
        updateTabTextColor(mSelectedPosition)
        updateIndicatorPosition(mScrollOffset)
    }

    private fun updateIndicatorPosition() {
        var left = -1
        var right = -1
        val leftTab = leftTab
        if (leftTab != null) {
            left = (leftTab.left + leftTab.width * mScrollOffset).toInt()
            right = left + leftTab.width
        }
        setIndicatorPosition(left, right)
    }

    private val leftTab: View?
        get() = if (mIsRtl) getChildAt(1) else getChildAt(0)

    private fun setIndicatorPosition(left: Int, right: Int) {
        if (left != mIndicatorLeft || right != mIndicatorRight) {
            mIndicatorLeft = left
            mIndicatorRight = right
            invalidate()
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        val y = height - mDividerPaint.strokeWidth
        canvas.drawLine(paddingLeft.toFloat(), y, (width - paddingRight).toFloat(), y,
            mDividerPaint)
        canvas.drawRect(mIndicatorLeft.toFloat(), (height - mSelectedIndicatorHeight).toFloat(),
            mIndicatorRight.toFloat(), height.toFloat(), mSelectedIndicatorPaint)
    }

    fun highlightWorkTabIfNecessary() {
        if (mSharedPreferences.getBoolean(KEY_SHOWED_PEEK_WORK_TAB, false)) {
            return
        }
        if (mLastActivePage != POSITION_PERSONAL) {
            return
        }
        highlightWorkTab()
        mSharedPreferences.edit().putBoolean(KEY_SHOWED_PEEK_WORK_TAB, true).apply()
    }

    private fun highlightWorkTab() {
        val v = getChildAt(POSITION_WORK)
        v.post {
            v.isPressed = true
            v.isPressed = false
        }
    }

    override fun setScroll(currentScroll: Int, totalScroll: Int) {
        val scrollOffset = currentScroll.toFloat() / totalScroll
        updateIndicatorPosition(scrollOffset)
    }

    override fun setActiveMarker(activePage: Int) {
        updateTabTextColor(activePage)
        if (mContainerView != null && mLastActivePage != activePage) {
            mContainerView!!.onTabChanged(activePage)
        }
        mLastActivePage = activePage
    }

    fun setContainerView(containerView: AllAppsContainerView?) {
        mContainerView = containerView
    }

    override fun setMarkersCount(numMarkers: Int) {}

    override fun hasOverlappingRendering(): Boolean = false

    companion object {
        private const val POSITION_PERSONAL = 0
        private const val POSITION_WORK = 1

        const val KEY_SHOWED_PEEK_WORK_TAB = "showed_peek_work_tab"
    }
}
