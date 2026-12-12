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
package com.android.launcher3.allapps

import android.content.Context
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import android.util.AttributeSet
import android.util.SparseIntArray
import android.view.MotionEvent
import android.view.View.MeasureSpec.UNSPECIFIED
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.android.launcher3.BaseRecyclerView
import com.android.launcher3.Launcher
import com.android.launcher3.LauncherAppState
import com.android.launcher3.R
import com.android.launcher3.allapps.AllAppsGridAdapter.AppsGridLayoutManager
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

/**
 * A RecyclerView with custom fast scroll support for the all apps view.
 */
class AllAppsRecyclerView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
    @Suppress("UNUSED_PARAMETER") defStyleRes: Int = 0
) : BaseRecyclerView(context, attrs, defStyleAttr) {

    private var mApps: AlphabeticalAppsList? = null
    // Last section position jumped to while fast scrolling, to avoid re-scrolling.
    private var mFastScrollPosition = NO_POSITION
    private val mNumAppsPerRow: Int = LauncherAppState.getIDP(context).numColumns

    // The specific view heights that we use to calculate scroll
    private val mViewHeights = SparseIntArray()
    private val mCachedScrollPositions = SparseIntArray()

    // The empty-search result background
    private var mEmptySearchBackground: AllAppsBackgroundDrawable? = null
    private val mEmptySearchBackgroundTopOffset: Int = resources.getDimensionPixelSize(
        R.dimen.all_apps_empty_search_bg_top_offset)

    /**
     * Sets the list of apps in this view, used to determine the fastscroll position.
     */
    fun setApps(apps: AlphabeticalAppsList?, @Suppress("UNUSED_PARAMETER") usingTabs: Boolean) {
        mApps = apps
    }

    val apps: AlphabeticalAppsList?
        get() = mApps

    private fun updatePoolSize() {
        val grid = Launcher.getLauncher(context).deviceProfile
        val pool = recycledViewPool
        val approxRows = ceil((grid.availableHeightPx / grid.allAppsIconSizePx).toDouble()).toInt()
        pool.setMaxRecycledViews(AllAppsGridAdapter.VIEW_TYPE_EMPTY_SEARCH, 1)
        pool.setMaxRecycledViews(AllAppsGridAdapter.VIEW_TYPE_ALL_APPS_DIVIDER, 1)
        pool.setMaxRecycledViews(AllAppsGridAdapter.VIEW_TYPE_SEARCH_MARKET, 1)
        pool.setMaxRecycledViews(AllAppsGridAdapter.VIEW_TYPE_ICON, approxRows * mNumAppsPerRow)

        mViewHeights.clear()
        mViewHeights.put(AllAppsGridAdapter.VIEW_TYPE_ICON, grid.allAppsCellHeightPx)
    }

    /**
     * Scrolls this recycler view to the top.
     */
    fun scrollToTop() {
        // Ensure we reattach the scrollbar if it was previously detached while fast-scrolling
        mScrollbar?.reattachThumbToScroll()
        val layoutManager = layoutManager
        if (layoutManager is AppsGridLayoutManager) {
            if (layoutManager.findFirstCompletelyVisibleItemPosition() == 0) {
                // We are at the top, so don't scrollToPosition (would cause unnecessary relayout).
                return
            }
        }
        scrollToPosition(0)
    }

    override fun onDraw(c: Canvas) {
        // Draw the background
        val background = mEmptySearchBackground
        if (background != null && background.alpha > 0) {
            background.draw(c)
        }

        super.onDraw(c)
    }

    override fun verifyDrawable(who: Drawable): Boolean {
        return who === mEmptySearchBackground || super.verifyDrawable(who)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        updateEmptySearchBackgroundBounds()
        updatePoolSize()
    }

    fun onSearchResultsChanged() {
        // Always scroll the view to the top so the user can see the changed results
        scrollToTop()

        if (mApps!!.hasNoFilteredResults()) {
            if (mEmptySearchBackground == null) {
                val background = AllAppsBackgroundDrawable(context)
                mEmptySearchBackground = background
                background.alpha = 0
                background.callback = this
                updateEmptySearchBackgroundBounds()
            }
            mEmptySearchBackground!!.animateBgAlpha(1f, 150)
        } else {
            // For the time being, we just immediately hide the background to ensure that it does
            // not overlap with the results
            mEmptySearchBackground?.setBgAlpha(0f)
        }
    }

    override fun onInterceptTouchEvent(e: MotionEvent): Boolean {
        val result = super.onInterceptTouchEvent(e)
        val background = mEmptySearchBackground
        if (!result && e.action == MotionEvent.ACTION_DOWN
            && background != null && background.alpha > 0) {
            background.setHotspot(e.x, e.y)
        }
        return result
    }

    /**
     * Maps the touch (from 0..1) to the adapter position that should be visible.
     */
    override fun scrollToPositionAtProgress(touchFraction: Float): String? {
        val apps = mApps!!
        val rowCount = apps.numAppRows
        if (rowCount == 0) {
            return ""
        }

        // Stop the scroller if it is scrolling
        stopScroll()

        // Find the fastscroll section that maps to this touch fraction
        val fastScrollSections = apps.fastScrollerSections
        var lastInfo = fastScrollSections[0]
        for (i in 1 until fastScrollSections.size) {
            val info = fastScrollSections[i]
            if (info.touchFraction > touchFraction) {
                break
            }
            lastInfo = info
        }

        // Jump straight to the section (like current AOSP); the first section shows the top.
        val position = if (lastInfo === fastScrollSections[0])
            0 else lastInfo.fastScrollToItem!!.position
        if (position != mFastScrollPosition) {
            mFastScrollPosition = position
            (layoutManager as LinearLayoutManager).scrollToPositionWithOffset(position, 0)
        }
        return lastInfo.sectionName
    }

    override fun onFastScrollCompleted() {
        super.onFastScrollCompleted()
        mFastScrollPosition = NO_POSITION
    }

    override fun setAdapter(adapter: Adapter<*>?) {
        super.setAdapter(adapter)
        adapter!!.registerAdapterDataObserver(object : AdapterDataObserver() {
            override fun onChanged() {
                mCachedScrollPositions.clear()
            }
        })
    }

    override fun getBottomFadingEdgeStrength(): Float {
        // No bottom fading edge.
        return 0f
    }

    override fun isPaddingOffsetRequired(): Boolean = true

    override fun getTopPaddingOffset(): Int = -paddingTop

    /**
     * Updates the bounds for the scrollbar.
     */
    override fun onUpdateScrollbar(dy: Int) {
        val apps = mApps ?: return
        val items = apps.adapterItems

        // Skip early if there are no items or we haven't been measured
        if (items.isEmpty() || mNumAppsPerRow == 0) {
            mScrollbar.setThumbOffsetY(-1)
            return
        }

        // Skip early if, there no child laid out in the container.
        val scrollY = getCurrentScrollY()
        if (scrollY < 0) {
            mScrollbar.setThumbOffsetY(-1)
            return
        }

        // Only show the scrollbar if there is height to be scrolled
        val availableScrollBarHeight = getAvailableScrollBarHeight()
        val availableScrollHeight = getAvailableScrollHeight()
        if (availableScrollHeight <= 0) {
            mScrollbar.setThumbOffsetY(-1)
            return
        }

        if (mScrollbar.isThumbDetached) {
            if (!mScrollbar.isDraggingThumb) {
                // Calculate the current scroll position, the scrollY of the recycler view accounts
                // for the view padding, while the scrollBarY is drawn right up to the background
                // padding (ignoring padding)
                val scrollBarY =
                    ((scrollY.toFloat() / availableScrollHeight) * availableScrollBarHeight).toInt()

                var thumbScrollY = mScrollbar.thumbOffsetY
                val diffScrollY = scrollBarY - thumbScrollY
                if (diffScrollY * dy > 0f) {
                    // User is scrolling in the same direction the thumb needs to catch up to the
                    // current scroll position.  We do this by mapping the difference in movement
                    // from the original scroll bar position to the difference in movement
                    // necessary in the detached thumb position to ensure that both speed towards
                    // the same position at either end of the list.
                    if (dy < 0) {
                        val offset = ((dy * thumbScrollY) / scrollBarY.toFloat()).toInt()
                        thumbScrollY += max(offset, diffScrollY)
                    } else {
                        val offset = ((dy * (availableScrollBarHeight - thumbScrollY)) /
                                (availableScrollBarHeight - scrollBarY).toFloat()).toInt()
                        thumbScrollY += min(offset, diffScrollY)
                    }
                    thumbScrollY = max(0, min(availableScrollBarHeight, thumbScrollY))
                    mScrollbar.setThumbOffsetY(thumbScrollY)
                    if (scrollBarY == thumbScrollY) {
                        mScrollbar.reattachThumbToScroll()
                    }
                } else {
                    // User is scrolling in an opposite direction to the direction that the thumb
                    // needs to catch up to the scroll position.  Do nothing except for updating
                    // the scroll bar x to match the thumb width.
                    mScrollbar.setThumbOffsetY(thumbScrollY)
                }
            }
        } else {
            synchronizeScrollBarThumbOffsetToViewScroll(scrollY, availableScrollHeight)
        }
    }

    override fun supportsFastScrolling(): Boolean {
        // Only allow fast scrolling when the user is not searching, since the results are not
        // grouped in a meaningful order
        return !mApps!!.hasFilter()
    }

    override fun getCurrentScrollY(): Int {
        // Return early if there are no items or we haven't been measured
        val items = mApps!!.adapterItems
        if (items.isEmpty() || mNumAppsPerRow == 0 || childCount == 0) {
            return -1
        }

        // Calculate the y and offset for the item
        val child = getChildAt(0)
        val position = getChildAdapterPosition(child)
        if (position == NO_POSITION) {
            return -1
        }
        return paddingTop +
                getCurrentScrollY(position, layoutManager!!.getDecoratedTop(child))
    }

    fun getCurrentScrollY(position: Int, offset: Int): Int {
        val items = mApps!!.adapterItems
        val posItem = if (position < items.size) items[position] else null
        var y = mCachedScrollPositions.get(position, -1)
        if (y < 0) {
            y = 0
            for (i in 0 until position) {
                val item = items[i]
                if (AllAppsGridAdapter.isIconViewType(item.viewType)) {
                    // Break once we reach the desired row
                    if (posItem != null && posItem.viewType == item.viewType &&
                        posItem.rowIndex == item.rowIndex) {
                        break
                    }
                    // Otherwise, only account for the first icon in the row since they are the
                    // same size within a row
                    if (item.rowAppIndex == 0) {
                        y += mViewHeights.get(item.viewType, 0)
                    }
                } else {
                    // Rest of the views span the full width
                    var elHeight = mViewHeights.get(item.viewType)
                    if (elHeight == 0) {
                        var holder = findViewHolderForAdapterPosition(i)
                        if (holder == null) {
                            @Suppress("UNCHECKED_CAST")
                            val adapter = adapter as Adapter<ViewHolder>
                            holder = adapter.createViewHolder(this, item.viewType)
                            adapter.onBindViewHolder(holder, i)
                            holder.itemView.measure(UNSPECIFIED, UNSPECIFIED)
                            elHeight = holder.itemView.measuredHeight

                            recycledViewPool.putRecycledView(holder)
                        } else {
                            elHeight = holder.itemView.measuredHeight
                        }
                    }
                    y += elHeight
                }
            }
            mCachedScrollPositions.put(position, y)
        }
        return y - offset
    }

    /**
     * Returns the available scroll height:
     *   AvailableScrollHeight = Total height of the all items - last page height
     */
    override fun getAvailableScrollHeight(): Int {
        return paddingTop + getCurrentScrollY(adapter!!.itemCount, 0) - height + paddingBottom
    }

    override fun getScrollBarTop(): Int {
        return resources.getDimensionPixelOffset(R.dimen.all_apps_header_top_padding)
    }

    /**
     * Updates the bounds of the empty search background.
     */
    private fun updateEmptySearchBackgroundBounds() {
        val background = mEmptySearchBackground ?: return

        // Center the empty search background on this new view bounds
        val x = (measuredWidth - background.intrinsicWidth) / 2
        val y = mEmptySearchBackgroundTopOffset
        background.setBounds(x, y,
            x + background.intrinsicWidth,
            y + background.intrinsicHeight)
    }

    override fun hasOverlappingRendering(): Boolean = false
}
