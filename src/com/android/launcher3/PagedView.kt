/*
 * Copyright (C) 2012 The Android Open Source Project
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

import android.animation.LayoutTransition
import android.animation.TimeInterpolator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Rect
import android.os.Bundle
import android.provider.Settings
import android.util.AttributeSet
import android.util.Log
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewDebug
import android.view.ViewGroup
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.animation.Interpolator
import android.widget.ScrollView
import com.android.launcher3.anim.Interpolators
import com.android.launcher3.compat.AccessibilityManagerCompat
import com.android.launcher3.compat.AccessibilityManagerCompat.isAccessibilityEnabled
import com.android.launcher3.compat.AccessibilityManagerCompat.isObservedEventType
import com.android.launcher3.config.BaseFlags
import com.android.launcher3.config.BaseFlags.Companion.QUICKSTEP_SPRINGS
import com.android.launcher3.pageindicators.PageIndicator
import com.android.launcher3.touch.OverScroll
import com.android.launcher3.touch.OverScroll.OVERSCROLL_DAMP_FACTOR
import com.android.launcher3.util.OverScroller
import java.util.ArrayList

/**
 * An abstraction of the original Workspace which supports browsing through a
 * sequential list of "pages"
 */
abstract class PagedView<T> @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null, defStyle: Int = 0
) : ViewGroup(context, attrs, defStyle) where T : View, T : PageIndicator {

    private var mFreeScroll = false

    @JvmField protected var mFlingThresholdVelocity = 0
    @JvmField protected var mMinFlingVelocity = 0
    @JvmField protected var mMinSnapVelocity = 0

    @JvmField protected var mFirstLayout = true

    @ViewDebug.ExportedProperty(category = "launcher")
    @JvmField protected var mCurrentPage = 0

    @ViewDebug.ExportedProperty(category = "launcher")
    @JvmField protected var mNextPage = INVALID_PAGE

    @JvmField protected var mMinScrollX = 0
    @JvmField protected var mMaxScrollX = 0
    @JvmField protected var mScroller: OverScroller = OverScroller(context)
    private var mDefaultInterpolator: Interpolator? = null
    private var mVelocityTracker: VelocityTracker? = null
    @JvmField protected var mPageSpacing = 0

    private var mDownMotionX = 0f
    private var mDownMotionY = 0f
    private var mLastMotionX = 0f
    private var mLastMotionXRemainder = 0f
    private var mTotalMotionX = 0f

    @JvmField protected var mPageScrolls: kotlin.IntArray? = null

    private var mIsBeingDragged = false

    @JvmField protected var mTouchSlop = 0
    private var mMaximumVelocity = 0
    @JvmField protected var mAllowOverScroll = true

    @JvmField protected var mActivePointerId = INVALID_POINTER

    @JvmField protected var mIsPageInTransition = false

    @JvmField protected var mSpringOverScrollX = 0f

    @JvmField protected var mWasInOverscroll = false

    @JvmField protected var mUnboundedScrollX = 0

    // Page Indicator
    internal var mPageIndicatorViewId: Int
    @JvmField protected var mPageIndicator: T? = null

    @JvmField protected val mInsets = Rect()
    @JvmField protected var mIsRtl: Boolean

    // Similar to the platform implementation of isLayoutValid();
    @JvmField protected var mIsLayoutValid = false

    private val mTmpIntPair = kotlin.IntArray(2)

    init {
        val a = context.obtainStyledAttributes(attrs, R.styleable.PagedView, defStyle, 0)
        mPageIndicatorViewId = a.getResourceId(R.styleable.PagedView_pageIndicator, -1)
        a.recycle()

        isHapticFeedbackEnabled = false
        mIsRtl = Utilities.isRtl(resources)
        init()
    }

    /**
     * Initializes various states for this workspace.
     */
    protected open fun init() {
        mScroller = OverScroller(context)
        setDefaultInterpolator(Interpolators.SCROLL)
        mCurrentPage = 0

        val configuration = ViewConfiguration.get(context)
        mTouchSlop = configuration.scaledPagingTouchSlop
        mMaximumVelocity = configuration.scaledMaximumFlingVelocity

        val density = resources.displayMetrics.density
        mFlingThresholdVelocity = (FLING_THRESHOLD_VELOCITY * density).toInt()
        mMinFlingVelocity = (MIN_FLING_VELOCITY * density).toInt()
        mMinSnapVelocity = (MIN_SNAP_VELOCITY * density).toInt()

        defaultFocusHighlightEnabled = false
    }

    protected fun setDefaultInterpolator(interpolator: Interpolator?) {
        mDefaultInterpolator = interpolator
        mScroller.setInterpolator(mDefaultInterpolator)
    }

    open fun initParentViews(parent: View) {
        if (mPageIndicatorViewId > -1) {
            val indicator: T = parent.findViewById(mPageIndicatorViewId)
            mPageIndicator = indicator
            indicator.setMarkersCount(childCount)
        }
    }

    open val pageIndicator: T?
        get() = mPageIndicator

    /**
     * Returns the index of the currently displayed page. When in free scroll mode, this is the page
     * that the user was on before entering free scroll mode (e.g. the home screen page they
     * long-pressed on to enter the overview). Try using [getPageNearestToCenterOfScreen]
     * to get the page the user is currently scrolling over.
     */
    val currentPage: Int
        get() = mCurrentPage

    open fun setCurrentPage(currentPage: Int) {
        setCurrentPage(currentPage, INVALID_PAGE)
    }

    /**
     * Returns the index of page to be shown immediately afterwards.
     */
    val nextPage: Int
        get() = if (mNextPage != INVALID_PAGE) mNextPage else mCurrentPage

    val pageCount: Int
        get() = childCount

    open fun getPageAt(index: Int): View? {
        return getChildAt(index)
    }

    protected open fun indexToPage(index: Int): Int {
        return index
    }

    /**
     * Updates the scroll of the current page immediately to its final scroll position.  We use this
     * in CustomizePagedView to allow tabs to share the same PagedView while resetting the scroll of
     * the previous tab page.
     */
    protected open fun updateCurrentPageScroll() {
        // If the current page is invalid, just reset the scroll position to zero
        var newX = 0
        if (0 <= mCurrentPage && mCurrentPage < pageCount) {
            newX = getScrollForPage(mCurrentPage)
        }
        scrollTo(newX, 0)
        mScroller.startScroll(mScroller.currPos, newX - mScroller.currPos)
        forceFinishScroller(true)
    }

    private fun abortScrollerAnimation(resetNextPage: Boolean) {
        mScroller.abortAnimation()
        // We need to clean up the next page here to avoid computeScrollHelper from
        // updating current page on the pass.
        if (resetNextPage) {
            mNextPage = INVALID_PAGE
            pageEndTransition()
        }
    }

    private fun forceFinishScroller(resetNextPage: Boolean) {
        mScroller.forceFinished(true)
        // We need to clean up the next page here to avoid computeScrollHelper from
        // updating current page on the pass.
        if (resetNextPage) {
            mNextPage = INVALID_PAGE
            pageEndTransition()
        }
    }

    private fun validateNewPage(newPage: Int): Int {
        val page = ensureWithinScrollBounds(newPage)
        // Ensure that it is clamped by the actual set of children in all cases
        return Utilities.boundToRange(page, 0, pageCount - 1)
    }

    /**
     * @return The closest page to the provided page that is within mMinScrollX and mMaxScrollX.
     */
    private fun ensureWithinScrollBounds(startPage: Int): Int {
        var page = startPage
        val dir = if (!mIsRtl) 1 else -1
        var currScroll = getScrollForPage(page)
        var prevScroll: Int
        while (currScroll < mMinScrollX) {
            page += dir
            prevScroll = currScroll
            currScroll = getScrollForPage(page)
            if (currScroll <= prevScroll) {
                Log.e(TAG, "validateNewPage: failed to find a page > mMinScrollX")
                break
            }
        }
        while (currScroll > mMaxScrollX) {
            page -= dir
            prevScroll = currScroll
            currScroll = getScrollForPage(page)
            if (currScroll >= prevScroll) {
                Log.e(TAG, "validateNewPage: failed to find a page < mMaxScrollX")
                break
            }
        }
        return page
    }

    /**
     * Sets the current page.
     */
    open fun setCurrentPage(currentPage: Int, overridePrevPage: Int) {
        if (!mScroller.isFinished) {
            abortScrollerAnimation(true)
        }
        // don't introduce any checks like mCurrentPage == currentPage here-- if we change the
        // the default
        if (childCount == 0) {
            return
        }
        val prevPage = if (overridePrevPage != INVALID_PAGE) overridePrevPage else mCurrentPage
        mCurrentPage = validateNewPage(currentPage)
        updateCurrentPageScroll()
        notifyPageSwitchListener(prevPage)
        invalidate()
    }

    /**
     * Should be called whenever the page changes. In the case of a scroll, we wait until the page
     * has settled.
     */
    protected open fun notifyPageSwitchListener(prevPage: Int) {
        updatePageIndicator()
    }

    private fun updatePageIndicator() {
        mPageIndicator?.setActiveMarker(nextPage)
    }

    protected fun pageBeginTransition() {
        if (!mIsPageInTransition) {
            mIsPageInTransition = true
            onPageBeginTransition()
        }
    }

    protected fun pageEndTransition() {
        if (mIsPageInTransition) {
            mIsPageInTransition = false
            onPageEndTransition()
        }
    }

    protected val isPageInTransition: Boolean
        get() = mIsPageInTransition

    /**
     * Called when the page starts moving as part of the scroll. Subclasses can override this
     * to provide custom behavior during animation.
     */
    protected open fun onPageBeginTransition() {
    }

    /**
     * Called when the page ends moving as part of the scroll. Subclasses can override this
     * to provide custom behavior during animation.
     */
    protected open fun onPageEndTransition() {
        mWasInOverscroll = false
        AccessibilityManagerCompat.sendScrollFinishedEventToTest(context)
    }

    protected open val unboundedScrollX: Int
        get() = mUnboundedScrollX

    override fun scrollBy(x: Int, y: Int) {
        scrollTo(unboundedScrollX + x, scrollY + y)
    }

    override fun scrollTo(x: Int, y: Int) {
        mUnboundedScrollX = x

        val isXBeforeFirstPage = if (mIsRtl) x > mMaxScrollX else x < mMinScrollX
        val isXAfterLastPage = if (mIsRtl) x < mMinScrollX else x > mMaxScrollX
        if (!isXBeforeFirstPage && !isXAfterLastPage) {
            mSpringOverScrollX = 0f
        }

        if (isXBeforeFirstPage) {
            super.scrollTo(if (mIsRtl) mMaxScrollX else mMinScrollX, y)
            if (mAllowOverScroll) {
                mWasInOverscroll = true
                if (mIsRtl) {
                    overScroll(x - mMaxScrollX)
                } else {
                    overScroll(x - mMinScrollX)
                }
            }
        } else if (isXAfterLastPage) {
            super.scrollTo(if (mIsRtl) mMinScrollX else mMaxScrollX, y)
            if (mAllowOverScroll) {
                mWasInOverscroll = true
                if (mIsRtl) {
                    overScroll(x - mMinScrollX)
                } else {
                    overScroll(x - mMaxScrollX)
                }
            }
        } else {
            if (mWasInOverscroll) {
                overScroll(0)
                mWasInOverscroll = false
            }
            super.scrollTo(x, y)
        }
    }

    private fun sendScrollAccessibilityEvent() {
        if (isObservedEventType(context, AccessibilityEvent.TYPE_VIEW_SCROLLED)) {
            if (mCurrentPage != nextPage) {
                val ev = AccessibilityEvent(AccessibilityEvent.TYPE_VIEW_SCROLLED)
                ev.isScrollable = true
                ev.scrollX = scrollX
                ev.scrollY = scrollY
                ev.maxScrollX = mMaxScrollX
                ev.maxScrollY = 0

                sendAccessibilityEventUnchecked(ev)
            }
        }
    }

    // we moved this functionality to a helper function so SmoothPagedView can reuse it
    protected fun computeScrollHelper(): Boolean {
        return computeScrollHelper(true)
    }

    protected fun announcePageForAccessibility() {
        if (isAccessibilityEnabled(context)) {
            // Notify the user when the page changes
            announcePage(getCurrentPageDescription())
        }
    }

    /** Speaks the page description for screen readers. */
    protected open fun announcePage(text: CharSequence) {
        AccessibilityManagerCompat.announce(this, text)
    }

    protected fun computeScrollHelper(shouldInvalidate: Boolean): Boolean {
        if (mScroller.computeScrollOffset()) {
            // Don't bother scrolling if the page does not need to be moved
            if (unboundedScrollX != mScroller.currPos || scrollX != mScroller.currPos) {
                scrollTo(mScroller.currPos, 0)
            }
            if (shouldInvalidate) {
                invalidate()
            }
            return true
        } else if (mNextPage != INVALID_PAGE && shouldInvalidate) {
            sendScrollAccessibilityEvent()

            val prevPage = mCurrentPage
            mCurrentPage = validateNewPage(mNextPage)
            mNextPage = INVALID_PAGE
            notifyPageSwitchListener(prevPage)

            // We don't want to trigger a page end moving unless the page has settled
            // and the user has stopped scrolling
            if (!mIsBeingDragged) {
                pageEndTransition()
            }

            if (canAnnouncePageDescription()) {
                announcePageForAccessibility()
            }
        }
        return false
    }

    override fun computeScroll() {
        computeScrollHelper()
    }

    open fun getExpectedHeight(): Int {
        return measuredHeight
    }

    val normalChildHeight: Int
        get() = getExpectedHeight() - paddingTop - paddingBottom - mInsets.top - mInsets.bottom

    open fun getExpectedWidth(): Int {
        return measuredWidth
    }

    val normalChildWidth: Int
        get() = getExpectedWidth() - paddingLeft - paddingRight - mInsets.left - mInsets.right

    override fun requestLayout() {
        mIsLayoutValid = false
        super.requestLayout()
    }

    override fun forceLayout() {
        mIsLayoutValid = false
        super.forceLayout()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        if (childCount == 0) {
            super.onMeasure(widthMeasureSpec, heightMeasureSpec)
            return
        }

        // We measure the dimensions of the PagedView to be larger than the pages so that when we
        // zoom out (and scale down), the view is still contained in the parent
        val widthMode = MeasureSpec.getMode(widthMeasureSpec)
        val widthSize = MeasureSpec.getSize(widthMeasureSpec)
        val heightMode = MeasureSpec.getMode(heightMeasureSpec)
        val heightSize = MeasureSpec.getSize(heightMeasureSpec)

        if (widthMode == MeasureSpec.UNSPECIFIED || heightMode == MeasureSpec.UNSPECIFIED) {
            super.onMeasure(widthMeasureSpec, heightMeasureSpec)
            return
        }

        // Return early if we aren't given a proper dimension
        if (widthSize <= 0 || heightSize <= 0) {
            super.onMeasure(widthMeasureSpec, heightMeasureSpec)
            return
        }

        // The children are given the same width and height as the workspace
        // unless they were set to WRAP_CONTENT
        if (DEBUG) Log.d(TAG, "PagedView.onMeasure(): $widthSize, $heightSize")

        val myWidthSpec = MeasureSpec.makeMeasureSpec(
            widthSize - mInsets.left - mInsets.right, MeasureSpec.EXACTLY
        )
        val myHeightSpec = MeasureSpec.makeMeasureSpec(
            heightSize - mInsets.top - mInsets.bottom, MeasureSpec.EXACTLY
        )

        // measureChildren takes accounts for content padding, we only need to care about extra
        // space due to insets.
        measureChildren(myWidthSpec, myHeightSpec)
        setMeasuredDimension(widthSize, heightSize)
    }

    @SuppressLint("DrawAllocation")
    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        mIsLayoutValid = true
        val childCount = childCount
        var pageScrollChanged = false
        var pageScrolls = mPageScrolls
        if (pageScrolls == null || childCount != pageScrolls.size) {
            pageScrolls = kotlin.IntArray(childCount)
            mPageScrolls = pageScrolls
            pageScrollChanged = true
        }

        if (childCount == 0) {
            return
        }

        if (DEBUG) Log.d(TAG, "PagedView.onLayout()")

        if (getPageScrolls(pageScrolls, true, SIMPLE_SCROLL_LOGIC)) {
            pageScrollChanged = true
        }

        val transition = layoutTransition
        // If the transition is running defer updating max scroll, as some empty pages could
        // still be present, and a max scroll change could cause sudden jumps in scroll.
        if (transition != null && transition.isRunning) {
            transition.addTransitionListener(object : LayoutTransition.TransitionListener {
                override fun startTransition(
                    transition: LayoutTransition, container: ViewGroup,
                    view: View, transitionType: Int
                ) {
                }

                override fun endTransition(
                    transition: LayoutTransition, container: ViewGroup,
                    view: View, transitionType: Int
                ) {
                    // Wait until all transitions are complete.
                    if (!transition.isRunning) {
                        transition.removeTransitionListener(this)
                        updateMinAndMaxScrollX()
                    }
                }
            })
        } else {
            updateMinAndMaxScrollX()
        }

        if (mFirstLayout && mCurrentPage >= 0 && mCurrentPage < childCount) {
            updateCurrentPageScroll()
            mFirstLayout = false
        }

        if (mScroller.isFinished && pageScrollChanged) {
            setCurrentPage(nextPage)
        }
    }

    /**
     * Initializes `outPageScrolls` with scroll positions for view at that index. The length
     * of `outPageScrolls` should be same as the the childCount
     *
     */
    protected open fun getPageScrolls(
        outPageScrolls: kotlin.IntArray, layoutChildren: Boolean,
        scrollLogic: ComputePageScrollsLogic
    ): Boolean {
        val childCount = childCount

        val startIndex = if (mIsRtl) childCount - 1 else 0
        val endIndex = if (mIsRtl) -1 else childCount
        val delta = if (mIsRtl) -1 else 1

        val verticalCenter = (paddingTop + measuredHeight + mInsets.top -
                mInsets.bottom - paddingBottom) / 2

        val scrollOffsetLeft = mInsets.left + paddingLeft
        val scrollOffsetRight = width - paddingRight - mInsets.right
        var pageScrollChanged = false

        var i = startIndex
        var childLeft = scrollOffsetLeft
        while (i != endIndex) {
            val child = getPageAt(i)!!
            if (scrollLogic.shouldIncludeView(child)) {
                val childWidth = child.measuredWidth
                val childRight = childLeft + childWidth

                if (layoutChildren) {
                    val childHeight = child.measuredHeight
                    val childTop = verticalCenter - childHeight / 2
                    child.layout(childLeft, childTop, childRight, childTop + childHeight)
                }

                // In case the pages are of different width, align the page to left or right edge
                // based on the orientation.
                val pageScroll = if (mIsRtl) {
                    childLeft - scrollOffsetLeft
                } else {
                    Math.max(0, childRight - scrollOffsetRight)
                }

                if (outPageScrolls[i] != pageScroll) {
                    pageScrollChanged = true
                    outPageScrolls[i] = pageScroll
                }
                childLeft += childWidth + mPageSpacing + getChildGap()
            }
            i += delta
        }
        return pageScrollChanged
    }

    protected open fun getChildGap(): Int {
        return 0
    }

    protected open fun updateMinAndMaxScrollX() {
        mMinScrollX = computeMinScrollX()
        mMaxScrollX = computeMaxScrollX()
    }

    protected open fun computeMinScrollX(): Int {
        return 0
    }

    protected open fun computeMaxScrollX(): Int {
        val childCount = childCount
        return if (childCount > 0) {
            val index = if (mIsRtl) 0 else childCount - 1
            getScrollForPage(index)
        } else {
            0
        }
    }

    var pageSpacing: Int
        get() = mPageSpacing
        set(pageSpacing) {
            mPageSpacing = pageSpacing
            requestLayout()
        }

    private fun dispatchPageCountChanged() {
        mPageIndicator?.setMarkersCount(childCount)
        // This ensures that when children are added, they get the correct transforms / alphas
        // in accordance with any scroll effects.
        invalidate()
    }

    override fun onViewAdded(child: View) {
        super.onViewAdded(child)
        dispatchPageCountChanged()
    }

    override fun onViewRemoved(child: View) {
        super.onViewRemoved(child)
        mCurrentPage = validateNewPage(mCurrentPage)
        dispatchPageCountChanged()
    }

    protected open fun getChildOffset(index: Int): Int {
        if (index < 0 || index > childCount - 1) return 0
        return getPageAt(index)!!.left
    }

    override fun requestChildRectangleOnScreen(child: View, rectangle: Rect, immediate: Boolean): Boolean {
        val page = indexToPage(indexOfChild(child))
        if (page != mCurrentPage || !mScroller.isFinished) {
            if (immediate) {
                setCurrentPage(page)
            } else {
                snapToPage(page)
            }
            return true
        }
        return false
    }

    override fun onRequestFocusInDescendants(direction: Int, previouslyFocusedRect: Rect?): Boolean {
        val focusablePage = if (mNextPage != INVALID_PAGE) mNextPage else mCurrentPage
        val v = getPageAt(focusablePage)
        if (v != null) {
            return v.requestFocus(direction, previouslyFocusedRect)
        }
        return false
    }

    override fun dispatchUnhandledMove(focused: View?, direction: Int): Boolean {
        if (super.dispatchUnhandledMove(focused, direction)) {
            return true
        }

        var dir = direction
        if (mIsRtl) {
            if (dir == View.FOCUS_LEFT) {
                dir = View.FOCUS_RIGHT
            } else if (dir == View.FOCUS_RIGHT) {
                dir = View.FOCUS_LEFT
            }
        }
        if (dir == View.FOCUS_LEFT) {
            if (currentPage > 0) {
                snapToPage(currentPage - 1)
                getChildAt(currentPage - 1).requestFocus(dir)
                return true
            }
        } else if (dir == View.FOCUS_RIGHT) {
            if (currentPage < pageCount - 1) {
                snapToPage(currentPage + 1)
                getChildAt(currentPage + 1).requestFocus(dir)
                return true
            }
        }
        return false
    }

    override fun addFocusables(views: ArrayList<View>, direction: Int, focusableMode: Int) {
        if (descendantFocusability == FOCUS_BLOCK_DESCENDANTS) {
            return
        }

        // XXX-RTL: This will be fixed in a future CL
        if (mCurrentPage >= 0 && mCurrentPage < pageCount) {
            getPageAt(mCurrentPage)!!.addFocusables(views, direction, focusableMode)
        }
        if (direction == View.FOCUS_LEFT) {
            if (mCurrentPage > 0) {
                getPageAt(mCurrentPage - 1)!!.addFocusables(views, direction, focusableMode)
            }
        } else if (direction == View.FOCUS_RIGHT) {
            if (mCurrentPage < pageCount - 1) {
                getPageAt(mCurrentPage + 1)!!.addFocusables(views, direction, focusableMode)
            }
        }
    }

    /**
     * If one of our descendant views decides that it could be focused now, only
     * pass that along if it's on the current page.
     *
     * This happens when live folders requery, and if they're off page, they
     * end up calling requestFocus, which pulls it on page.
     */
    override fun focusableViewAvailable(focused: View) {
        val current = getPageAt(mCurrentPage)
        var v: View = focused
        while (true) {
            if (v === current) {
                super.focusableViewAvailable(focused)
                return
            }
            if (v === this) {
                return
            }
            val parent = v.parent
            if (parent is View) {
                v = parent
            } else {
                return
            }
        }
    }

    /**
     * {@inheritDoc}
     */
    override fun requestDisallowInterceptTouchEvent(disallowIntercept: Boolean) {
        if (disallowIntercept) {
            // We need to make sure to cancel our long press if
            // a scrollable widget takes over touch events
            val currentPage = getPageAt(mCurrentPage)
            currentPage!!.cancelLongPress()
        }
        super.requestDisallowInterceptTouchEvent(disallowIntercept)
    }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        /*
         * This method JUST determines whether we want to intercept the motion.
         * If we return true, onTouchEvent will be called and we do the actual
         * scrolling there.
         */

        // Skip touch handling if there are no pages to swipe
        if (childCount <= 0) return false

        acquireVelocityTrackerAndAddMovement(ev)

        /*
         * Shortcut the most recurring case: the user is in the dragging
         * state and he is moving his finger.  We want to intercept this
         * motion.
         */
        val action = ev.action
        if (action == MotionEvent.ACTION_MOVE && mIsBeingDragged) {
            return true
        }

        when (action and MotionEvent.ACTION_MASK) {
            MotionEvent.ACTION_MOVE -> {
                /*
                 * mIsBeingDragged == false, otherwise the shortcut would have caught it. Check
                 * whether the user has moved far enough from his original down touch.
                 */
                if (mActivePointerId != INVALID_POINTER) {
                    determineScrollingStart(ev)
                }
                // if mActivePointerId is INVALID_POINTER, then we must have missed an ACTION_DOWN
                // event. in that case, treat the first occurence of a move event as a ACTION_DOWN
                // i.e. fall through to the next case (don't break)
                // (We sometimes miss ACTION_DOWN events in Workspace because it ignores all events
                // while it's small- this was causing a crash before we checked for INVALID_POINTER)
            }

            MotionEvent.ACTION_DOWN -> {
                val x = ev.x
                val y = ev.y
                // Remember location of down touch
                mDownMotionX = x
                mDownMotionY = y
                mLastMotionX = x
                mLastMotionXRemainder = 0f
                mTotalMotionX = 0f
                mActivePointerId = ev.getPointerId(0)

                updateIsBeingDraggedOnTouchDown()
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> resetTouchState()

            MotionEvent.ACTION_POINTER_UP -> {
                onSecondaryPointerUp(ev)
                releaseVelocityTracker()
            }
        }

        /*
         * The only time we want to intercept motion events is if we are in the
         * drag mode.
         */
        return mIsBeingDragged
    }

    /**
     * If being flinged and user touches the screen, initiate drag; otherwise don't.
     */
    private fun updateIsBeingDraggedOnTouchDown() {
        // mScroller.isFinished should be false when being flinged.
        val xDist = Math.abs(mScroller.finalPos - mScroller.currPos)
        val finishedScrolling = mScroller.isFinished || xDist < mTouchSlop / 3

        if (finishedScrolling) {
            mIsBeingDragged = false
            if (!mScroller.isFinished && !mFreeScroll) {
                setCurrentPage(nextPage)
                pageEndTransition()
            }
        } else {
            mIsBeingDragged = true
        }
    }

    val isHandlingTouch: Boolean
        get() = mIsBeingDragged

    protected open fun determineScrollingStart(ev: MotionEvent) {
        determineScrollingStart(ev, 1.0f)
    }

    /*
     * Determines if we should change the touch state to start scrolling after the
     * user moves their touch point too far.
     */
    protected open fun determineScrollingStart(ev: MotionEvent, touchSlopScale: Float) {
        // Disallow scrolling if we don't have a valid pointer index
        val pointerIndex = ev.findPointerIndex(mActivePointerId)
        if (pointerIndex == -1) return

        val x = ev.getX(pointerIndex)
        val xDiff = Math.abs(x - mLastMotionX).toInt()

        val touchSlop = Math.round(touchSlopScale * mTouchSlop)
        val xMoved = xDiff > touchSlop

        if (xMoved) {
            // Scroll if the user moved far enough along the X axis
            mIsBeingDragged = true
            mTotalMotionX += Math.abs(mLastMotionX - x)
            mLastMotionX = x
            mLastMotionXRemainder = 0f
            onScrollInteractionBegin()
            pageBeginTransition()
            // Stop listening for things like pinches.
            requestDisallowInterceptTouchEvent(true)
        }
    }

    protected fun cancelCurrentPageLongPress() {
        // Try canceling the long press. It could also have been scheduled
        // by a distant descendant, so use the mAllowLongPress flag to block
        // everything
        getPageAt(mCurrentPage)?.cancelLongPress()
    }

    protected fun getScrollProgress(screenCenter: Int, v: View, page: Int): Float {
        val halfScreenSize = measuredWidth / 2
        val delta = screenCenter - (getScrollForPage(page) + halfScreenSize)
        val count = childCount

        val totalDistance: Int

        var adjacentPage = page + 1
        if ((delta < 0 && !mIsRtl) || (delta > 0 && mIsRtl)) {
            adjacentPage = page - 1
        }

        totalDistance = if (adjacentPage < 0 || adjacentPage > count - 1) {
            v.measuredWidth + mPageSpacing
        } else {
            Math.abs(getScrollForPage(adjacentPage) - getScrollForPage(page))
        }

        var scrollProgress = delta / (totalDistance * 1.0f)
        scrollProgress = Math.min(scrollProgress, MAX_SCROLL_PROGRESS)
        scrollProgress = Math.max(scrollProgress, -MAX_SCROLL_PROGRESS)
        return scrollProgress
    }

    fun getScrollForPage(index: Int): Int {
        val pageScrolls = mPageScrolls
        return if (pageScrolls == null || index >= pageScrolls.size || index < 0) {
            0
        } else {
            pageScrolls[index]
        }
    }

    // While layout transitions are occurring, a child's position may stray from its baseline
    // position. This method returns the magnitude of this stray at any given time.
    fun getLayoutTransitionOffsetForPage(index: Int): Int {
        val pageScrolls = mPageScrolls
        return if (pageScrolls == null || index >= pageScrolls.size || index < 0) {
            0
        } else {
            val child = getChildAt(index)

            val scrollOffset = if (mIsRtl) paddingRight else paddingLeft
            val baselineX = pageScrolls[index] + scrollOffset
            (child.x - baselineX).toInt()
        }
    }

    override fun dispatchDraw(canvas: Canvas) {
        if (mScroller.isSpringing && mSpringOverScrollX != 0f) {
            val saveCount = canvas.save()

            canvas.translate(-mSpringOverScrollX, 0f)
            super.dispatchDraw(canvas)

            canvas.restoreToCount(saveCount)
        } else {
            super.dispatchDraw(canvas)
        }
    }

    protected fun dampedOverScroll(amount: Int) {
        mSpringOverScrollX = amount.toFloat()
        if (amount == 0) {
            return
        }

        val overScrollAmount = OverScroll.dampedScroll(amount.toFloat(), measuredWidth)
        mSpringOverScrollX = overScrollAmount.toFloat()
        if (mScroller.isSpringing) {
            invalidate()
            return
        }

        val x = Utilities.boundToRange(scrollX, mMinScrollX, mMaxScrollX)
        super.scrollTo(x + overScrollAmount, scrollY)
        invalidate()
    }

    protected open fun overScroll(amount: Int) {
        mSpringOverScrollX = amount.toFloat()
        if (mScroller.isSpringing) {
            invalidate()
            return
        }

        if (amount == 0) return

        if (mFreeScroll && !mScroller.isFinished) {
            if (amount < 0) {
                super.scrollTo(mMinScrollX + amount, scrollY)
            } else {
                super.scrollTo(mMaxScrollX + amount, scrollY)
            }
        } else {
            dampedOverScroll(amount)
        }
    }

    fun setEnableFreeScroll(freeScroll: Boolean) {
        if (mFreeScroll == freeScroll) {
            return
        }

        val wasFreeScroll = mFreeScroll
        mFreeScroll = freeScroll

        if (mFreeScroll) {
            setCurrentPage(nextPage)
        } else if (wasFreeScroll) {
            if (getScrollForPage(nextPage) != scrollX) {
                snapToPage(nextPage)
            }
        }
    }

    protected fun setEnableOverscroll(enable: Boolean) {
        mAllowOverScroll = enable
    }

    override fun onTouchEvent(ev: MotionEvent): Boolean {
        // Skip touch handling if there are no pages to swipe
        if (childCount <= 0) return false

        acquireVelocityTrackerAndAddMovement(ev)

        val action = ev.action

        when (action and MotionEvent.ACTION_MASK) {
            MotionEvent.ACTION_DOWN -> {
                updateIsBeingDraggedOnTouchDown()

                /*
                 * If being flinged and user touches, stop the fling. isFinished
                 * will be false if being flinged.
                 */
                if (!mScroller.isFinished) {
                    abortScrollerAnimation(false)
                }

                // Remember where the motion event started
                mLastMotionX = ev.x
                mDownMotionX = mLastMotionX
                mDownMotionY = ev.y
                mLastMotionXRemainder = 0f
                mTotalMotionX = 0f
                mActivePointerId = ev.getPointerId(0)

                if (mIsBeingDragged) {
                    onScrollInteractionBegin()
                    pageBeginTransition()
                }
            }

            MotionEvent.ACTION_MOVE -> if (mIsBeingDragged) {
                // Scroll to follow the motion event
                val pointerIndex = ev.findPointerIndex(mActivePointerId)

                if (pointerIndex == -1) return true

                val x = ev.getX(pointerIndex)
                val deltaX = mLastMotionX + mLastMotionXRemainder - x

                mTotalMotionX += Math.abs(deltaX)

                // Only scroll and update mLastMotionX if we have moved some discrete amount.  We
                // keep the remainder because we are actually testing if we've moved from the last
                // scrolled position (which is discrete).
                if (Math.abs(deltaX) >= 1.0f) {
                    scrollBy(deltaX.toInt(), 0)
                    mLastMotionX = x
                    mLastMotionXRemainder = deltaX - deltaX.toInt()
                } else {
                    awakenScrollBars()
                }
            } else {
                determineScrollingStart(ev)
            }

            MotionEvent.ACTION_UP -> {
                if (mIsBeingDragged) {
                    val activePointerId = mActivePointerId
                    val pointerIndex = ev.findPointerIndex(activePointerId)
                    val x = ev.getX(pointerIndex)
                    val velocityTracker = mVelocityTracker!!
                    velocityTracker.computeCurrentVelocity(1000, mMaximumVelocity.toFloat())
                    val velocityX = velocityTracker.getXVelocity(mActivePointerId).toInt()
                    val deltaX = (x - mDownMotionX).toInt()
                    val pageWidth = getPageAt(mCurrentPage)!!.measuredWidth
                    val isSignificantMove = Math.abs(deltaX) > pageWidth * SIGNIFICANT_MOVE_THRESHOLD

                    mTotalMotionX += Math.abs(mLastMotionX + mLastMotionXRemainder - x)
                    val isFling = mTotalMotionX > mTouchSlop && shouldFlingForVelocity(velocityX)
                    val isDeltaXLeft = if (mIsRtl) deltaX > 0 else deltaX < 0
                    val isVelocityXLeft = if (mIsRtl) velocityX > 0 else velocityX < 0

                    if (!mFreeScroll) {
                        // In the case that the page is moved far to one direction and then is flung
                        // in the opposite direction, we use a threshold to determine whether we should
                        // just return to the starting page, or if we should skip one further.
                        var returnToOriginalPage = false
                        if (Math.abs(deltaX) > pageWidth * RETURN_TO_ORIGINAL_PAGE_THRESHOLD &&
                            Math.signum(velocityX.toFloat()) != Math.signum(deltaX.toFloat()) && isFling
                        ) {
                            returnToOriginalPage = true
                        }

                        val finalPage: Int
                        // We give flings precedence over large moves, which is why we short-circuit our
                        // test for a large move if a fling has been registered. That is, a large
                        // move to the left and fling to the right will register as a fling to the right.
                        if (((isSignificantMove && !isDeltaXLeft && !isFling) ||
                                    (isFling && !isVelocityXLeft)) && mCurrentPage > 0
                        ) {
                            finalPage = if (returnToOriginalPage) mCurrentPage else mCurrentPage - 1
                            snapToPageWithVelocity(finalPage, velocityX)
                        } else if (((isSignificantMove && isDeltaXLeft && !isFling) ||
                                    (isFling && isVelocityXLeft)) &&
                            mCurrentPage < childCount - 1
                        ) {
                            finalPage = if (returnToOriginalPage) mCurrentPage else mCurrentPage + 1
                            snapToPageWithVelocity(finalPage, velocityX)
                        } else {
                            snapToDestination()
                        }
                    } else {
                        if (!mScroller.isFinished) {
                            abortScrollerAnimation(true)
                        }

                        val initialScrollX = scrollX
                        if ((initialScrollX >= mMaxScrollX && (isVelocityXLeft || !isFling)) ||
                            (initialScrollX <= mMinScrollX && (!isVelocityXLeft || !isFling))
                        ) {
                            mScroller.springBack(scrollX, mMinScrollX, mMaxScrollX)
                            mNextPage = pageNearestToCenterOfScreen
                        } else {
                            mScroller.setInterpolator(mDefaultInterpolator)
                            mScroller.fling(
                                initialScrollX, -velocityX,
                                mMinScrollX, mMaxScrollX,
                                Math.round(width * 0.5f * OVERSCROLL_DAMP_FACTOR)
                            )

                            val finalX = mScroller.finalPos
                            mNextPage = getPageNearestToCenterOfScreen(finalX)

                            val firstPageScroll = getScrollForPage(if (!mIsRtl) 0 else pageCount - 1)
                            val lastPageScroll = getScrollForPage(if (!mIsRtl) pageCount - 1 else 0)
                            if (finalX > mMinScrollX && finalX < mMaxScrollX) {
                                // If scrolling ends in the half of the added space that is closer to
                                // the end, settle to the end. Otherwise snap to the nearest page.
                                // If flinging past one of the ends, don't change the velocity as it
                                // will get stopped at the end anyway.
                                val pageSnappedX = if (finalX < (firstPageScroll + mMinScrollX) / 2) {
                                    mMinScrollX
                                } else if (finalX > (lastPageScroll + mMaxScrollX) / 2) {
                                    mMaxScrollX
                                } else {
                                    getScrollForPage(mNextPage)
                                }

                                mScroller.finalPos = pageSnappedX
                                // Ensure the scroll/snap doesn't happen too fast;
                                val extraScrollDuration =
                                    OVERSCROLL_PAGE_SNAP_ANIMATION_DURATION - mScroller.duration
                                if (extraScrollDuration > 0) {
                                    mScroller.extendDuration(extraScrollDuration)
                                }
                            }
                        }
                        invalidate()
                    }
                    onScrollInteractionEnd()
                }

                // End any intermediate reordering states
                resetTouchState()
            }

            MotionEvent.ACTION_CANCEL -> {
                if (mIsBeingDragged) {
                    snapToDestination()
                    onScrollInteractionEnd()
                }
                resetTouchState()
            }

            MotionEvent.ACTION_POINTER_UP -> {
                onSecondaryPointerUp(ev)
                releaseVelocityTracker()
            }
        }

        return true
    }

    protected open fun shouldFlingForVelocity(velocityX: Int): Boolean {
        return Math.abs(velocityX) > mFlingThresholdVelocity
    }

    private fun resetTouchState() {
        releaseVelocityTracker()
        mIsBeingDragged = false
        mActivePointerId = INVALID_POINTER
    }

    /**
     * Triggered by scrolling via touch
     */
    protected open fun onScrollInteractionBegin() {
    }

    protected open fun onScrollInteractionEnd() {
    }

    override fun onGenericMotionEvent(event: MotionEvent): Boolean {
        if ((event.source and InputDevice.SOURCE_CLASS_POINTER) != 0) {
            when (event.action) {
                MotionEvent.ACTION_SCROLL -> {
                    val launcher = Launcher.getLauncher(context)
                    if (launcher != null) {
                        AbstractFloatingView.closeAllOpenViews(launcher)
                    }
                    // Handle mouse (or ext. device) by shifting the page depending on the scroll
                    val vscroll: Float
                    val hscroll: Float
                    if ((event.metaState and KeyEvent.META_SHIFT_ON) != 0) {
                        vscroll = 0f
                        hscroll = event.getAxisValue(MotionEvent.AXIS_VSCROLL)
                    } else {
                        vscroll = -event.getAxisValue(MotionEvent.AXIS_VSCROLL)
                        hscroll = event.getAxisValue(MotionEvent.AXIS_HSCROLL)
                    }
                    if (Math.abs(vscroll) > Math.abs(hscroll) && !isVerticalScrollable()) {
                        return true
                    }
                    if (hscroll != 0f || vscroll != 0f) {
                        val isForwardScroll = if (mIsRtl) (hscroll < 0 || vscroll < 0)
                        else (hscroll > 0 || vscroll > 0)
                        if (isForwardScroll) {
                            scrollRight()
                        } else {
                            scrollLeft()
                        }
                        return true
                    }
                }
            }
        }
        return super.onGenericMotionEvent(event)
    }

    protected open fun isVerticalScrollable(): Boolean {
        return true
    }

    private fun acquireVelocityTrackerAndAddMovement(ev: MotionEvent) {
        var tracker = mVelocityTracker
        if (tracker == null) {
            tracker = VelocityTracker.obtain()
            mVelocityTracker = tracker
        }
        tracker!!.addMovement(ev)
    }

    private fun releaseVelocityTracker() {
        val tracker = mVelocityTracker
        if (tracker != null) {
            tracker.clear()
            tracker.recycle()
            mVelocityTracker = null
        }
    }

    private fun onSecondaryPointerUp(ev: MotionEvent) {
        val pointerIndex = (ev.action and MotionEvent.ACTION_POINTER_INDEX_MASK) shr
                MotionEvent.ACTION_POINTER_INDEX_SHIFT
        val pointerId = ev.getPointerId(pointerIndex)
        if (pointerId == mActivePointerId) {
            // This was our active pointer going up. Choose a new
            // active pointer and adjust accordingly.
            // TODO: Make this decision more intelligent.
            val newPointerIndex = if (pointerIndex == 0) 1 else 0
            mDownMotionX = ev.getX(newPointerIndex)
            mLastMotionX = mDownMotionX
            mLastMotionXRemainder = 0f
            mActivePointerId = ev.getPointerId(newPointerIndex)
            mVelocityTracker?.clear()
        }
    }

    override fun requestChildFocus(child: View?, focused: View?) {
        super.requestChildFocus(child, focused)
        val page = indexToPage(indexOfChild(child))
        if (page >= 0 && page != currentPage && !isInTouchMode) {
            snapToPage(page)
        }
    }

    val pageNearestToCenterOfScreen: Int
        get() = getPageNearestToCenterOfScreen(scrollX)

    private fun getPageNearestToCenterOfScreen(scaledScrollX: Int): Int {
        val screenCenter = scaledScrollX + measuredWidth / 2
        var minDistanceFromScreenCenter = Int.MAX_VALUE
        var minDistanceFromScreenCenterIndex = -1
        val childCount = childCount
        for (i in 0 until childCount) {
            val layout = getPageAt(i)!!
            val childWidth = layout.measuredWidth
            val halfChildWidth = childWidth / 2
            val childCenter = getChildOffset(i) + halfChildWidth
            val distanceFromScreenCenter = Math.abs(childCenter - screenCenter)
            if (distanceFromScreenCenter < minDistanceFromScreenCenter) {
                minDistanceFromScreenCenter = distanceFromScreenCenter
                minDistanceFromScreenCenterIndex = i
            }
        }
        return minDistanceFromScreenCenterIndex
    }

    protected open fun snapToDestination() {
        snapToPage(pageNearestToCenterOfScreen, getPageSnapDuration())
    }

    protected open fun isInOverScroll(): Boolean {
        return scrollX > mMaxScrollX || scrollX < mMinScrollX
    }

    protected open fun getPageSnapDuration(): Int {
        if (isInOverScroll()) {
            return OVERSCROLL_PAGE_SNAP_ANIMATION_DURATION
        }
        return PAGE_SNAP_ANIMATION_DURATION
    }

    // We want the duration of the page snap animation to be influenced by the distance that
    // the screen has to travel, however, we don't want this duration to be effected in a
    // purely linear fashion. Instead, we use this method to moderate the effect that the distance
    // of travel has on the overall snap duration.
    private fun distanceInfluenceForSnapDuration(value: Float): Float {
        var f = value
        f -= 0.5f // center the values about 0.
        f *= (0.3f * Math.PI / 2.0f).toFloat()
        return Math.sin(f.toDouble()).toFloat()
    }

    protected fun snapToPageWithVelocity(page: Int, velocityIn: Int): Boolean {
        val whichPage = validateNewPage(page)
        val halfScreenSize = measuredWidth / 2

        val newX = getScrollForPage(whichPage)
        val delta = newX - unboundedScrollX
        val duration: Int

        if (Math.abs(velocityIn) < mMinFlingVelocity) {
            // If the velocity is low enough, then treat this more as an automatic page advance
            // as opposed to an apparent physical response to flinging
            return snapToPage(whichPage, PAGE_SNAP_ANIMATION_DURATION)
        }

        // Here we compute a "distance" that will be used in the computation of the overall
        // snap duration. This is a function of the actual distance that needs to be traveled;
        // we keep this value close to half screen size in order to reduce the variance in snap
        // duration as a function of the distance the page needs to travel.
        val distanceRatio = Math.min(1f, 1.0f * Math.abs(delta) / (2 * halfScreenSize))
        val distance = halfScreenSize + halfScreenSize *
                distanceInfluenceForSnapDuration(distanceRatio)

        var velocity = Math.abs(velocityIn)
        velocity = Math.max(mMinSnapVelocity, velocity)

        // we want the page's snap velocity to approximately match the velocity at which the
        // user flings, so we scale the duration by a value near to the derivative of the scroll
        // interpolator at zero, ie. 5. We use 4 to make it a little slower.
        duration = 4 * Math.round(1000 * Math.abs(distance / velocity))

        return if (QUICKSTEP_SPRINGS.get()) {
            snapToPage(
                whichPage, delta, duration, false, null,
                velocity * Math.signum((newX - unboundedScrollX).toFloat()), true
            )
        } else {
            snapToPage(whichPage, delta, duration)
        }
    }

    fun snapToPage(whichPage: Int): Boolean {
        return snapToPage(whichPage, PAGE_SNAP_ANIMATION_DURATION)
    }

    fun snapToPageImmediately(whichPage: Int): Boolean {
        return snapToPage(whichPage, PAGE_SNAP_ANIMATION_DURATION, true, null)
    }

    fun snapToPage(whichPage: Int, duration: Int): Boolean {
        return snapToPage(whichPage, duration, false, null)
    }

    fun snapToPage(whichPage: Int, duration: Int, interpolator: TimeInterpolator?): Boolean {
        return snapToPage(whichPage, duration, false, interpolator)
    }

    protected fun snapToPage(
        page: Int, duration: Int, immediate: Boolean, interpolator: TimeInterpolator?
    ): Boolean {
        val whichPage = validateNewPage(page)

        val newX = getScrollForPage(whichPage)
        val delta = newX - unboundedScrollX
        return snapToPage(whichPage, delta, duration, immediate, interpolator, 0f, false)
    }

    protected fun snapToPage(whichPage: Int, delta: Int, duration: Int): Boolean {
        return snapToPage(whichPage, delta, duration, false, null, 0f, false)
    }

    protected open fun snapToPage(
        page: Int, delta: Int, durationIn: Int, immediate: Boolean,
        interpolator: TimeInterpolator?, velocity: Float, spring: Boolean
    ): Boolean {
        if (mFirstLayout) {
            setCurrentPage(page)
            return false
        }

        var duration = durationIn
        if (BaseFlags.IS_DOGFOOD_BUILD) {
            duration = (duration * Settings.Global.getFloat(
                context.contentResolver, Settings.Global.WINDOW_ANIMATION_SCALE, 1f
            )).toInt()
        }

        val whichPage = validateNewPage(page)

        mNextPage = whichPage

        awakenScrollBars(duration)
        if (immediate) {
            duration = 0
        } else if (duration == 0) {
            duration = Math.abs(delta)
        }

        if (duration != 0) {
            pageBeginTransition()
        }

        if (!mScroller.isFinished) {
            abortScrollerAnimation(false)
        }

        if (interpolator != null) {
            mScroller.setInterpolator(interpolator)
        } else {
            mScroller.setInterpolator(mDefaultInterpolator)
        }

        if (spring && QUICKSTEP_SPRINGS.get()) {
            mScroller.startScrollSpring(unboundedScrollX, delta, duration, velocity)
        } else {
            mScroller.startScroll(unboundedScrollX, delta, duration)
        }

        updatePageIndicator()

        // Trigger a compute() to finish switching pages if necessary
        if (immediate) {
            computeScroll()
            pageEndTransition()
        }

        invalidate()
        return Math.abs(delta) > 0
    }

    open fun scrollLeft(): Boolean {
        if (nextPage > 0) {
            snapToPage(nextPage - 1)
            return true
        }
        return onOverscroll(-measuredWidth)
    }

    open fun scrollRight(): Boolean {
        if (nextPage < childCount - 1) {
            snapToPage(nextPage + 1)
            return true
        }
        return onOverscroll(measuredWidth)
    }

    protected open fun onOverscroll(amount: Int): Boolean {
        if (!mAllowOverScroll) return false
        onScrollInteractionBegin()
        overScroll(amount)
        onScrollInteractionEnd()
        return true
    }

    override fun getAccessibilityClassName(): CharSequence {
        // Some accessibility services have special logic for ScrollView. Since we provide same
        // accessibility info as ScrollView, inform the service to handle use the same way.
        return ScrollView::class.java.name
    }

    protected open fun isPageOrderFlipped(): Boolean {
        return false
    }

    /* Accessibility */
    @Suppress("DEPRECATION")
    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        val pagesFlipped = isPageOrderFlipped()
        val offset = if (mAllowOverScroll) 0 else 1
        info.isScrollable = pageCount > offset
        if (currentPage < pageCount - offset) {
            info.addAction(
                if (pagesFlipped) AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD
                else AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD
            )
            info.addAction(
                if (mIsRtl) AccessibilityNodeInfo.AccessibilityAction.ACTION_PAGE_LEFT
                else AccessibilityNodeInfo.AccessibilityAction.ACTION_PAGE_RIGHT
            )
        }
        if (currentPage >= offset) {
            info.addAction(
                if (pagesFlipped) AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD
                else AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD
            )
            info.addAction(
                if (mIsRtl) AccessibilityNodeInfo.AccessibilityAction.ACTION_PAGE_RIGHT
                else AccessibilityNodeInfo.AccessibilityAction.ACTION_PAGE_LEFT
            )
        }
        // Accessibility-wise, PagedView doesn't support long click, so disabling it.
        // Besides disabling the accessibility long-click, this also prevents this view from getting
        // accessibility focus.
        info.isLongClickable = false
        info.removeAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_LONG_CLICK)
    }

    override fun sendAccessibilityEvent(eventType: Int) {
        // Don't let the view send real scroll events.
        if (eventType != AccessibilityEvent.TYPE_VIEW_SCROLLED) {
            super.sendAccessibilityEvent(eventType)
        }
    }

    override fun onInitializeAccessibilityEvent(event: AccessibilityEvent) {
        super.onInitializeAccessibilityEvent(event)
        event.isScrollable = mAllowOverScroll || pageCount > 1
    }

    override fun performAccessibilityAction(action: Int, arguments: Bundle?): Boolean {
        if (super.performAccessibilityAction(action, arguments)) {
            return true
        }
        val pagesFlipped = isPageOrderFlipped()
        when (action) {
            AccessibilityNodeInfo.ACTION_SCROLL_FORWARD -> {
                if (if (pagesFlipped) scrollLeft() else scrollRight()) {
                    return true
                }
            }
            AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD -> {
                if (if (pagesFlipped) scrollRight() else scrollLeft()) {
                    return true
                }
            }
            android.R.id.accessibilityActionPageRight -> {
                return if (!mIsRtl) scrollRight() else scrollLeft()
            }
            android.R.id.accessibilityActionPageLeft -> {
                return if (!mIsRtl) scrollLeft() else scrollRight()
            }
        }
        return false
    }

    protected open fun canAnnouncePageDescription(): Boolean {
        return true
    }

    open fun getCurrentPageDescription(): String {
        return context.getString(R.string.default_scroll_format, nextPage + 1, childCount)
    }

    protected val downMotionX: Float
        get() = mDownMotionX

    protected val downMotionY: Float
        get() = mDownMotionY

    fun interface ComputePageScrollsLogic {
        fun shouldIncludeView(view: View): Boolean
    }

    val visibleChildrenRange: kotlin.IntArray
        get() {
            var visibleLeft = 0f
            var visibleRight = visibleLeft + measuredWidth
            val scaleX = scaleX
            if (scaleX < 1 && scaleX > 0) {
                val mid = (measuredWidth / 2).toFloat()
                visibleLeft = mid - (mid - visibleLeft) / scaleX
                visibleRight = mid + (visibleRight - mid) / scaleX
            }

            var leftChild = -1
            var rightChild = -1
            val childCount = childCount
            for (i in 0 until childCount) {
                val child = getPageAt(i)!!
                val left = child.left + child.translationX - scrollX
                if (left <= visibleRight && left + child.measuredWidth >= visibleLeft) {
                    if (leftChild == -1) {
                        leftChild = i
                    }
                    rightChild = i
                }
            }
            mTmpIntPair[0] = leftChild
            mTmpIntPair[1] = rightChild
            return mTmpIntPair
        }

    companion object {
        private const val TAG = "PagedView"
        private const val DEBUG = false

        const val INVALID_PAGE = -1

        @JvmField
        val SIMPLE_SCROLL_LOGIC = ComputePageScrollsLogic { v -> v.visibility != GONE }

        const val PAGE_SNAP_ANIMATION_DURATION = 750

        // OverScroll constants
        private const val OVERSCROLL_PAGE_SNAP_ANIMATION_DURATION = 270

        private const val RETURN_TO_ORIGINAL_PAGE_THRESHOLD = 0.33f

        // The page is moved more than halfway, automatically move to the next page on touch up.
        private const val SIGNIFICANT_MOVE_THRESHOLD = 0.4f

        private const val MAX_SCROLL_PROGRESS = 1.0f

        // The following constants need to be scaled based on density. The scaled versions will be
        // assigned to the corresponding member variables below.
        private const val FLING_THRESHOLD_VELOCITY = 500
        private const val MIN_SNAP_VELOCITY = 1500
        private const val MIN_FLING_VELOCITY = 250

        const val INVALID_RESTORE_PAGE = -1001

        const val INVALID_POINTER = -1
    }
}
