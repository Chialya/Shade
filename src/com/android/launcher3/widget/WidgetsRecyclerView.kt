/*
 * Copyright (C) 2015 The Android Open Source Project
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

package com.android.launcher3.widget

import android.content.Context
import android.graphics.Point
import android.util.AttributeSet
import android.view.MotionEvent
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.recyclerview.widget.RecyclerView.OnItemTouchListener
import com.android.launcher3.BaseRecyclerView
import com.android.launcher3.R

/**
 * The widgets recycler view.
 */
class WidgetsRecyclerView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null, defStyleAttr: Int = 0
) : BaseRecyclerView(context, attrs, defStyleAttr), OnItemTouchListener {

    private lateinit var mAdapter: WidgetsListAdapter

    private val mScrollbarTop: Int =
        resources.getDimensionPixelSize(R.dimen.dynamic_grid_edge_margin)

    private val mFastScrollerOffset = Point()
    private var mTouchDownOnScroller = false

    init {
        addOnItemTouchListener(this)
    }

    override fun onFinishInflate() {
        super.onFinishInflate()
        // create a layout manager with Launcher's context so that scroll position
        // can be preserved during screen rotation.
        layoutManager = LinearLayoutManager(context)
    }

    override fun setAdapter(adapter: Adapter<*>?) {
        super.setAdapter(adapter)
        mAdapter = adapter as WidgetsListAdapter
    }

    /**
     * Maps the touch (from 0..1) to the adapter position that should be visible.
     */
    override fun scrollToPositionAtProgress(touchFraction: Float): String? {
        // Skip early if widgets are not bound.
        if (isModelNotReady()) {
            return ""
        }

        // Stop the scroller if it is scrolling
        stopScroll()

        val rowCount = mAdapter.itemCount
        val pos = rowCount * touchFraction
        val availableScrollHeight = getAvailableScrollHeight()
        val layoutManager = layoutManager as LinearLayoutManager
        layoutManager.scrollToPositionWithOffset(0, (-(availableScrollHeight * touchFraction)).toInt())

        val posInt = (if (touchFraction == 1f) pos - 1 else pos).toInt()
        return mAdapter.getSectionName(posInt)
    }

    /**
     * Updates the bounds for the scrollbar.
     */
    override fun onUpdateScrollbar(dy: Int) {
        // Skip early if widgets are not bound.
        if (isModelNotReady()) {
            return
        }

        // Skip early if, there no child laid out in the container.
        val scrollY = getCurrentScrollY()
        if (scrollY < 0) {
            mScrollbar.thumbOffsetY = -1
            return
        }

        synchronizeScrollBarThumbOffsetToViewScroll(scrollY, getAvailableScrollHeight())
    }

    override fun getCurrentScrollY(): Int {
        // Skip early if widgets are not bound.
        if (isModelNotReady() || childCount == 0) {
            return -1
        }

        val child = getChildAt(0)
        val rowIndex = getChildAdapterPosition(child)
        val y = child.measuredHeight * rowIndex
        val offset = layoutManager!!.getDecoratedTop(child)

        return paddingTop + y - offset
    }

    /**
     * Returns the available scroll height:
     *   AvailableScrollHeight = Total height of the all items - last page height
     */
    override fun getAvailableScrollHeight(): Int {
        val child = getChildAt(0)
        return child.measuredHeight * mAdapter.itemCount - getScrollbarTrackHeight() -
            mScrollbarTop
    }

    private fun isModelNotReady(): Boolean = mAdapter.itemCount == 0

    override fun getScrollBarTop(): Int = mScrollbarTop

    override fun onInterceptTouchEvent(rv: RecyclerView, e: MotionEvent): Boolean {
        if (e.action == MotionEvent.ACTION_DOWN) {
            mTouchDownOnScroller = mScrollbar.isHitInParent(e.x, e.y, mFastScrollerOffset)
        }
        if (mTouchDownOnScroller) {
            return mScrollbar.handleTouchEvent(e, mFastScrollerOffset)
        }
        return false
    }

    override fun onTouchEvent(rv: RecyclerView, e: MotionEvent) {
        if (mTouchDownOnScroller) {
            mScrollbar.handleTouchEvent(e, mFastScrollerOffset)
        }
    }

    override fun onRequestDisallowInterceptTouchEvent(disallowIntercept: Boolean) {}
}
