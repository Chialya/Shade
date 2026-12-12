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

package com.android.launcher3

import android.content.Context
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.android.launcher3.compat.AccessibilityManagerCompat
import com.android.launcher3.views.RecyclerViewFastScroller

/**
 * A base [RecyclerView], which does the following:
 *
 *  *  NOT intercept a touch unless the scrolling velocity is below a predefined threshold.
 *  *  Enable fast scroller.
 */
abstract class BaseRecyclerView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null, defStyleAttr: Int = 0
) : RecyclerView(context, attrs, defStyleAttr) {

    private var mScrollbarRef: RecyclerViewFastScroller? = null

    protected val mScrollbar: RecyclerViewFastScroller
        get() = mScrollbarRef!!

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        bindFastScrollbar()
    }

    fun bindFastScrollbar() {
        val parent = parent.parent as ViewGroup
        val scrollbar: RecyclerViewFastScroller = parent.findViewById(R.id.fast_scroller)
        mScrollbarRef = scrollbar
        scrollbar.setRecyclerView(this, parent.findViewById(R.id.fast_scroller_popup))
        onUpdateScrollbar(0)
    }

    val scrollbar: RecyclerViewFastScroller
        get() = mScrollbar

    val scrollbarOrNull: RecyclerViewFastScroller?
        get() = mScrollbarRef

    open fun getScrollBarTop(): Int {
        return paddingTop
    }

    /**
     * Returns the height of the fast scroll bar
     */
    fun getScrollbarTrackHeight(): Int {
        return mScrollbar.height - getScrollBarTop() - paddingBottom
    }

    /**
     * Returns the available scroll height:
     * AvailableScrollHeight = Total height of the all items - last page height
     */
    protected abstract fun getAvailableScrollHeight(): Int

    /**
     * Returns the available scroll bar height:
     * AvailableScrollBarHeight = Total height of the visible view - thumb height
     */
    protected open fun getAvailableScrollBarHeight(): Int {
        return getScrollbarTrackHeight() - mScrollbar.thumbHeight
    }

    /**
     * Updates the scrollbar thumb offset to match the visible scroll of the recycler view.  It does
     * this by mapping the available scroll area of the recycler view to the available space for the
     * scroll bar.
     *
     * @param scrollY the current scroll y
     */
    protected open fun synchronizeScrollBarThumbOffsetToViewScroll(
        scrollY: Int, availableScrollHeight: Int
    ) {
        // Only show the scrollbar if there is height to be scrolled
        if (availableScrollHeight <= 0) {
            mScrollbar.thumbOffsetY = -1
            return
        }

        // Calculate the current scroll position, the scrollY of the recycler view accounts for the
        // view padding, while the scrollBarY is drawn right up to the background padding (ignoring
        // padding)
        val scrollBarY =
            (scrollY.toFloat() / availableScrollHeight * getAvailableScrollBarHeight()).toInt()

        // Calculate the position and size of the scroll bar
        mScrollbar.thumbOffsetY = scrollBarY
    }

    /**
     * Returns whether the view itself will handle the touch event or not.
     * @param ev MotionEvent in {@param eventSource}
     */
    open fun shouldContainerScroll(ev: MotionEvent, eventSource: View): Boolean {
        val point = FloatArray(2)
        point[0] = ev.x
        point[1] = ev.y
        Utilities.mapCoordInSelfToDescendant(mScrollbar, eventSource, point)
        // IF the MotionEvent is inside the thumb, container should not be pulled down.
        if (mScrollbar.shouldBlockIntercept(point[0].toInt(), point[1].toInt())) {
            return false
        }

        // IF scroller is at the very top OR there is no scroll bar because there is probably not
        // enough items to scroll, THEN it's okay for the container to be pulled down.
        return getCurrentScrollY() == 0
    }

    /**
     * @return whether fast scrolling is supported in the current state.
     */
    open fun supportsFastScrolling(): Boolean {
        return true
    }

    /**
     * Maps the touch (from 0..1) to the adapter position that should be visible.
     *
     * Override in each subclass of this base class.
     *
     * @return the scroll top of this recycler view.
     */
    abstract fun getCurrentScrollY(): Int

    /**
     * Maps the touch (from 0..1) to the adapter position that should be visible.
     *
     * Override in each subclass of this base class.
     */
    abstract fun scrollToPositionAtProgress(touchFraction: Float): String?

    /**
     * Updates the bounds for the scrollbar.
     *
     * Override in each subclass of this base class.
     */
    abstract fun onUpdateScrollbar(dy: Int)

    /**
     * Override in each subclass of this base class.
     */
    open fun onFastScrollCompleted() {}

    override fun onScrollStateChanged(state: Int) {
        super.onScrollStateChanged(state)

        if (state == SCROLL_STATE_IDLE) {
            AccessibilityManagerCompat.sendScrollFinishedEventToTest(context)
        }
    }
}
