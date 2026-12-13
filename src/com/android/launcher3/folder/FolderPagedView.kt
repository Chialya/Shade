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
package com.android.launcher3.folder

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.util.ArrayMap
import android.util.AttributeSet
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.ViewDebug
import com.android.launcher3.BaseActivity
import com.android.launcher3.BubbleTextView
import com.android.launcher3.CellLayout
import com.android.launcher3.ItemInfo
import com.android.launcher3.Launcher
import com.android.launcher3.LauncherAppState
import com.android.launcher3.PagedView
import com.android.launcher3.R
import com.android.launcher3.ShortcutAndWidgetContainer
import com.android.launcher3.Workspace.ItemOperator
import com.android.launcher3.WorkspaceItemInfo
import com.android.launcher3.anim.Interpolators
import com.android.launcher3.keyboard.ViewGroupFocusHelper
import com.android.launcher3.pageindicators.PageIndicatorDots
import com.android.launcher3.touch.ItemClickHandler
import com.android.launcher3.util.ViewCache
import java.util.function.ToIntFunction

open class FolderPagedView(context: Context, attrs: AttributeSet?) :
    PagedView<PageIndicatorDots>(context, attrs) {

    /** Whether the layout is right-to-left (set by [PagedView]). */
    val isRtl: Boolean
        get() = mIsRtl

    private val mFocusIndicatorHelper: ViewGroupFocusHelper

    @JvmField
    val mPendingAnimations = ArrayMap<View, Runnable>()

    private val mOrganizer: FolderGridOrganizer
    private val mViewCache: ViewCache

    var allocatedContentSize = 0
        private set
    @ViewDebug.ExportedProperty(category = "launcher")
    private var mGridCountX = 0
    @ViewDebug.ExportedProperty(category = "launcher")
    private var mGridCountY = 0

    private var mFolder: Folder? = null

    // If the views are attached to the folder or not. A folder should be bound when its
    // animating or is open.
    private var mViewsBound = false

    init {
        val profile = LauncherAppState.getIDP(context)
        mOrganizer = FolderGridOrganizer(profile)

        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES

        mFocusIndicatorHelper = ViewGroupFocusHelper(this)
        mViewCache = BaseActivity.fromContext<BaseActivity>(context).viewCache
    }

    fun setFolder(folder: Folder) {
        mFolder = folder
        mPageIndicator = folder.findViewById(R.id.folder_page_indicator)
        initParentViews(folder)
    }

    /**
     * Sets up the grid size such that {@param count} items can fit in the grid.
     */
    private fun setupContentDimensions(count: Int) {
        allocatedContentSize = count
        mOrganizer.setContentSize(count)
        mGridCountX = mOrganizer.countX
        mGridCountY = mOrganizer.countY

        // Update grid size
        for (i in pageCount - 1 downTo 0) {
            getPageAt(i)!!.setGridSize(mGridCountX, mGridCountY)
        }
    }

    override fun dispatchDraw(canvas: Canvas) {
        mFocusIndicatorHelper.draw(canvas)
        super.dispatchDraw(canvas)
    }

    /**
     * Binds items to the layout.
     */
    fun bindItems(items: List<WorkspaceItemInfo>) {
        if (mViewsBound) {
            unbindItems()
        }
        arrangeChildren(items.map { createNewView(it) })
        mViewsBound = true
    }

    /**
     * Removes all the icons from the folder
     */
    fun unbindItems() {
        for (i in childCount - 1 downTo 0) {
            val page = getChildAt(i) as CellLayout
            val container = page.shortcutsAndWidgets
            for (j in container.childCount - 1 downTo 0) {
                mViewCache.recycleView(R.layout.folder_application, container.getChildAt(j))
            }
            page.removeAllViews()
            mViewCache.recycleView(R.layout.folder_page, page)
        }
        removeAllViews()
        mViewsBound = false
    }

    /**
     * Returns true if the icons are bound to the folder
     */
    fun areViewsBound(): Boolean = mViewsBound

    /**
     * Creates and adds an icon corresponding to the provided rank
     * @return the created icon
     */
    fun createAndAddViewForRank(item: WorkspaceItemInfo, rank: Int): View? {
        val icon = createNewView(item)
        if (!mViewsBound) {
            return icon
        }
        val views = ArrayList<View?>(mFolder!!.iconsInReadingOrder)
        views.add(rank, icon)
        arrangeChildren(views)
        return icon
    }

    /**
     * Adds the {@param view} to the layout based on {@param rank} and updated the position
     * related attributes. It assumes that {@param item} is already attached to the view.
     */
    fun addViewForRank(view: View, item: WorkspaceItemInfo, rank: Int) {
        val pageNo = rank / mOrganizer.maxItemsPerPage

        val lp = view.layoutParams as CellLayout.LayoutParams
        lp.setXY(mOrganizer.getPosForRank(rank))
        getPageAt(pageNo)!!.addViewToCellLayout(view, -1, item.getViewId(), lp, true)
    }

    @SuppressLint("InflateParams")
    fun createNewView(item: WorkspaceItemInfo?): View? {
        if (item == null) {
            return null
        }
        val textView: BubbleTextView = mViewCache.getView(
            R.layout.folder_application, context, null
        )
        textView.applyFromWorkspaceItem(item)
        textView.setOnClickListener(ItemClickHandler.INSTANCE)
        textView.setOnLongClickListener(mFolder)
        textView.onFocusChangeListener = mFocusIndicatorHelper
        val lp = textView.layoutParams as CellLayout.LayoutParams?
        if (lp == null) {
            textView.layoutParams = CellLayout.LayoutParams(
                item.cellX, item.cellY, item.spanX, item.spanY
            )
        } else {
            lp.cellX = item.cellX
            lp.cellY = item.cellY
            lp.cellVSpan = 1
            lp.cellHSpan = 1
        }
        return textView
    }

    override fun getPageAt(index: Int): CellLayout? = getChildAt(index) as CellLayout?

    val currentCellLayout: CellLayout?
        get() = getPageAt(nextPage)

    private fun createAndAddNewPage(): CellLayout {
        val grid = Launcher.getLauncher(context).deviceProfile
        val page: CellLayout = mViewCache.getView(R.layout.folder_page, context, this)
        page.setCellDimensions(grid.folderCellWidthPx, grid.folderCellHeightPx)
        page.shortcutsAndWidgets.isMotionEventSplittingEnabled = false
        page.setInvertIfRtl(true)
        page.setGridSize(mGridCountX, mGridCountY)

        addView(page, -1, generateDefaultLayoutParams())
        return page
    }

    override fun getChildGap(): Int = paddingLeft + paddingRight

    fun setFixedSize(width: Int, height: Int) {
        val w = width - (paddingLeft + paddingRight)
        val h = height - (paddingTop + paddingBottom)
        for (i in childCount - 1 downTo 0) {
            (getChildAt(i) as CellLayout).setFixedSize(w, h)
        }
    }

    fun removeItem(v: View?) {
        for (i in childCount - 1 downTo 0) {
            getPageAt(i)!!.removeView(v)
        }
    }

    override fun onScrollChanged(l: Int, t: Int, oldl: Int, oldt: Int) {
        super.onScrollChanged(l, t, oldl, oldt)
        mPageIndicator?.setScroll(l, mMaxScrollX)
    }

    /**
     * Updates position and rank of all the children in the view.
     * It essentially removes all views from all the pages and then adds them again in appropriate
     * page.
     *
     * @param list the ordered list of children.
     */
    @SuppressLint("RtlHardcoded")
    fun arrangeChildren(list: List<View?>) {
        val itemCount = list.size
        val pages = ArrayList<CellLayout>()
        for (i in 0 until childCount) {
            val page = getChildAt(i) as CellLayout
            page.removeAllViews()
            pages.add(page)
        }
        mOrganizer.setFolderInfo(mFolder!!.info)
        setupContentDimensions(itemCount)

        val pageItr = pages.iterator()
        var curPage: CellLayout? = null

        var position = 0
        var rank = 0

        for (i in 0 until itemCount) {
            val v = if (list.size > i) list[i] else null
            if (curPage == null || position >= mOrganizer.maxItemsPerPage) {
                // Next page
                curPage = if (pageItr.hasNext()) {
                    pageItr.next()
                } else {
                    createAndAddNewPage()
                }
                position = 0
            }

            if (v != null) {
                val lp = v.layoutParams as CellLayout.LayoutParams
                val info = v.tag as ItemInfo
                lp.setXY(mOrganizer.getPosForRank(rank))
                curPage!!.addViewToCellLayout(v, -1, info.getViewId(), lp, true)

                if (mOrganizer.isItemInPreview(rank) && v is BubbleTextView) {
                    v.verifyHighRes()
                }
            }

            rank++
            position++
        }

        // Remove extra views.
        var removed = false
        while (pageItr.hasNext()) {
            removeView(pageItr.next())
            removed = true
        }
        if (removed) {
            setCurrentPage(0)
        }

        setEnableOverscroll(pageCount > 1)

        // Update footer
        mPageIndicator?.visibility = if (pageCount > 1) View.VISIBLE else View.GONE
        // Set the gravity as LEFT or RIGHT instead of START, as START depends on the actual text.
        mFolder!!.mFolderName.gravity = if (pageCount > 1)
            (if (mIsRtl) Gravity.RIGHT else Gravity.LEFT)
        else
            Gravity.CENTER_HORIZONTAL
    }

    val desiredWidth: Int
        get() = if (pageCount > 0)
            (getPageAt(0)!!.desiredWidth + paddingLeft + paddingRight)
        else 0

    val desiredHeight: Int
        get() = if (pageCount > 0)
            (getPageAt(0)!!.desiredHeight + paddingTop + paddingBottom)
        else 0

    /**
     * @return the rank of the cell nearest to the provided pixel position.
     */
    fun findNearestArea(pixelX: Int, pixelY: Int): Int {
        val pageIndex = nextPage
        val page = getPageAt(pageIndex)!!
        page.findNearestArea(pixelX, pixelY, 1, 1, sTmpArray)
        if (mFolder!!.isLayoutRtl()) {
            sTmpArray[0] = page.countX - sTmpArray[0] - 1
        }
        return Math.min(
            allocatedContentSize - 1,
            pageIndex * mOrganizer.maxItemsPerPage + sTmpArray[1] * mGridCountX + sTmpArray[0]
        )
    }

    val firstItem: View?
        get() = getViewInCurrentPage { 0 }

    val lastItem: View?
        get() = getViewInCurrentPage { c -> c.childCount - 1 }

    private fun getViewInCurrentPage(
        rankProvider: ToIntFunction<ShortcutAndWidgetContainer>
    ): View? {
        if (childCount < 1) {
            return null
        }
        val container = currentCellLayout!!.shortcutsAndWidgets
        val rank = rankProvider.applyAsInt(container)
        return if (mGridCountX > 0) {
            container.getChildAt(rank % mGridCountX, rank / mGridCountX)
        } else {
            container.getChildAt(rank)
        }
    }

    /**
     * Iterates over all its items in a reading order.
     * @return the view for which the operator returned true.
     */
    fun iterateOverItems(op: ItemOperator): View? {
        for (k in 0 until childCount) {
            val page = getPageAt(k)!!
            for (j in 0 until page.countY) {
                for (i in 0 until page.countX) {
                    val v = page.getChildAt(i, j)
                    if (v != null && op.evaluate(v.tag as ItemInfo?, v)) {
                        return v
                    }
                }
            }
        }
        return null
    }

    val accessibilityDescription: String
        get() = context.getString(R.string.folder_opened, mGridCountX, mGridCountY)

    /**
     * Sets the focus on the first visible child.
     */
    fun setFocusOnFirstChild() {
        val firstChild = currentCellLayout!!.getChildAt(0, 0)
        firstChild?.requestFocus()
    }

    override fun notifyPageSwitchListener(prevPage: Int) {
        super.notifyPageSwitchListener(prevPage)
        mFolder?.updateTextViewFocus()
    }

    /**
     * Scrolls the current view by a fraction
     */
    fun showScrollHint(direction: Int) {
        val fraction = if ((direction == Folder.SCROLL_LEFT) xor mIsRtl)
            -SCROLL_HINT_FRACTION
        else
            SCROLL_HINT_FRACTION
        val hint = (fraction * width).toInt()
        val scroll = getScrollForPage(nextPage) + hint
        val delta = scroll - scrollX
        if (delta != 0) {
            mScroller.setInterpolator(Interpolators.DEACCEL)
            mScroller.startScroll(scrollX, delta, Folder.SCROLL_HINT_DURATION)
            invalidate()
        }
    }

    fun clearScrollHint() {
        if (scrollX != getScrollForPage(nextPage)) {
            snapToPage(nextPage)
        }
    }

    /**
     * Finish animation all the views which are animating across pages
     */
    fun completePendingPageChanges() {
        if (!mPendingAnimations.isEmpty()) {
            val pendingViews = ArrayMap(mPendingAnimations)
            for ((key, value) in pendingViews) {
                key.animate().cancel()
                value.run()
            }
        }
    }

    fun rankOnCurrentPage(rank: Int): Boolean {
        val p = rank / mOrganizer.maxItemsPerPage
        return p == nextPage
    }

    override fun onPageBeginTransition() {
        super.onPageBeginTransition()
        // Ensure that adjacent pages have high resolution icons
        verifyVisibleHighResIcons(currentPage - 1)
        verifyVisibleHighResIcons(currentPage + 1)
    }

    /**
     * Ensures that all the icons on the given page are of high-res
     */
    fun verifyVisibleHighResIcons(pageNo: Int) {
        val page = getPageAt(pageNo)
        if (page != null) {
            val parent = page.shortcutsAndWidgets
            for (i in parent.childCount - 1 downTo 0) {
                val icon = parent.getChildAt(i) as BubbleTextView
                icon.verifyHighRes()
                // Set the callback back to the actual icon, in case
                // it was captured by the FolderIcon
                val d = icon.compoundDrawables[1]
                if (d != null) {
                    d.callback = icon
                }
            }
        }
    }

    /**
     * Reorders the items such that the {@param empty} spot moves to {@param target}
     */
    fun realTimeReorder(empty: Int, target: Int) {
        completePendingPageChanges()
        var delay = 0
        var delayAmount = START_VIEW_REORDER_DELAY.toFloat()

        // Animation only happens on the current page.
        val pageToAnimate = nextPage
        val maxItemsPerPage = mOrganizer.maxItemsPerPage

        val pageT = target / maxItemsPerPage
        val pagePosT = target % maxItemsPerPage

        if (pageT != pageToAnimate) {
            Log.e(TAG, "Cannot animate when the target cell is invisible")
        }
        val pagePosE = empty % maxItemsPerPage
        val pageE = empty / maxItemsPerPage

        val startPos: Int
        val endPos: Int
        var moveStart: Int
        val moveEnd: Int
        val direction: Int

        if (target == empty) {
            // No animation
            return
        } else if (target > empty) {
            // Items will move backwards to make room for the empty cell.
            direction = 1

            // If empty cell is in a different page, move them instantly.
            if (pageE < pageToAnimate) {
                moveStart = empty
                // Instantly move the first item in the current page.
                moveEnd = pageToAnimate * maxItemsPerPage
                // Animate the 2nd item in the current page, as the first item was already moved to
                // the last page.
                startPos = 0
            } else {
                moveStart = -1
                moveEnd = -1
                startPos = pagePosE
            }

            endPos = pagePosT
        } else {
            // The items will move forward.
            direction = -1

            if (pageE > pageToAnimate) {
                // Move the items immediately.
                moveStart = empty
                // Instantly move the last item in the current page.
                moveEnd = (pageToAnimate + 1) * maxItemsPerPage - 1

                // Animations start with the second last item in the page
                startPos = maxItemsPerPage - 1
            } else {
                moveStart = -1
                moveEnd = -1
                startPos = pagePosE
            }

            endPos = pagePosT
        }

        // Instant moving views.
        while (moveStart != moveEnd) {
            val rankToMove = moveStart + direction
            val p = rankToMove / maxItemsPerPage
            val pagePos = rankToMove % maxItemsPerPage
            val x = pagePos % mGridCountX
            val y = pagePos / mGridCountX

            val page = getPageAt(p)!!
            val v = page.getChildAt(x, y)
            if (v != null) {
                if (pageToAnimate != p) {
                    page.removeView(v)
                    addViewForRank(v, v.tag as WorkspaceItemInfo, moveStart)
                } else {
                    // Do a fake animation before removing it.
                    val newRank = moveStart
                    val oldTranslateX = v.translationX

                    val endAction = Runnable {
                        mPendingAnimations.remove(v)
                        v.translationX = oldTranslateX
                        (v.parent.parent as CellLayout).removeView(v)
                        addViewForRank(v, v.tag as WorkspaceItemInfo, newRank)
                    }
                    v.animate()
                        .translationXBy(
                            if ((direction > 0) xor mIsRtl) -v.width.toFloat()
                            else v.width.toFloat()
                        )
                        .setDuration(REORDER_ANIMATION_DURATION.toLong())
                        .setStartDelay(0)
                        .withEndAction(endAction)
                    mPendingAnimations[v] = endAction
                }
            }
            moveStart = rankToMove
        }

        if ((endPos - startPos) * direction <= 0) {
            // No animation
            return
        }

        val page = getPageAt(pageToAnimate)!!
        var i = startPos
        while (i != endPos) {
            val nextPos = i + direction
            val v = page.getChildAt(nextPos % mGridCountX, nextPos / mGridCountX)
            if (page.animateChildToPosition(
                    v, i % mGridCountX, i / mGridCountX,
                    REORDER_ANIMATION_DURATION, delay, true, true
                )) {
                delay = (delay + delayAmount).toInt()
                delayAmount *= VIEW_REORDER_DELAY_FACTOR
            }
            i += direction
        }
    }

    fun itemsPerPage(): Int = mOrganizer.maxItemsPerPage

    companion object {
        private const val TAG = "FolderPagedView"

        private const val REORDER_ANIMATION_DURATION = 230
        private const val START_VIEW_REORDER_DELAY = 30
        private const val VIEW_REORDER_DELAY_FACTOR = 0.9f

        /**
         * Fraction of the width to scroll when showing the next page hint.
         */
        private const val SCROLL_HINT_FRACTION = 0.07f

        private val sTmpArray = IntArray(2)
    }
}
