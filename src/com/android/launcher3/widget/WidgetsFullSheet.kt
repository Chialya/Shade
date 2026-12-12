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
package com.android.launcher3.widget

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.AnimatorSet
import android.animation.ObjectAnimator
import android.animation.PropertyValuesHolder
import android.content.Context
import android.graphics.Rect
import android.util.AttributeSet
import android.util.Pair
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.animation.AnimationUtils
import androidx.annotation.VisibleForTesting
import com.android.launcher3.Insettable
import com.android.launcher3.Launcher
import com.android.launcher3.LauncherAppState
import com.android.launcher3.LauncherAppWidgetHost.ProviderChangedListener
import com.android.launcher3.R
import com.android.launcher3.views.TopRoundedCornerView
import kotlin.math.max

/**
 * Popup for showing the full list of available widgets
 */
class WidgetsFullSheet @JvmOverloads constructor(
    context: Context, attrs: AttributeSet?, defStyleAttr: Int = 0
) : BaseWidgetSheet(context, attrs, defStyleAttr), Insettable, ProviderChangedListener {

    private val mInsets = Rect()

    private val mAdapter: WidgetsListAdapter

    private lateinit var mRecyclerView: WidgetsRecyclerView

    init {
        val apps = LauncherAppState.getInstance(context)
        mAdapter = WidgetsListAdapter(context,
            LayoutInflater.from(context), apps.widgetCache, apps.iconCache,
            this, this)
    }

    override fun onFinishInflate() {
        super.onFinishInflate()
        mContent = findViewById(R.id.container)

        mRecyclerView = findViewById(R.id.widgets_list_view)
        mRecyclerView.adapter = mAdapter
        mAdapter.setApplyBitmapDeferred(true, mRecyclerView)

        val springLayout = mContent as TopRoundedCornerView
        springLayout.addSpringView(R.id.widgets_list_view)
        mRecyclerView.edgeEffectFactory = springLayout.createEdgeEffectFactory()
        onWidgetsBound()
    }

    override fun getAccessibilityTarget(): Pair<View, String> =
        Pair.create<View, String>(mRecyclerView, context.getString(
            if (mIsOpen) R.string.widgets_list else R.string.widgets_list_closed))

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        mLauncher.appWidgetHost.addProviderChangeListener(this)
        notifyWidgetProvidersChanged()
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        mLauncher.appWidgetHost.removeProviderChangeListener(this)
    }

    override fun setInsets(insets: Rect) {
        mInsets.set(insets)

        mRecyclerView.setPadding(
            mRecyclerView.paddingLeft, mRecyclerView.paddingTop,
            mRecyclerView.paddingRight, insets.bottom)
        if (insets.bottom > 0) {
            setupNavBarColor()
        } else {
            clearNavBarColor()
        }

        (mContent as TopRoundedCornerView).setNavBarScrimHeight(mInsets.bottom)
        requestLayout()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val widthUsed: Int
        if (mInsets.bottom > 0) {
            widthUsed = 0
        } else {
            val padding = mLauncher.deviceProfile.workspacePadding
            widthUsed = max(padding.left + padding.right,
                2 * (mInsets.left + mInsets.right))
        }

        val heightUsed = mInsets.top + mLauncher.deviceProfile.edgeMarginPx
        measureChildWithMargins(mContent, widthMeasureSpec,
            widthUsed, heightMeasureSpec, heightUsed)
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec),
            MeasureSpec.getSize(heightMeasureSpec))
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val width = r - l
        val height = b - t

        // Content is laid out as center bottom aligned
        val contentWidth = mContent.measuredWidth
        val contentLeft = (width - contentWidth) / 2
        mContent.layout(contentLeft, height - mContent.measuredHeight,
            contentLeft + contentWidth, height)

        setTranslationShift(mTranslationShift)
    }

    override fun notifyWidgetProvidersChanged() {
        mLauncher.refreshAndBindWidgetsForPackageUser(null)
    }

    override fun onWidgetsBound() {
        mAdapter.setWidgets(mLauncher.popupDataProvider.getAllWidgets())
    }

    private fun showInternal(animate: Boolean) {
        attachToContainer()
        mIsOpen = true
        open(animate)
    }

    private fun open(animate: Boolean) {
        if (animate) {
            if (getPopupContainer().insets.bottom > 0) {
                mContent.alpha = 0f
                setTranslationShift(VERTICAL_START_POSITION)
            }
            mOpenCloseAnimator.setValues(
                PropertyValuesHolder.ofFloat(TRANSLATION_SHIFT, TRANSLATION_SHIFT_OPENED))
            mOpenCloseAnimator
                .setDuration(DEFAULT_OPEN_DURATION)
                .setInterpolator(AnimationUtils.loadInterpolator(
                    context, android.R.interpolator.linear_out_slow_in))
            mOpenCloseAnimator.addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    mRecyclerView.suppressLayout(false)
                    mAdapter.setApplyBitmapDeferred(false, mRecyclerView)
                    mOpenCloseAnimator.removeListener(this)
                }
            })
            post {
                mRecyclerView.suppressLayout(true)
                mOpenCloseAnimator.start()
                mContent.animate().alpha(1f).setDuration(FADE_IN_DURATION)
            }
        } else {
            setTranslationShift(TRANSLATION_SHIFT_OPENED)
            mAdapter.setApplyBitmapDeferred(false, mRecyclerView)
            post { announceAccessibilityChanges() }
        }
    }

    override fun handleClose(animate: Boolean) {
        handleClose(animate, DEFAULT_OPEN_DURATION)
    }

    override fun isOfType(type: Int): Boolean = (type and TYPE_WIDGETS_FULL_SHEET) != 0

    override fun onControllerInterceptTouchEvent(ev: MotionEvent): Boolean {
        // Disable swipe down when recycler view is scrolling
        if (ev.action == MotionEvent.ACTION_DOWN) {
            mNoIntercept = false
            val scroller = mRecyclerView.scrollbar
            if (scroller.thumbOffsetY >= 0 &&
                getPopupContainer().isEventOverView(scroller, ev)) {
                mNoIntercept = true
            } else if (getPopupContainer().isEventOverView(mContent, ev)) {
                mNoIntercept = !mRecyclerView.shouldContainerScroll(ev, getPopupContainer())
            }
        }
        return super.onControllerInterceptTouchEvent(ev)
    }

    override fun getElementsRowCount(): Int = mAdapter.itemCount

    override fun createHintCloseAnim(distanceToMove: Float): Animator? {
        val anim = AnimatorSet()
        anim.play(ObjectAnimator.ofFloat(mRecyclerView, TRANSLATION_Y, -distanceToMove))
        anim.play(ObjectAnimator.ofFloat(mRecyclerView, ALPHA, 0.5f))
        return anim
    }

    companion object {
        private const val DEFAULT_OPEN_DURATION = 267L
        private const val FADE_IN_DURATION = 150L
        private const val VERTICAL_START_POSITION = 0.3f

        @JvmStatic
        fun show(launcher: Launcher, animate: Boolean): WidgetsFullSheet {
            val sheet = launcher.layoutInflater
                .inflate(R.layout.widgets_full_sheet, launcher.dragLayer, false) as WidgetsFullSheet
            sheet.showInternal(animate)
            return sheet
        }

        @JvmStatic
        @VisibleForTesting
        fun getWidgetsView(launcher: Launcher): WidgetsRecyclerView =
            launcher.findViewById(R.id.widgets_list_view)
    }
}
