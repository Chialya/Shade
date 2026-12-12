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

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Point
import android.graphics.Rect
import android.util.ArrayMap
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.Interpolator
import android.widget.LinearLayout
import androidx.recyclerview.widget.RecyclerView
import com.android.launcher3.Insettable
import com.android.launcher3.Launcher
import com.android.launcher3.R
import com.android.launcher3.anim.PropertySetter
import com.android.launcher3.uioverrides.plugins.PluginManagerWrapper
import com.android.systemui.plugins.AllAppsRow
import com.android.systemui.plugins.AllAppsRow.OnHeightUpdatedListener
import com.android.systemui.plugins.PluginListener
import kotlin.math.abs
import kotlin.math.max

open class FloatingHeaderView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : LinearLayout(context, attrs), ValueAnimator.AnimatorUpdateListener,
    PluginListener<AllAppsRow>, Insettable, OnHeightUpdatedListener {

    private val mClip = Rect(0, 0, Int.MAX_VALUE, Int.MAX_VALUE)
    private val mAnimator: ValueAnimator = ValueAnimator.ofInt(0, 0)
    private val mTempOffset = Point()
    private val mOnScrollListener: RecyclerView.OnScrollListener =
        object : RecyclerView.OnScrollListener() {
            override fun onScrollStateChanged(recyclerView: RecyclerView, newState: Int) {}

            override fun onScrolled(rv: RecyclerView, dx: Int, dy: Int) {
                if (rv !== mCurrentRV) {
                    return
                }

                if (mAnimator.isStarted) {
                    mAnimator.cancel()
                }

                val current = -mCurrentRV!!.getCurrentScrollY()
                moved(current)
                applyVerticalMove()
            }
        }

    private val mHeaderTopPadding: Int = context.resources
        .getDimensionPixelSize(R.dimen.all_apps_header_top_padding)

    protected val mPluginRows: MutableMap<AllAppsRow, PluginHeaderRow> = ArrayMap()

    protected lateinit var mTabLayout: ViewGroup
    private var mMainRV: AllAppsRecyclerView? = null
    private var mWorkRV: AllAppsRecyclerView? = null
    private var mCurrentRV: AllAppsRecyclerView? = null
    private var mParent: ViewGroup? = null
    private var mHeaderCollapsed = false
    private var mSnappedScrolledY = 0
    private var mTranslationY = 0

    private var mAllowTouchForwarding = false
    private var mForwardToRecyclerView = false

    protected var mTabsHidden = false
    protected var mMaxTranslation = 0
    private var mMainRVActive = true

    private var mCollapsed = false

    // This is initialized once during inflation and stays constant after that. Fixed views
    // cannot be added or removed dynamically.
    private var mFixedRows: Array<FloatingHeaderRow> = FloatingHeaderRow.NO_ROWS

    // Array of all fixed rows and plugin rows. This is initialized every time a plugin is
    // enabled or disabled, and represent the current set of all rows.
    private var mAllRows: Array<FloatingHeaderRow> = FloatingHeaderRow.NO_ROWS

    override fun onFinishInflate() {
        super.onFinishInflate()
        mTabLayout = findViewById(R.id.tabs)

        // Find all floating header rows.
        val rows = ArrayList<FloatingHeaderRow>()
        val count = childCount
        for (i in 0 until count) {
            val child = getChildAt(i)
            if (child is FloatingHeaderRow) {
                rows.add(child)
            }
        }
        mFixedRows = rows.toTypedArray()
        mAllRows = mFixedRows
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        PluginManagerWrapper.INSTANCE.get(context).addPluginListener(this,
            AllAppsRow::class.java, true /* allowMultiple */)
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        PluginManagerWrapper.INSTANCE.get(context).removePluginListener(this)
    }

    private fun recreateAllRowsArray() {
        val pluginCount = mPluginRows.size
        mAllRows = if (pluginCount == 0) {
            mFixedRows
        } else {
            val rows = ArrayList<FloatingHeaderRow>(mFixedRows.size + pluginCount)
            rows.addAll(mFixedRows)
            rows.addAll(mPluginRows.values)
            rows.toTypedArray()
        }
    }

    override fun onPluginConnected(allAppsRowPlugin: AllAppsRow, context: Context) {
        val headerRow = PluginHeaderRow(allAppsRowPlugin, this)
        addView(headerRow.mView, indexOfChild(mTabLayout))
        mPluginRows[allAppsRowPlugin] = headerRow
        recreateAllRowsArray()
        allAppsRowPlugin.setOnHeightUpdatedListener(this)
    }

    override fun onHeightUpdated() {
        val oldMaxHeight = mMaxTranslation
        updateExpectedHeight()

        if (mMaxTranslation != oldMaxHeight) {
            val parent = parent as AllAppsContainerView?
            parent?.setupHeader()
        }
    }

    override fun onPluginDisconnected(plugin: AllAppsRow) {
        val row = mPluginRows[plugin]
        removeView(row!!.mView)
        mPluginRows.remove(plugin)
        recreateAllRowsArray()
        onHeightUpdated()
    }

    fun setup(mAH: Array<AllAppsContainerView.AdapterHolder>, tabsHidden: Boolean) {
        for (row in mAllRows) {
            row.setup(this, mAllRows, tabsHidden)
        }
        updateExpectedHeight()

        mTabsHidden = tabsHidden
        mTabLayout.visibility = if (tabsHidden) View.GONE else View.VISIBLE
        mMainRV = setupRV(mMainRV, mAH[AllAppsContainerView.AdapterHolder.MAIN].recyclerView)
        mWorkRV = setupRV(mWorkRV, mAH[AllAppsContainerView.AdapterHolder.WORK].recyclerView)
        mParent = mMainRV!!.parent as ViewGroup
        setMainActive(mMainRVActive || mWorkRV == null)
        reset(false)
    }

    private fun setupRV(old: AllAppsRecyclerView?,
            updated: AllAppsRecyclerView?): AllAppsRecyclerView? {
        if (old !== updated && updated != null) {
            updated.addOnScrollListener(mOnScrollListener)
        }
        return updated
    }

    private fun updateExpectedHeight() {
        mMaxTranslation = 0
        if (mCollapsed) {
            return
        }
        for (row in mAllRows) {
            mMaxTranslation += row.getExpectedHeight()
        }
    }

    fun setMainActive(active: Boolean) {
        mCurrentRV = if (active) mMainRV else mWorkRV
        mMainRVActive = active
    }

    val maxTranslation: Int
        get() = if (mMaxTranslation == 0 && mTabsHidden) {
            resources.getDimensionPixelSize(R.dimen.all_apps_search_bar_bottom_padding)
        } else if (mMaxTranslation > 0 && mTabsHidden) {
            mMaxTranslation + paddingTop
        } else {
            mMaxTranslation
        }

    private fun canSnapAt(currentScrollY: Int): Boolean {
        return abs(currentScrollY) <= mMaxTranslation
    }

    private fun moved(currentScrollY: Int) {
        if (mHeaderCollapsed) {
            if (currentScrollY <= mSnappedScrolledY) {
                if (canSnapAt(currentScrollY)) {
                    mSnappedScrolledY = currentScrollY
                }
            } else {
                mHeaderCollapsed = false
            }
            mTranslationY = currentScrollY
        } else {
            mTranslationY = currentScrollY - mSnappedScrolledY - mMaxTranslation

            // update state vars
            if (mTranslationY >= 0) { // expanded: must not move down further
                mTranslationY = 0
                mSnappedScrolledY = currentScrollY - mMaxTranslation
            } else if (mTranslationY <= -mMaxTranslation) { // hide or stay hidden
                mHeaderCollapsed = true
                mSnappedScrolledY = -mMaxTranslation
            }
        }
    }

    protected open fun applyVerticalMove() {
        val uncappedTranslationY = mTranslationY
        mTranslationY = max(mTranslationY, -mMaxTranslation)

        if (mCollapsed || uncappedTranslationY < mTranslationY - mHeaderTopPadding) {
            // we hide it completely if already capped (for opening search anim)
            for (row in mAllRows) {
                row.setVerticalScroll(0, true /* isScrolledOut */)
            }
        } else {
            for (row in mAllRows) {
                row.setVerticalScroll(uncappedTranslationY, false /* isScrolledOut */)
            }
        }

        mTabLayout.translationY = mTranslationY.toFloat()
        mClip.top = mMaxTranslation + mTranslationY
        // clipping on a draw might cause additional redraw
        mMainRV!!.clipBounds = mClip
        mWorkRV?.clipBounds = mClip
    }

    /**
     * Hides all the floating rows
     */
    fun setCollapsed(collapse: Boolean) {
        if (mCollapsed == collapse) return

        mCollapsed = collapse
        onHeightUpdated()
    }

    fun reset(animate: Boolean) {
        if (mAnimator.isStarted) {
            mAnimator.cancel()
        }
        if (animate) {
            mAnimator.setIntValues(mTranslationY, 0)
            mAnimator.addUpdateListener(this)
            mAnimator.duration = 150
            mAnimator.start()
        } else {
            mTranslationY = 0
            applyVerticalMove()
        }
        mHeaderCollapsed = false
        mSnappedScrolledY = -mMaxTranslation
        mCurrentRV!!.scrollToTop()
    }

    val isExpanded: Boolean
        get() = !mHeaderCollapsed

    override fun onAnimationUpdate(animation: ValueAnimator) {
        mTranslationY = animation.animatedValue as Int
        applyVerticalMove()
    }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        if (!mAllowTouchForwarding) {
            mForwardToRecyclerView = false
            return super.onInterceptTouchEvent(ev)
        }
        calcOffset(mTempOffset)
        ev.offsetLocation(mTempOffset.x.toFloat(), mTempOffset.y.toFloat())
        mForwardToRecyclerView = mCurrentRV!!.onInterceptTouchEvent(ev)
        ev.offsetLocation(-mTempOffset.x.toFloat(), -mTempOffset.y.toFloat())
        return mForwardToRecyclerView || super.onInterceptTouchEvent(ev)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        return if (mForwardToRecyclerView) {
            // take this view's and parent view's (view pager) location into account
            calcOffset(mTempOffset)
            event.offsetLocation(mTempOffset.x.toFloat(), mTempOffset.y.toFloat())
            try {
                mCurrentRV!!.onTouchEvent(event)
            } finally {
                event.offsetLocation(-mTempOffset.x.toFloat(), -mTempOffset.y.toFloat())
            }
        } else {
            super.onTouchEvent(event)
        }
    }

    private fun calcOffset(p: Point) {
        p.x = left - mCurrentRV!!.left - mParent!!.left
        p.y = top - mCurrentRV!!.top - mParent!!.top
    }

    fun setContentVisibility(hasHeader: Boolean, hasAllAppsContent: Boolean,
            setter: PropertySetter, headerFade: Interpolator?, allAppsFade: Interpolator?) {
        for (row in mAllRows) {
            row.setContentVisibility(hasHeader, hasAllAppsContent, setter, headerFade, allAppsFade)
        }

        allowTouchForwarding(hasAllAppsContent)
        setter.setFloat(mTabLayout, ALPHA, if (hasAllAppsContent) 1f else 0f, headerFade)
    }

    protected open fun allowTouchForwarding(allow: Boolean) {
        mAllowTouchForwarding = allow
    }

    fun hasVisibleContent(): Boolean {
        for (row in mAllRows) {
            if (row.hasVisibleContent()) {
                return true
            }
        }
        return false
    }

    override fun hasOverlappingRendering(): Boolean = false

    override fun setInsets(insets: Rect) {
        val grid = Launcher.getLauncher(context).deviceProfile
        for (row in mAllRows) {
            row.setInsets(insets, grid)
        }
    }

    @Suppress("UNCHECKED_CAST")
    fun <T : FloatingHeaderRow> findFixedRowByType(type: Class<T>): T? {
        for (row in mAllRows) {
            if (row.getTypeClass() == type) {
                return row as T
            }
        }
        return null
    }
}
