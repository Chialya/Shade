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

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Point
import android.graphics.Rect
import android.os.Bundle
import android.os.Looper
import android.os.Process
import android.text.Selection
import android.text.SpannableStringBuilder
import android.util.AttributeSet
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import androidx.annotation.StringRes
import androidx.dynamicanimation.animation.DynamicAnimation
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.android.launcher3.DeviceProfile
import com.android.launcher3.DeviceProfile.OnDeviceProfileChangeListener
import com.android.launcher3.DragSource
import com.android.launcher3.DropTarget.DragObject
import com.android.launcher3.Insettable
import com.android.launcher3.InsettableFrameLayout
import com.android.launcher3.Launcher
import com.android.launcher3.LauncherState
import com.android.launcher3.R
import com.android.launcher3.Utilities
import com.android.launcher3.compat.AccessibilityManagerCompat
import com.android.launcher3.config.BaseFlags
import com.android.launcher3.keyboard.FocusedItemDecorator
import com.android.launcher3.testing.TestProtocol
import com.android.launcher3.util.ItemInfoMatcher
import com.android.launcher3.util.MultiValueAlpha
import com.android.launcher3.util.MultiValueAlpha.AlphaProperty
import com.android.launcher3.util.Themes
import com.android.launcher3.views.BottomUserEducationView
import com.android.launcher3.views.RecyclerViewFastScroller
import com.android.launcher3.views.SpringRelativeLayout

/**
 * The all apps view container.
 */
open class AllAppsContainerView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : SpringRelativeLayout(context, attrs, defStyleAttr), DragSource, Insettable,
    OnDeviceProfileChangeListener {

    private val mLauncher: Launcher = Launcher.getLauncher(context)
    private val mPersonalMatcher = ItemInfoMatcher.ofUser(Process.myUserHandle())
    private val mWorkMatcher = ItemInfoMatcher.not(mPersonalMatcher)
    private val mAllAppsStore = AllAppsStore()
    private val mAH: Array<AdapterHolder>

    private val mNavBarScrimPaint: Paint
    private var mNavBarScrimHeight = 0

    private lateinit var mSearchUiManager: SearchUiManager
    private lateinit var mSearchContainer: View
    private var mViewPager: AllAppsPagedView? = null
    private var mHeader: FloatingHeaderView? = null

    private val mSearchQueryBuilder: SpannableStringBuilder

    private var mUsingTabs = false
    private var mSearchModeWhileUsingTabs = false

    private var mTouchHandler: RecyclerViewFastScroller? = null
    private val mFastScrollerOffset = Point()

    private val mMultiValueAlpha: MultiValueAlpha

    init {
        mLauncher.addOnDeviceProfileChangeListener(this)

        mSearchQueryBuilder = SpannableStringBuilder()
        Selection.setSelection(mSearchQueryBuilder, 0)

        mAH = arrayOf(
            AdapterHolder(this, false /* isWork */),
            AdapterHolder(this, true /* isWork */))

        mNavBarScrimPaint = Paint()
        mNavBarScrimPaint.color = Themes.getAttrColor(context, R.attr.allAppsNavBarScrimColor)

        mAllAppsStore.addUpdateListener { onAppsUpdated() }

        addSpringView(R.id.all_apps_header)
        addSpringView(R.id.apps_list_view)
        addSpringView(R.id.all_apps_tabs_view_pager)

        mMultiValueAlpha = MultiValueAlpha(this, ALPHA_CHANNEL_COUNT)
    }

    val appsStore: AllAppsStore
        get() = mAllAppsStore

    fun getAlphaProperty(index: Int): AlphaProperty = mMultiValueAlpha.getProperty(index)

    public override fun setDampedScrollShift(shift: Float) {
        // Bound the shift amount to avoid content from drawing on top (Y-val) of the QSB.
        val maxShift = searchView.height / 2f
        super.setDampedScrollShift(Utilities.boundToRange(shift, -maxShift, maxShift))
    }

    override fun onDeviceProfileChanged(dp: DeviceProfile) {
        for (holder in mAH) {
            val rv = holder.recyclerView
            if (rv != null) {
                // Remove all views and clear the pool, while keeping the data same. After this
                // call, all the viewHolders will be recreated.
                rv.swapAdapter(rv.adapter, true)
                rv.recycledViewPool.clear()
            }
        }
        prefillIconPool()
    }

    private var mPrefillQueued = false

    /**
     * Baut die Icon-Zeilen der App-Liste schon vorab (jeweils wenige pro Leerlauf-Moment) und legt
     * sie in den Zwischenspeicher der Liste, damit das erste Öffnen der Schublade flüssiger ist.
     */
    private fun prefillIconPool() {
        if (mPrefillQueued) return
        mPrefillQueued = true
        Looper.myQueue().addIdleHandler {
            val holder = mAH[AdapterHolder.MAIN]
            val rv = holder.recyclerView
            val dp = mLauncher.deviceProfile
            if (rv == null || dp.allAppsCellHeightPx <= 0) {
                mPrefillQueued = false
                return@addIdleHandler false
            }
            val rows = dp.heightPx / dp.allAppsCellHeightPx + 1
            val target = minOf(rows * dp.inv.numAllAppsColumns, MAX_PREFILL)
            val pool = rv.recycledViewPool
            pool.setMaxRecycledViews(AllAppsGridAdapter.VIEW_TYPE_ICON, target)
            var created = 0
            while (created < PREFILL_PER_IDLE &&
                pool.getRecycledViewCount(AllAppsGridAdapter.VIEW_TYPE_ICON) < target) {
                pool.putRecycledView(
                    holder.adapter.createViewHolder(rv, AllAppsGridAdapter.VIEW_TYPE_ICON))
                created++
            }
            val more = pool.getRecycledViewCount(AllAppsGridAdapter.VIEW_TYPE_ICON) < target
            if (!more) mPrefillQueued = false
            more
        }
    }

    private fun onAppsUpdated() {
        if (BaseFlags.ALL_APPS_TABS_ENABLED) {
            var hasWorkApps = false
            for (app in mAllAppsStore.apps) {
                if (mWorkMatcher.matches(app, null)) {
                    hasWorkApps = true
                    break
                }
            }
            rebindAdapters(hasWorkApps && !apps.hasFilter())
        }
        prefillIconPool()
    }

    /**
     * Returns whether the view itself will handle the touch event or not.
     */
    fun shouldContainerScroll(ev: MotionEvent): Boolean {
        // IF the MotionEvent is inside the search box, and the container keeps on receiving
        // touch input, container should move down.
        if (mLauncher.dragLayer.isEventOverView(mSearchContainer, ev)) {
            return true
        }
        val rv = activeRecyclerView ?: return true
        if (rv.scrollbar.thumbOffsetY >= 0 &&
            mLauncher.dragLayer.isEventOverView(rv.scrollbar, ev)) {
            return false
        }
        return rv.shouldContainerScroll(ev, mLauncher.dragLayer)
    }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        // The AllAppsContainerView houses the QSB and is hence visible from the Workspace
        // Overview states. We shouldn't intercept for the scrubber in these cases.
        if (!mLauncher.isInState(LauncherState.ALL_APPS)) return false

        if (ev.action == MotionEvent.ACTION_DOWN) {
            val rv = activeRecyclerView
            mTouchHandler = if (rv != null &&
                rv.scrollbar.isHitInParent(ev.x, ev.y, mFastScrollerOffset)) {
                rv.scrollbar
            } else {
                null
            }
        }
        return mTouchHandler?.handleTouchEvent(ev, mFastScrollerOffset) ?: false
    }

    override fun onTouchEvent(ev: MotionEvent): Boolean {
        val touchHandler = mTouchHandler ?: return false
        touchHandler.handleTouchEvent(ev, mFastScrollerOffset)
        return true
    }

    val description: String
        get() {
            @StringRes val descriptionRes: Int = if (mUsingTabs) {
                if (mViewPager!!.nextPage == 0) R.string.all_apps_button_personal_label
                else R.string.all_apps_button_work_label
            } else {
                R.string.all_apps_button_label
            }
            return context.getString(descriptionRes)
        }

    val activeRecyclerView: AllAppsRecyclerView?
        get() = if (!mUsingTabs || mViewPager!!.nextPage == 0) {
            mAH[AdapterHolder.MAIN].recyclerView
        } else {
            mAH[AdapterHolder.WORK].recyclerView
        }

    /**
     * Resets the state of AllApps.
     */
    fun reset(animate: Boolean) {
        resetScroll(animate)

        // Reset the search bar and base recycler view after transitioning home
        mSearchUiManager.resetSearch()
    }

    private fun resetScroll(animate: Boolean) {
        for (holder in mAH) {
            holder.recyclerView?.scrollToTop()
        }
        if (isHeaderVisible) {
            mHeader!!.reset(animate)
        }
    }

    override fun onFinishInflate() {
        super.onFinishInflate()

        // This is a focus listener that proxies focus from a view into the list view.  This is to
        // work around the search box from getting first focus and showing the cursor.
        setOnFocusChangeListener { _, hasFocus ->
            if (hasFocus) {
                activeRecyclerView?.requestFocus()
            }
        }

        mHeader = findViewById(R.id.all_apps_header)
        rebindAdapters(mUsingTabs, true /* force */)

        mSearchContainer = findViewById(R.id.search_container_all_apps)
        mSearchUiManager = mSearchContainer as SearchUiManager
        mSearchUiManager.initialize(this)
    }

    val searchUiManager: SearchUiManager
        get() = mSearchUiManager

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        mSearchUiManager.preDispatchKeyEvent(event)
        return super.dispatchKeyEvent(event)
    }

    override fun onDropCompleted(target: View?, d: DragObject, success: Boolean) {}

    override fun setInsets(insets: Rect) {
        val grid = mLauncher.deviceProfile
        val leftRightPadding = grid.desiredWorkspaceLeftRightMarginPx +
                grid.cellLayoutPaddingLeftRightPx

        for (holder in mAH) {
            holder.adapter.setAppsPerRow(grid.inv.numAllAppsColumns)
            holder.padding.bottom = insets.bottom
            holder.padding.left = leftRightPadding
            holder.padding.right = leftRightPadding
            holder.applyPadding()
        }

        val mlp = layoutParams as MarginLayoutParams
        if (grid.isVerticalBarLayout) {
            mlp.leftMargin = insets.left
            mlp.rightMargin = insets.right
            setPadding(grid.workspacePadding.left, 0, grid.workspacePadding.right, 0)
        } else {
            mlp.leftMargin = 0
            mlp.rightMargin = 0
            setPadding(0, 0, 0, 0)
        }
        layoutParams = mlp

        InsettableFrameLayout.dispatchInsets(this, insets)
        mLauncher.allAppsController
            .setScrollRangeDelta(mSearchUiManager.getScrollRangeDelta(insets))
    }

    override fun dispatchApplyWindowInsets(insets: WindowInsets): WindowInsets {
        mNavBarScrimHeight = insets.getInsets(WindowInsets.Type.tappableElement()).bottom
        return super.dispatchApplyWindowInsets(insets)
    }

    override fun dispatchDraw(canvas: Canvas) {
        super.dispatchDraw(canvas)

        if (mNavBarScrimHeight > 0) {
            canvas.drawRect(0f, (height - mNavBarScrimHeight).toFloat(), width.toFloat(),
                height.toFloat(), mNavBarScrimPaint)
        }
    }

    override fun getCanvasClipTopForOverscroll(): Int {
        // Do not clip if the QSB is attached to the spring, otherwise the QSB will get clipped.
        return if (mSpringViews.get(searchView.id)) 0 else mHeader!!.top
    }

    private fun rebindAdapters(showTabs: Boolean, force: Boolean = false) {
        if (showTabs == mUsingTabs && !force) {
            return
        }
        replaceRVContainer(showTabs)
        mUsingTabs = showTabs

        mAllAppsStore.unregisterIconContainer(mAH[AdapterHolder.MAIN].recyclerView)
        mAllAppsStore.unregisterIconContainer(mAH[AdapterHolder.WORK].recyclerView)

        if (mUsingTabs) {
            val viewPager = mViewPager!!
            mAH[AdapterHolder.MAIN].setup(viewPager.getChildAt(0), mPersonalMatcher)
            mAH[AdapterHolder.WORK].setup(viewPager.getChildAt(1), mWorkMatcher)
            onTabChanged(viewPager.nextPage)
            viewPager.pageIndicator?.resetIndicatorPosition()
        } else {
            mAH[AdapterHolder.MAIN].setup(findViewById(R.id.apps_list_view), null)
            mAH[AdapterHolder.WORK].recyclerView = null
        }
        setupHeader()

        mAllAppsStore.registerIconContainer(mAH[AdapterHolder.MAIN].recyclerView)
        mAllAppsStore.registerIconContainer(mAH[AdapterHolder.WORK].recyclerView)
    }

    private fun replaceRVContainer(showTabs: Boolean) {
        for (holder in mAH) {
            holder.recyclerView?.layoutManager = null
        }
        val oldView = recyclerViewContainer
        val index = indexOfChild(oldView)
        removeView(oldView)
        val layout = if (showTabs) R.layout.all_apps_tabs else R.layout.all_apps_rv_layout
        val newView = LayoutInflater.from(context).inflate(layout, this, false)
        addView(newView, index)
        if (showTabs) {
            val viewPager = newView as AllAppsPagedView
            mViewPager = viewPager
            viewPager.initParentViews(this)
            viewPager.pageIndicator?.setContainerView(this)

            // Move alpha from recycler view to view pager.
            viewPager.alpha = activeRecyclerView!!.alpha
            activeRecyclerView!!.alpha = 1f
        } else {
            mViewPager = null
        }
    }

    val recyclerViewContainer: View?
        get() = mViewPager ?: findViewById(R.id.apps_list_view)

    fun onTabChanged(pos: Int) {
        mHeader!!.setMainActive(pos == 0)
        resetScroll(true /* animate */)
        val rv = mAH[pos].recyclerView
        if (rv != null) {
            rv.bindFastScrollbar()

            findViewById<View>(R.id.tab_personal)
                .setOnClickListener { mViewPager!!.snapToPage(AdapterHolder.MAIN) }
            findViewById<View>(R.id.tab_work)
                .setOnClickListener { mViewPager!!.snapToPage(AdapterHolder.WORK) }
        }
        if (pos == AdapterHolder.WORK) {
            BottomUserEducationView.showIfNeeded(mLauncher)
        }
    }

    // Used by tests only
    private fun isDescendantViewVisible(viewId: Int): Boolean {
        val view = findViewById<View>(viewId) ?: return false

        if (!view.isShown) return false

        return view.getGlobalVisibleRect(Rect())
    }

    // Used by tests only
    val isPersonalTabVisible: Boolean
        get() = isDescendantViewVisible(R.id.tab_personal)

    // Used by tests only
    val isWorkTabVisible: Boolean
        get() = isDescendantViewVisible(R.id.tab_work)

    val apps: AlphabeticalAppsList
        get() = mAH[AdapterHolder.MAIN].appsList

    val floatingHeaderView: FloatingHeaderView
        get() = mHeader!!

    val searchView: View
        get() = mSearchContainer

    val contentView: View?
        get() = mViewPager ?: activeRecyclerView

    val scrollBar: RecyclerViewFastScroller?
        get() = activeRecyclerView?.scrollbarOrNull

    open fun setupHeader() {
        val header = mHeader!!
        header.visibility = View.VISIBLE
        header.setup(mAH, mAH[AdapterHolder.WORK].recyclerView == null)

        val padding = header.maxTranslation
        for (holder in mAH) {
            holder.padding.top = padding
            holder.applyPadding()
        }
    }

    fun setLastSearchQuery(query: String?) {
        for (holder in mAH) {
            holder.adapter.setLastSearchQuery(query)
        }
        if (mUsingTabs) {
            mSearchModeWhileUsingTabs = true
            rebindAdapters(false) // hide tabs
        }
    }

    fun onClearSearchResult() {
        if (mSearchModeWhileUsingTabs) {
            rebindAdapters(true) // show tabs
            mSearchModeWhileUsingTabs = false
        }
    }

    fun onSearchResultsChanged() {
        for (holder in mAH) {
            holder.recyclerView?.onSearchResultsChanged()
        }
    }

    fun setRecyclerViewVerticalFadingEdgeEnabled(enabled: Boolean) {
        for (holder in mAH) {
            holder.applyVerticalFadingEdgeEnabled(enabled)
        }
    }

    fun addElevationController(scrollListener: RecyclerView.OnScrollListener) {
        if (!mUsingTabs) {
            mAH[AdapterHolder.MAIN].recyclerView!!.addOnScrollListener(scrollListener)
        }
    }

    val isHeaderVisible: Boolean
        get() = mHeader != null && mHeader!!.visibility == View.VISIBLE

    fun onScrollUpEnd() {
        highlightWorkTabIfNecessary()
    }

    fun highlightWorkTabIfNecessary() {
        if (mUsingTabs) {
            findViewById<PersonalWorkSlidingTabStrip>(R.id.tabs).highlightWorkTabIfNecessary()
        }
    }

    /**
     * Adds an update listener to {@param animator} that adds springs to the animation.
     */
    fun addSpringFromFlingUpdateListener(animator: ValueAnimator, velocity: Float) {
        animator.addUpdateListener(object : ValueAnimator.AnimatorUpdateListener {
            var shouldSpring = true

            override fun onAnimationUpdate(valueAnimator: ValueAnimator) {
                if (shouldSpring &&
                    valueAnimator.animatedFraction >= FLING_ANIMATION_THRESHOLD) {
                    val searchViewId = searchView.id
                    addSpringView(searchViewId)

                    finishWithShiftAndVelocity(1f, velocity * FLING_VELOCITY_MULTIPLIER,
                        DynamicAnimation.OnAnimationEndListener { _, _, _, _ ->
                            removeSpringView(searchViewId)
                        })

                    shouldSpring = false
                }
            }
        })
    }

    override fun getDrawingRect(outRect: Rect) {
        super.getDrawingRect(outRect)
        outRect.offset(0, translationY.toInt())
    }

    class AdapterHolder internal constructor(
        private val mContainer: AllAppsContainerView,
        isWork: Boolean
    ) {
        @JvmField
        val adapter: AllAppsGridAdapter
        val layoutManager: LinearLayoutManager
        val appsList: AlphabeticalAppsList =
            AlphabeticalAppsList(mContainer.mLauncher, mContainer.mAllAppsStore, isWork)
        val padding = Rect()
        var recyclerView: AllAppsRecyclerView? = null
        var verticalFadingEdge = false

        init {
            adapter = AllAppsGridAdapter(mContainer.mLauncher, appsList)
            appsList.setAdapter(adapter)
            layoutManager = adapter.layoutManager
        }

        fun setup(rv: View, matcher: ItemInfoMatcher?) {
            appsList.updateItemFilter(matcher)
            val recyclerView = rv as AllAppsRecyclerView
            this.recyclerView = recyclerView
            recyclerView.edgeEffectFactory = mContainer.createEdgeEffectFactory()
            recyclerView.setApps(appsList, mContainer.mUsingTabs)
            recyclerView.layoutManager = layoutManager
            recyclerView.adapter = adapter
            recyclerView.setHasFixedSize(true)
            // No animations will occur when changes occur to the items in this RecyclerView.
            recyclerView.itemAnimator = null
            val focusedItemDecorator = FocusedItemDecorator(recyclerView)
            recyclerView.addItemDecoration(focusedItemDecorator)
            adapter.setIconFocusListener(focusedItemDecorator.focusListener)
            applyVerticalFadingEdgeEnabled(verticalFadingEdge)
            applyPadding()
        }

        fun applyPadding() {
            recyclerView?.setPadding(padding.left, padding.top, padding.right, padding.bottom)
        }

        fun applyVerticalFadingEdgeEnabled(enabled: Boolean) {
            verticalFadingEdge = enabled
            mContainer.mAH[MAIN].recyclerView!!.isVerticalFadingEdgeEnabled =
                !mContainer.mUsingTabs && verticalFadingEdge
        }

        companion object {
            const val MAIN = 0
            const val WORK = 1
        }
    }

    override fun performAccessibilityAction(action: Int, arguments: Bundle?): Boolean {
        if (arguments != null && AccessibilityManagerCompat.processTestRequest(
                mLauncher, TestProtocol.GET_SCROLL_MESSAGE, action, arguments
            ) { response ->
                response.putInt(TestProtocol.SCROLL_Y_FIELD,
                    activeRecyclerView!!.getCurrentScrollY())
            }) {
            return true
        }

        return super.performAccessibilityAction(action, arguments)
    }

    companion object {
        private const val FLING_VELOCITY_MULTIPLIER = 135f
        // Starts the springs after at least 55% of the animation has passed.
        private const val FLING_ANIMATION_THRESHOLD = 0.55f
        private const val ALPHA_CHANNEL_COUNT = 2
        private const val MAX_PREFILL = 40
        private const val PREFILL_PER_IDLE = 4
    }
}
