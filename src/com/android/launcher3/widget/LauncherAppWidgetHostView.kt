/*
 * Copyright (C) 2009 The Android Open Source Project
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

import android.appwidget.AppWidgetProviderInfo
import android.content.Context
import android.content.res.Configuration
import android.graphics.PointF
import android.os.SystemClock
import android.util.SparseBooleanArray
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewDebug
import android.view.ViewGroup
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.AdapterView
import android.widget.Advanceable
import android.widget.RemoteViews
import com.android.launcher3.CheckLongPressHelper
import com.android.launcher3.ItemInfo
import com.android.launcher3.Launcher
import com.android.launcher3.LauncherAppWidgetInfo
import com.android.launcher3.LauncherAppWidgetProviderInfo
import com.android.launcher3.R
import com.android.launcher3.SimpleOnStylusPressListener
import com.android.launcher3.StylusEventHelper
import com.android.launcher3.Utilities
import com.android.launcher3.util.Executors
import com.android.launcher3.util.Themes
import com.android.launcher3.views.BaseDragLayer.TouchCompleteListener

open class LauncherAppWidgetHostView(context: Context) : NavigableAppWidgetHostView(context),
    TouchCompleteListener, View.OnLongClickListener {

    @JvmField
    protected val mInflater: LayoutInflater = LayoutInflater.from(context)

    private val mLongPressHelper: CheckLongPressHelper
    private val mStylusEventHelper: StylusEventHelper
    @JvmField
    protected val mLauncher: Launcher = Launcher.getLauncher(context)

    @field:ViewDebug.ExportedProperty(category = "launcher")
    private var mReinflateOnConfigChange = false

    private var mSlop = 0f

    private var mIsScrollable = false
    private var mIsAttachedToWindow = false
    private var mIsAutoAdvanceRegistered = false
    private var mAutoAdvanceRunnable: Runnable? = null

    /**
     * The scaleX and scaleY value such that the widget fits within its cellspans, scaleX = scaleY.
     */
    private var mScaleToFit = 1f

    /**
     * The translation values to center the widget within its cellspans.
     */
    private val mTranslationForCentering = PointF(0f, 0f)

    init {
        mLongPressHelper = CheckLongPressHelper(this, this)
        mStylusEventHelper = StylusEventHelper(SimpleOnStylusPressListener(this), this)
        accessibilityDelegate = mLauncher.accessibilityDelegate
        setBackgroundResource(R.drawable.widget_internal_focus_bg)

        setExecutor(Executors.THREAD_POOL_EXECUTOR)
        if (Themes.getAttrBoolean(mLauncher, R.attr.isWorkspaceDarkText)) {
            setOnLightBackground(true)
        }
    }

    override fun onLongClick(view: View): Boolean {
        if (mIsScrollable) {
            val dragLayer = Launcher.getLauncher(context).dragLayer
            dragLayer.requestDisallowInterceptTouchEvent(false)
        }
        view.performLongClick()
        return true
    }

    override fun getErrorView(): View =
        mInflater.inflate(R.layout.appwidget_error, this, false)

    override fun updateAppWidget(remoteViews: RemoteViews?) {
        super.updateAppWidget(remoteViews)

        // The provider info or the views might have changed.
        checkIfAutoAdvance()

        // It is possible that widgets can receive updates while launcher is not in the foreground.
        // Consequently, the widgets will be inflated for the orientation of the foreground activity
        // (framework issue). On resuming, we ensure that any widgets are inflated for the current
        // orientation.
        mReinflateOnConfigChange = !isSameOrientation()
    }

    private fun isSameOrientation(): Boolean =
        mLauncher.resources.configuration.orientation == mLauncher.orientation

    private fun checkScrollableRecursively(viewGroup: ViewGroup): Boolean {
        if (viewGroup is AdapterView<*>) {
            return true
        } else {
            for (i in 0 until viewGroup.childCount) {
                val child = viewGroup.getChildAt(i)
                if (child is ViewGroup) {
                    if (checkScrollableRecursively(child)) {
                        return true
                    }
                }
            }
        }
        return false
    }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        // Just in case the previous long press hasn't been cleared, we make sure to start fresh
        // on touch down.
        if (ev.action == MotionEvent.ACTION_DOWN) {
            mLongPressHelper.cancelLongPress()
        }

        // Consume any touch events for ourselves after longpress is triggered
        if (mLongPressHelper.hasPerformedLongPress()) {
            mLongPressHelper.cancelLongPress()
            return true
        }

        // Watch for longpress or stylus button press events at this level to
        // make sure users can always pick up this widget
        if (mStylusEventHelper.onMotionEvent(ev)) {
            mLongPressHelper.cancelLongPress()
            return true
        }

        when (ev.action) {
            MotionEvent.ACTION_DOWN -> {
                val dragLayer = Launcher.getLauncher(context).dragLayer

                if (mIsScrollable) {
                    dragLayer.requestDisallowInterceptTouchEvent(true)
                }
                if (!mStylusEventHelper.inStylusButtonPressed()) {
                    mLongPressHelper.postCheckForLongPress()
                }
                dragLayer.setTouchCompleteListener(this)
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> mLongPressHelper.cancelLongPress()
            MotionEvent.ACTION_MOVE -> if (!Utilities.pointInView(this, ev.x, ev.y, mSlop)) {
                mLongPressHelper.cancelLongPress()
            }
        }

        // Otherwise continue letting touch events fall through to children
        return false
    }

    override fun onTouchEvent(ev: MotionEvent): Boolean {
        // If the widget does not handle touch, then cancel
        // long press when we release the touch
        when (ev.action) {
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> mLongPressHelper.cancelLongPress()
            MotionEvent.ACTION_MOVE -> if (!Utilities.pointInView(this, ev.x, ev.y, mSlop)) {
                mLongPressHelper.cancelLongPress()
            }
        }
        // We want to keep receiving though events to be able to cancel long press on ACTION_UP
        return true
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        mSlop = ViewConfiguration.get(context).scaledTouchSlop.toFloat()

        mIsAttachedToWindow = true
        checkIfAutoAdvance()
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()

        // We can't directly use isAttachedToWindow() here, as this is called before the internal
        // state is updated. So isAttachedToWindow() will return true until next frame.
        mIsAttachedToWindow = false
        checkIfAutoAdvance()
    }

    override fun cancelLongPress() {
        super.cancelLongPress()
        mLongPressHelper.cancelLongPress()
    }

    override fun getAppWidgetInfo(): AppWidgetProviderInfo? {
        val info = super.getAppWidgetInfo()
        if (info != null && info !is LauncherAppWidgetProviderInfo) {
            throw IllegalStateException("Launcher widget must have" +
                    " LauncherAppWidgetProviderInfo")
        }
        return info
    }

    override fun onTouchComplete() {
        if (!mLongPressHelper.hasPerformedLongPress()) {
            // If a long press has been performed, we don't want to clear the record of that since
            // we still may be receiving a touch up which we want to intercept
            mLongPressHelper.cancelLongPress()
        }
    }

    fun switchToErrorView() {
        // Update the widget with 0 Layout id, to reset the view to error view.
        updateAppWidget(RemoteViews(appWidgetInfo!!.provider.packageName, 0))
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        try {
            super.onLayout(changed, left, top, right, bottom)
        } catch (e: RuntimeException) {
            post { switchToErrorView() }
        }

        mIsScrollable = checkScrollableRecursively(this)
    }

    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        info.className = javaClass.name
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        maybeRegisterAutoAdvance()
    }

    private fun checkIfAutoAdvance() {
        var isAutoAdvance = false
        val target = getAdvanceable()
        if (target != null) {
            isAutoAdvance = true
            target.fyiWillBeAdvancedByHostKThx()
        }

        val wasAutoAdvance = sAutoAdvanceWidgetIds.indexOfKey(appWidgetId) >= 0
        if (isAutoAdvance != wasAutoAdvance) {
            if (isAutoAdvance) {
                sAutoAdvanceWidgetIds.put(appWidgetId, true)
            } else {
                sAutoAdvanceWidgetIds.delete(appWidgetId)
            }
            maybeRegisterAutoAdvance()
        }
    }

    private fun getAdvanceable(): Advanceable? {
        val info = appWidgetInfo
        if (info == null || info.autoAdvanceViewId == NO_ID || !mIsAttachedToWindow) {
            return null
        }
        val v = findViewById<View>(info.autoAdvanceViewId)
        return v as? Advanceable
    }

    private fun maybeRegisterAutoAdvance() {
        val handler = handler
        val shouldRegisterAutoAdvance = windowVisibility == VISIBLE && handler != null &&
                (sAutoAdvanceWidgetIds.indexOfKey(appWidgetId) >= 0)
        if (shouldRegisterAutoAdvance != mIsAutoAdvanceRegistered) {
            mIsAutoAdvanceRegistered = shouldRegisterAutoAdvance
            var runnable = mAutoAdvanceRunnable
            if (runnable == null) {
                runnable = Runnable { runAutoAdvance() }
                mAutoAdvanceRunnable = runnable
            }

            handler!!.removeCallbacks(runnable)
            scheduleNextAdvance()
        }
    }

    private fun scheduleNextAdvance() {
        if (!mIsAutoAdvanceRegistered) {
            return
        }
        val now = SystemClock.uptimeMillis()
        val advanceTime = now + (ADVANCE_INTERVAL - (now % ADVANCE_INTERVAL)) +
                ADVANCE_STAGGER * sAutoAdvanceWidgetIds.indexOfKey(appWidgetId)
        handler?.postAtTime(mAutoAdvanceRunnable!!, advanceTime)
    }

    private fun runAutoAdvance() {
        getAdvanceable()?.advance()
        scheduleNextAdvance()
    }

    var scaleToFit: Float
        get() = mScaleToFit
        set(scale) {
            mScaleToFit = scale
            scaleX = scale
            scaleY = scale
        }

    fun setTranslationForCentering(x: Float, y: Float) {
        mTranslationForCentering.set(x, y)
        translationX = x
        translationY = y
    }

    val translationForCentering: PointF
        get() = mTranslationForCentering

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)

        // Only reinflate when the final configuration is same as the required configuration
        if (mReinflateOnConfigChange && isSameOrientation()) {
            mReinflateOnConfigChange = false
            reInflate()
        }
    }

    fun reInflate() {
        if (!isAttachedToWindow) {
            return
        }
        val info = tag as LauncherAppWidgetInfo
        // Remove and rebind the current widget (which was inflated in the wrong
        // orientation), but don't delete it from the database
        mLauncher.removeItem(this, info, false /* deleteFromDb */)
        mLauncher.bindAppWidget(info)
    }

    override fun shouldAllowDirectClick(): Boolean {
        val t = tag
        if (t is ItemInfo) {
            return t.spanX == 1 && t.spanY == 1
        }
        return false
    }

    private companion object {
        // Related to the auto-advancing of widgets
        const val ADVANCE_INTERVAL: Long = 20000
        const val ADVANCE_STAGGER: Long = 250

        // Maintains a list of widget ids which are supposed to be auto advanced.
        val sAutoAdvanceWidgetIds = SparseBooleanArray()
    }
}
