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

package com.android.launcher3.views

import android.animation.ObjectAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Point
import android.graphics.Rect
import android.graphics.RectF
import android.util.AttributeSet
import android.util.Property
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.android.launcher3.BaseRecyclerView
import com.android.launcher3.R
import com.android.launcher3.Utilities
import com.android.launcher3.graphics.FastScrollThumbDrawable
import com.android.launcher3.util.Themes

/**
 * The track and scrollbar that shows when you scroll the list.
 */
open class RecyclerViewFastScroller @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null, defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val mMinWidth: Int
    private val mMaxWidth: Int
    private val mThumbPadding: Int

    /** Keeps the last known scrolling delta/velocity along y-axis.  */
    private var mDy = 0
    private val mDeltaThreshold: Float

    private val mConfig: ViewConfiguration

    // Current width of the track
    private var mWidth: Int
    private var mWidthAnimator: ObjectAnimator? = null

    private val mThumbPaint: Paint
    val thumbHeight: Int
    private val mThumbBounds = RectF()
    private val mThumbDrawOffset = Point()

    private val mTrackPaint: Paint

    private var mLastTouchY = 0f
    var isDraggingThumb = false
        private set
    var isThumbDetached = false
        private set
    private val mCanThumbDetach: Boolean
    private var mIgnoreDragGesture = false

    // This is the offset from the top of the scrollbar when the user first starts touching.  To
    // prevent jumping, this offset is applied as the user scrolls.
    @JvmField
    protected var mTouchOffsetY = 0

    var thumbOffsetY = 0
        set(y) {
            if (field == y) {
                return
            }
            updatePopupY(y)
            field = y
            invalidate()
        }

    // Fast scroller popup
    private var mPopupView: TextView? = null
    private var mPopupVisible = false
    private var mPopupSectionName: String? = null

    @JvmField
    protected var mRv: BaseRecyclerView? = null
    private var mOnScrollListener: RecyclerView.OnScrollListener? = null

    private var mDownX = 0
    private var mDownY = 0
    private var mLastY = 0

    init {
        mTrackPaint = Paint()
        mTrackPaint.color = Themes.getAttrColor(context, android.R.attr.textColorPrimary)
        mTrackPaint.alpha = MAX_TRACK_ALPHA

        mThumbPaint = Paint()
        mThumbPaint.isAntiAlias = true
        mThumbPaint.color = Themes.getColorAccent(context)
        mThumbPaint.style = Paint.Style.FILL

        val res = resources
        mMinWidth = res.getDimensionPixelSize(R.dimen.fastscroll_track_min_width)
        mWidth = mMinWidth
        mMaxWidth = res.getDimensionPixelSize(R.dimen.fastscroll_track_max_width)

        mThumbPadding = res.getDimensionPixelSize(R.dimen.fastscroll_thumb_padding)
        thumbHeight = res.getDimensionPixelSize(R.dimen.fastscroll_thumb_height)

        mConfig = ViewConfiguration.get(context)
        mDeltaThreshold = res.displayMetrics.density * SCROLL_DELTA_THRESHOLD_DP

        val ta = context.obtainStyledAttributes(attrs, R.styleable.RecyclerViewFastScroller,
            defStyleAttr, 0)
        mCanThumbDetach = ta.getBoolean(R.styleable.RecyclerViewFastScroller_canThumbDetach, false)
        ta.recycle()
    }

    fun setRecyclerView(rv: BaseRecyclerView, popupView: TextView) {
        val oldRv = mRv
        val oldListener = mOnScrollListener
        if (oldRv != null && oldListener != null) {
            oldRv.removeOnScrollListener(oldListener)
        }
        mRv = rv

        val listener = object : RecyclerView.OnScrollListener() {
            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                mDy = dy

                // TODO(winsonc): If we want to animate the section heads while scrolling, we can
                //                initiate that here if the recycler view scroll state is not
                //                RecyclerView.SCROLL_STATE_IDLE.

                mRv!!.onUpdateScrollbar(dy)
            }
        }
        mOnScrollListener = listener
        rv.addOnScrollListener(listener)

        mPopupView = popupView
        popupView.background =
            FastScrollThumbDrawable(mThumbPaint, Utilities.isRtl(resources))
    }

    fun reattachThumbToScroll() {
        isThumbDetached = false
    }

    private fun setTrackWidth(width: Int) {
        if (mWidth == width) {
            return
        }
        mWidth = width
        invalidate()
    }

    /**
     * Handles the touch event and determines whether to show the fast scroller (or updates it if
     * it is already showing).
     */
    fun handleTouchEvent(ev: MotionEvent, offset: Point): Boolean {
        val rv = mRv!!
        val x = ev.x.toInt() - offset.x
        val y = ev.y.toInt() - offset.y
        when (ev.action) {
            MotionEvent.ACTION_DOWN -> {
                // Keep track of the down positions
                mDownX = x
                mDownY = y
                mLastY = y

                if (Math.abs(mDy) < mDeltaThreshold &&
                    rv.scrollState != RecyclerView.SCROLL_STATE_IDLE) {
                    // now the touch events are being passed to the {@link WidgetCell} until the
                    // touch sequence goes over the touch slop.
                    rv.stopScroll()
                }
                if (isNearThumb(x, y)) {
                    mTouchOffsetY = mDownY - thumbOffsetY
                } else if (rv.supportsFastScrolling() && isNearScrollBar(mDownX)) {
                    calcTouchOffsetAndPrepToFastScroll(mDownY, mLastY)
                    updateFastScrollSectionNameAndThumbOffset(mLastY, y)
                }
            }
            MotionEvent.ACTION_MOVE -> {
                mLastY = y

                // Check if we should start scrolling
                mIgnoreDragGesture = mIgnoreDragGesture or
                        (Math.abs(y - mDownY) > mConfig.scaledPagingTouchSlop)
                if (!isDraggingThumb && !mIgnoreDragGesture && rv.supportsFastScrolling() &&
                    isNearThumb(mDownX, mLastY)) {
                    calcTouchOffsetAndPrepToFastScroll(mDownY, mLastY)
                }
                if (isDraggingThumb) {
                    updateFastScrollSectionNameAndThumbOffset(mLastY, y)
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                rv.onFastScrollCompleted()
                mTouchOffsetY = 0
                mLastTouchY = 0f
                mIgnoreDragGesture = false
                if (isDraggingThumb) {
                    isDraggingThumb = false
                    animatePopupVisibility(false)
                    showActiveScrollbar(false)
                }
            }
        }
        return isDraggingThumb
    }

    private fun calcTouchOffsetAndPrepToFastScroll(downY: Int, lastY: Int) {
        isDraggingThumb = true
        if (mCanThumbDetach) {
            isThumbDetached = true
        }
        mTouchOffsetY += (lastY - downY)
        animatePopupVisibility(true)
        showActiveScrollbar(true)
    }

    private fun updateFastScrollSectionNameAndThumbOffset(lastY: Int, y: Int) {
        val rv = mRv!!
        // Update the fastscroller section name at this touch position
        val bottom = rv.getScrollbarTrackHeight() - thumbHeight
        val boundedY = Math.max(0, Math.min(bottom, y - mTouchOffsetY)).toFloat()
        val sectionName = rv.scrollToPositionAtProgress(boundedY / bottom)
        if (sectionName != mPopupSectionName) {
            mPopupSectionName = sectionName
            mPopupView!!.text = sectionName
        }
        animatePopupVisibility(!sectionName.isNullOrEmpty())
        mLastTouchY = boundedY
        thumbOffsetY = mLastTouchY.toInt()
    }

    public override fun onDraw(canvas: Canvas) {
        if (thumbOffsetY < 0) {
            return
        }
        val rv = mRv!!
        val saveCount = canvas.save()
        canvas.translate((width / 2).toFloat(), rv.getScrollBarTop().toFloat())
        mThumbDrawOffset.set(width / 2, rv.getScrollBarTop())
        // Draw the track
        var halfW = (mWidth / 2).toFloat()
        canvas.drawRoundRect(-halfW, 0f, halfW, rv.getScrollbarTrackHeight().toFloat(),
            mWidth.toFloat(), mWidth.toFloat(), mTrackPaint)

        canvas.translate(0f, thumbOffsetY.toFloat())
        mThumbDrawOffset.y += thumbOffsetY
        halfW += mThumbPadding
        val r = getScrollThumbRadius()
        mThumbBounds.set(-halfW, 0f, halfW, thumbHeight.toFloat())
        canvas.drawRoundRect(mThumbBounds, r, r, mThumbPaint)
        mThumbBounds.roundOut(SYSTEM_GESTURE_EXCLUSION_RECT[0])
        SYSTEM_GESTURE_EXCLUSION_RECT[0].offset(mThumbDrawOffset.x, mThumbDrawOffset.y)
        systemGestureExclusionRects = SYSTEM_GESTURE_EXCLUSION_RECT
        canvas.restoreToCount(saveCount)
    }

    private fun getScrollThumbRadius(): Float = (mWidth + mThumbPadding + mThumbPadding).toFloat()

    /**
     * Animates the width of the scrollbar.
     */
    private fun showActiveScrollbar(isScrolling: Boolean) {
        mWidthAnimator?.cancel()

        val animator = ObjectAnimator.ofInt(this, TRACK_WIDTH,
            if (isScrolling) mMaxWidth else mMinWidth)
        animator.duration = SCROLL_BAR_VIS_DURATION.toLong()
        animator.start()
        mWidthAnimator = animator
    }

    /**
     * Returns whether the specified point is inside the thumb bounds.
     */
    private fun isNearThumb(x: Int, y: Int): Boolean {
        val offset = y - thumbOffsetY

        return x >= 0 && x < width && offset >= 0 && offset <= thumbHeight
    }

    /**
     * Returns true if AllAppsTransitionController can handle vertical motion
     * beginning at this point.
     */
    fun shouldBlockIntercept(x: Int, y: Int): Boolean = isNearThumb(x, y)

    /**
     * Returns whether the specified x position is near the scroll bar.
     */
    fun isNearScrollBar(x: Int): Boolean =
        x >= (width - mMaxWidth) / 2 && x <= (width + mMaxWidth) / 2

    private fun animatePopupVisibility(visible: Boolean) {
        if (mPopupVisible != visible) {
            mPopupVisible = visible
            val popup = mPopupView!!
            popup.animate().cancel()
            popup.animate().alpha(if (visible) 1f else 0f)
                .setDuration(if (visible) 200L else 150L).start()
        }
    }

    private fun updatePopupY(lastTouchY: Int) {
        if (!mPopupVisible) {
            return
        }
        val rv = mRv!!
        val popup = mPopupView!!
        val height = popup.height
        // Aligns the rounded corner of the pop up with the top of the thumb.
        var top = rv.getScrollBarTop() + lastTouchY + (getScrollThumbRadius() / 2f) - (height / 2f)
        top = Utilities.boundToRange(top, 0f,
            (getTop() + rv.getScrollBarTop() + rv.getScrollbarTrackHeight() - height).toFloat())
        popup.translationY = top
    }

    fun isHitInParent(x: Float, y: Float, outOffset: Point?): Boolean {
        if (thumbOffsetY < 0) {
            return false
        }
        getHitRect(sTempRect)
        sTempRect.top += mRv!!.getScrollBarTop()
        outOffset?.set(sTempRect.left, sTempRect.top)
        return sTempRect.contains(x.toInt(), y.toInt())
    }

    override fun hasOverlappingRendering(): Boolean {
        // There is actually some overlap between the track and the thumb. But since the track
        // alpha is so low, it does not matter.
        return false
    }

    private companion object {
        const val SCROLL_DELTA_THRESHOLD_DP = 4
        val sTempRect = Rect()

        val TRACK_WIDTH: Property<RecyclerViewFastScroller, Int> =
            object : Property<RecyclerViewFastScroller, Int>(Int::class.java, "width") {
                override fun get(scrollBar: RecyclerViewFastScroller): Int = scrollBar.mWidth

                override fun set(scrollBar: RecyclerViewFastScroller, value: Int) {
                    scrollBar.setTrackWidth(value)
                }
            }

        const val MAX_TRACK_ALPHA = 30
        const val SCROLL_BAR_VIS_DURATION = 150
        const val FAST_SCROLL_OVERLAY_Y_OFFSET_FACTOR = 0.75f

        val SYSTEM_GESTURE_EXCLUSION_RECT: List<Rect> = listOf(Rect())
    }
}
