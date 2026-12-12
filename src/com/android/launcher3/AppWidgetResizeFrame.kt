package com.android.launcher3

import android.animation.AnimatorSet
import android.animation.ObjectAnimator
import android.animation.PropertyValuesHolder
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetProviderInfo
import android.content.Context
import android.graphics.Point
import android.graphics.Rect
import android.os.Bundle
import android.util.AttributeSet
import android.util.SizeF
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import com.android.launcher3.LauncherAnimUtils.LAYOUT_HEIGHT
import com.android.launcher3.LauncherAnimUtils.LAYOUT_WIDTH
import com.android.launcher3.accessibility.DragViewStateAnnouncer
import com.android.launcher3.dragndrop.DragLayer
import com.android.launcher3.util.FocusLogic
import com.android.launcher3.views.BaseDragLayer
import com.android.launcher3.views.BaseDragLayer.Companion.LAYOUT_X
import com.android.launcher3.views.BaseDragLayer.Companion.LAYOUT_Y
import com.android.launcher3.widget.LauncherAppWidgetHostView
import kotlin.math.abs
import kotlin.math.roundToInt

class AppWidgetResizeFrame @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null, defStyleAttr: Int = 0
) : AbstractFloatingView(context, attrs, defStyleAttr), View.OnKeyListener {

    private val mLauncher: Launcher = Launcher.getLauncher(context)
    private val mStateAnnouncer: DragViewStateAnnouncer? = DragViewStateAnnouncer.createFor(this)
    private val mFirstFrameAnimatorHelper: FirstFrameAnimatorHelper

    private val mDragHandles = arrayOfNulls<View>(HANDLE_COUNT)
    private val mSystemGestureExclusionRects: MutableList<Rect> = ArrayList(HANDLE_COUNT)

    private lateinit var mWidgetView: LauncherAppWidgetHostView
    private lateinit var mCellLayout: CellLayout
    private lateinit var mDragLayer: DragLayer

    private lateinit var mWidgetPadding: Rect

    private val mBackgroundPadding: Int =
        resources.getDimensionPixelSize(R.dimen.resize_frame_background_padding)
    private val mTouchTargetWidth: Int = 2 * mBackgroundPadding

    private val mDirectionVector = IntArray(2)
    private val mLastDirectionVector = IntArray(2)

    private val mTempRange1 = IntRange()
    private val mTempRange2 = IntRange()

    private val mDeltaXRange = IntRange()
    private val mBaselineX = IntRange()

    private val mDeltaYRange = IntRange()
    private val mBaselineY = IntRange()

    private var mLeftBorderActive = false
    private var mRightBorderActive = false
    private var mTopBorderActive = false
    private var mBottomBorderActive = false

    private var mResizeMode = 0

    private var mRunningHInc = 0
    private var mRunningVInc = 0
    private var mMinHSpan = 0
    private var mMinVSpan = 0
    private var mDeltaX = 0
    private var mDeltaY = 0
    private var mDeltaXAddOn = 0
    private var mDeltaYAddOn = 0

    private var mTopTouchRegionAdjustment = 0
    private var mBottomTouchRegionAdjustment = 0

    private var mXDown = 0
    private var mYDown = 0

    init {
        mFirstFrameAnimatorHelper = FirstFrameAnimatorHelper(this)

        for (i in 0 until HANDLE_COUNT) {
            mSystemGestureExclusionRects.add(Rect())
        }
    }

    override fun onFinishInflate() {
        super.onFinishInflate()

        val content = getChildAt(0) as ViewGroup
        for (i in 0 until HANDLE_COUNT) {
            mDragHandles[i] = content.getChildAt(i)
        }
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        super.onLayout(changed, l, t, r, b)
        for (i in 0 until HANDLE_COUNT) {
            val dragHandle = mDragHandles[i]!!
            mSystemGestureExclusionRects[i].set(
                dragHandle.left, dragHandle.top, dragHandle.right, dragHandle.bottom)
        }
        systemGestureExclusionRects = mSystemGestureExclusionRects
    }

    private fun setupForWidget(
        widgetView: LauncherAppWidgetHostView, cellLayout: CellLayout, dragLayer: DragLayer
    ) {
        mCellLayout = cellLayout
        mWidgetView = widgetView
        val info = widgetView.appWidgetInfo as LauncherAppWidgetProviderInfo
        mResizeMode = info.resizeMode
        mDragLayer = dragLayer

        mMinHSpan = info.minSpanX
        mMinVSpan = info.minSpanY

        @Suppress("DEPRECATION")
        mWidgetPadding = AppWidgetHostView.getDefaultPaddingForWidget(
            context, widgetView.appWidgetInfo!!.provider, null)

        if (info.minSpanX > 1) {
            mResizeMode = mResizeMode or AppWidgetProviderInfo.RESIZE_HORIZONTAL
        }
        if (info.minSpanY > 1) {
            mResizeMode = mResizeMode or AppWidgetProviderInfo.RESIZE_VERTICAL
        }

        if (mResizeMode == AppWidgetProviderInfo.RESIZE_HORIZONTAL) {
            mDragHandles[INDEX_TOP]!!.visibility = GONE
            mDragHandles[INDEX_BOTTOM]!!.visibility = GONE
        } else if (mResizeMode == AppWidgetProviderInfo.RESIZE_VERTICAL) {
            mDragHandles[INDEX_LEFT]!!.visibility = GONE
            mDragHandles[INDEX_RIGHT]!!.visibility = GONE
        }

        // When we create the resize frame, we first mark all cells as unoccupied. The appropriate
        // cells (same if not resized, or different) will be marked as occupied when the resize
        // frame is dismissed.
        mCellLayout.markCellsAsUnoccupiedForView(mWidgetView)

        setOnKeyListener(this)
    }

    fun beginResizeIfPointInRegion(x: Int, y: Int): Boolean {
        val horizontalActive = (mResizeMode and AppWidgetProviderInfo.RESIZE_HORIZONTAL) != 0
        val verticalActive = (mResizeMode and AppWidgetProviderInfo.RESIZE_VERTICAL) != 0

        mLeftBorderActive = (x < mTouchTargetWidth) && horizontalActive
        mRightBorderActive = (x > width - mTouchTargetWidth) && horizontalActive
        mTopBorderActive = (y < mTouchTargetWidth + mTopTouchRegionAdjustment) && verticalActive
        mBottomBorderActive =
            (y > height - mTouchTargetWidth + mBottomTouchRegionAdjustment) && verticalActive

        val anyBordersActive = mLeftBorderActive || mRightBorderActive ||
                mTopBorderActive || mBottomBorderActive

        if (anyBordersActive) {
            mDragHandles[INDEX_LEFT]!!.alpha = if (mLeftBorderActive) 1.0f else DIMMED_HANDLE_ALPHA
            mDragHandles[INDEX_RIGHT]!!.alpha =
                if (mRightBorderActive) 1.0f else DIMMED_HANDLE_ALPHA
            mDragHandles[INDEX_TOP]!!.alpha = if (mTopBorderActive) 1.0f else DIMMED_HANDLE_ALPHA
            mDragHandles[INDEX_BOTTOM]!!.alpha =
                if (mBottomBorderActive) 1.0f else DIMMED_HANDLE_ALPHA
        }

        if (mLeftBorderActive) {
            mDeltaXRange.set(-left, width - 2 * mTouchTargetWidth)
        } else if (mRightBorderActive) {
            mDeltaXRange.set(2 * mTouchTargetWidth - width, mDragLayer.width - right)
        } else {
            mDeltaXRange.set(0, 0)
        }
        mBaselineX.set(left, right)

        if (mTopBorderActive) {
            mDeltaYRange.set(-top, height - 2 * mTouchTargetWidth)
        } else if (mBottomBorderActive) {
            mDeltaYRange.set(2 * mTouchTargetWidth - height, mDragLayer.height - bottom)
        } else {
            mDeltaYRange.set(0, 0)
        }
        mBaselineY.set(top, bottom)

        return anyBordersActive
    }

    /**
     * Based on the deltas, we resize the frame.
     */
    fun visualizeResizeForDelta(deltaX: Int, deltaY: Int) {
        mDeltaX = mDeltaXRange.clamp(deltaX)
        mDeltaY = mDeltaYRange.clamp(deltaY)

        val lp = layoutParams as BaseDragLayer.LayoutParams
        mDeltaX = mDeltaXRange.clamp(deltaX)
        mBaselineX.applyDelta(mLeftBorderActive, mRightBorderActive, mDeltaX, mTempRange1)
        lp.x = mTempRange1.start
        lp.width = mTempRange1.size()

        mDeltaY = mDeltaYRange.clamp(deltaY)
        mBaselineY.applyDelta(mTopBorderActive, mBottomBorderActive, mDeltaY, mTempRange1)
        lp.y = mTempRange1.start
        lp.height = mTempRange1.size()

        resizeWidgetIfNeeded(false)

        // When the widget resizes in multi-window mode, the translation value changes to maintain
        // a center fit. These overrides ensure the resize frame always aligns with the widget view.
        getSnappedRectRelativeToDragLayer(sTmpRect)
        if (mLeftBorderActive) {
            lp.width = sTmpRect.width() + sTmpRect.left - lp.x
        }
        if (mTopBorderActive) {
            lp.height = sTmpRect.height() + sTmpRect.top - lp.y
        }
        if (mRightBorderActive) {
            lp.x = sTmpRect.left
        }
        if (mBottomBorderActive) {
            lp.y = sTmpRect.top
        }

        requestLayout()
    }

    /**
     * Based on the current deltas, we determine if and how to resize the widget.
     */
    private fun resizeWidgetIfNeeded(onDismiss: Boolean) {
        val xThreshold = mCellLayout.cellWidth.toFloat()
        val yThreshold = mCellLayout.cellHeight.toFloat()

        val hSpanInc = getSpanIncrement((mDeltaX + mDeltaXAddOn) / xThreshold - mRunningHInc)
        val vSpanInc = getSpanIncrement((mDeltaY + mDeltaYAddOn) / yThreshold - mRunningVInc)

        if (!onDismiss && (hSpanInc == 0 && vSpanInc == 0)) return

        mDirectionVector[0] = 0
        mDirectionVector[1] = 0

        val lp = mWidgetView.layoutParams as CellLayout.LayoutParams

        var spanX = lp.cellHSpan
        var spanY = lp.cellVSpan
        var cellX = if (lp.useTmpCoords) lp.tmpCellX else lp.cellX
        var cellY = if (lp.useTmpCoords) lp.tmpCellY else lp.cellY

        // For each border, we bound the resizing based on the minimum width, and the maximum
        // expandability.
        mTempRange1.set(cellX, spanX + cellX)
        val hSpanDelta = mTempRange1.applyDeltaAndBound(mLeftBorderActive, mRightBorderActive,
            hSpanInc, mMinHSpan, mCellLayout.countX, mTempRange2)
        cellX = mTempRange2.start
        spanX = mTempRange2.size()
        if (hSpanDelta != 0) {
            mDirectionVector[0] = if (mLeftBorderActive) -1 else 1
        }

        mTempRange1.set(cellY, spanY + cellY)
        val vSpanDelta = mTempRange1.applyDeltaAndBound(mTopBorderActive, mBottomBorderActive,
            vSpanInc, mMinVSpan, mCellLayout.countY, mTempRange2)
        cellY = mTempRange2.start
        spanY = mTempRange2.size()
        if (vSpanDelta != 0) {
            mDirectionVector[1] = if (mTopBorderActive) -1 else 1
        }

        if (!onDismiss && vSpanDelta == 0 && hSpanDelta == 0) return

        // We always want the final commit to match the feedback, so we make sure to use the
        // last used direction vector when committing the resize / reorder.
        if (onDismiss) {
            mDirectionVector[0] = mLastDirectionVector[0]
            mDirectionVector[1] = mLastDirectionVector[1]
        } else {
            mLastDirectionVector[0] = mDirectionVector[0]
            mLastDirectionVector[1] = mDirectionVector[1]
        }

        if (mCellLayout.createAreaForResize(cellX, cellY, spanX, spanY, mWidgetView,
                mDirectionVector, onDismiss)) {
            if (mStateAnnouncer != null && (lp.cellHSpan != spanX || lp.cellVSpan != spanY)) {
                mStateAnnouncer.announce(
                    mLauncher.getString(R.string.widget_resized, spanX, spanY))
            }

            lp.tmpCellX = cellX
            lp.tmpCellY = cellY
            lp.cellHSpan = spanX
            lp.cellVSpan = spanY
            mRunningVInc += vSpanDelta
            mRunningHInc += hSpanDelta

            if (!onDismiss) {
                updateWidgetSizeRanges(mWidgetView, mLauncher, spanX, spanY)
            }
        }
        mWidgetView.requestLayout()
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()

        // We are done with resizing the widget. Save the widget size & position to LauncherModel
        resizeWidgetIfNeeded(true)
    }

    private fun onTouchUp() {
        val xThreshold = mCellLayout.cellWidth
        val yThreshold = mCellLayout.cellHeight

        mDeltaXAddOn = mRunningHInc * xThreshold
        mDeltaYAddOn = mRunningVInc * yThreshold
        mDeltaX = 0
        mDeltaY = 0

        post { snapToWidget(true) }
    }

    /**
     * Returns the rect of this view when the frame is snapped around the widget, with the bounds
     * relative to the [DragLayer].
     */
    private fun getSnappedRectRelativeToDragLayer(out: Rect) {
        val scale = mWidgetView.scaleToFit

        mDragLayer.getViewRectRelativeToSelf(mWidgetView, out)

        val width = 2 * mBackgroundPadding +
                (scale * (out.width() - mWidgetPadding.left - mWidgetPadding.right)).toInt()
        val height = 2 * mBackgroundPadding +
                (scale * (out.height() - mWidgetPadding.top - mWidgetPadding.bottom)).toInt()

        val x = (out.left - mBackgroundPadding + scale * mWidgetPadding.left).toInt()
        val y = (out.top - mBackgroundPadding + scale * mWidgetPadding.top).toInt()

        out.left = x
        out.top = y
        out.right = out.left + width
        out.bottom = out.top + height
    }

    private fun snapToWidget(animate: Boolean) {
        getSnappedRectRelativeToDragLayer(sTmpRect)
        val newWidth = sTmpRect.width()
        val newHeight = sTmpRect.height()
        val newX = sTmpRect.left
        val newY = sTmpRect.top

        // We need to make sure the frame's touchable regions lie fully within the bounds of the
        // DragLayer. We allow the actual handles to be clipped, but we shift the touch regions
        // down accordingly to provide a proper touch target.
        mTopTouchRegionAdjustment = if (newY < 0) {
            // In this case we shift the touch region down to start at the top of the DragLayer
            -newY
        } else {
            0
        }
        mBottomTouchRegionAdjustment = if (newY + newHeight > mDragLayer.height) {
            // In this case we shift the touch region up to end at the bottom of the DragLayer
            -(newY + newHeight - mDragLayer.height)
        } else {
            0
        }

        val lp = layoutParams as BaseDragLayer.LayoutParams
        if (!animate) {
            lp.width = newWidth
            lp.height = newHeight
            lp.x = newX
            lp.y = newY
            for (i in 0 until HANDLE_COUNT) {
                mDragHandles[i]!!.alpha = 1.0f
            }
            requestLayout()
        } else {
            val oa = ObjectAnimator.ofPropertyValuesHolder(lp,
                PropertyValuesHolder.ofInt(LAYOUT_WIDTH, lp.width, newWidth),
                PropertyValuesHolder.ofInt(LAYOUT_HEIGHT, lp.height, newHeight),
                PropertyValuesHolder.ofInt(LAYOUT_X, lp.x, newX),
                PropertyValuesHolder.ofInt(LAYOUT_Y, lp.y, newY))
            mFirstFrameAnimatorHelper.addTo(oa).addUpdateListener { requestLayout() }

            val set = AnimatorSet()
            set.play(oa)
            for (i in 0 until HANDLE_COUNT) {
                set.play(mFirstFrameAnimatorHelper.addTo(
                    ObjectAnimator.ofFloat(mDragHandles[i], ALPHA, 1f)))
            }
            set.duration = SNAP_DURATION.toLong()
            set.start()
        }

        isFocusableInTouchMode = true
        requestFocus()
    }

    override fun onKey(v: View, keyCode: Int, event: KeyEvent): Boolean {
        // Clear the frame and give focus to the widget host view when a directional key is pressed.
        if (FocusLogic.shouldConsume(keyCode)) {
            close(false)
            mWidgetView.requestFocus()
            return true
        }
        return false
    }

    private fun handleTouchDown(ev: MotionEvent): Boolean {
        val hitRect = Rect()
        val x = ev.x.toInt()
        val y = ev.y.toInt()

        getHitRect(hitRect)
        if (hitRect.contains(x, y)) {
            if (beginResizeIfPointInRegion(x - left, y - top)) {
                mXDown = x
                mYDown = y
                return true
            }
        }
        return false
    }

    override fun onControllerTouchEvent(ev: MotionEvent): Boolean {
        val action = ev.action
        val x = ev.x.toInt()
        val y = ev.y.toInt()

        when (action) {
            MotionEvent.ACTION_DOWN -> return handleTouchDown(ev)
            MotionEvent.ACTION_MOVE -> visualizeResizeForDelta(x - mXDown, y - mYDown)
            MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_UP -> {
                visualizeResizeForDelta(x - mXDown, y - mYDown)
                onTouchUp()
                mXDown = 0
                mYDown = 0
            }
        }
        return true
    }

    override fun onControllerInterceptTouchEvent(ev: MotionEvent): Boolean {
        if (ev.action == MotionEvent.ACTION_DOWN && handleTouchDown(ev)) {
            return true
        }
        close(false)
        return false
    }

    override fun handleClose(animate: Boolean) {
        mDragLayer.removeView(this)
    }

    override fun isOfType(type: Int): Boolean = (type and TYPE_WIDGET_RESIZE_FRAME) != 0

    /**
     * A mutable class for describing the range of two int values.
     */
    private class IntRange {

        var start = 0
        var end = 0

        fun clamp(value: Int): Int = Utilities.boundToRange(value, start, end)

        fun set(s: Int, e: Int) {
            start = s
            end = e
        }

        fun size(): Int = end - start

        /**
         * Moves either the start or end edge (but never both) by {@param delta} and  sets the
         * result in {@param out}
         */
        fun applyDelta(moveStart: Boolean, moveEnd: Boolean, delta: Int, out: IntRange) {
            out.start = if (moveStart) start + delta else start
            out.end = if (moveEnd) end + delta else end
        }

        /**
         * Applies delta similar to [applyDelta], with extra conditions.
         * @param minSize minimum size after with the moving edge should not be shifted any further.
         * For eg, if delta = -3 when moving the endEdge brings the size to less than
         * minSize, only delta = -2 will applied
         * @param maxEnd The maximum value to the end edge (start edge is always restricted to 0)
         * @return the amount of increase when endEdge was moves and the amount of decrease when
         * the start edge was moved.
         */
        fun applyDeltaAndBound(
            moveStart: Boolean, moveEnd: Boolean, delta: Int,
            minSize: Int, maxEnd: Int, out: IntRange
        ): Int {
            applyDelta(moveStart, moveEnd, delta, out)
            if (out.start < 0) {
                out.start = 0
            }
            if (out.end > maxEnd) {
                out.end = maxEnd
            }
            if (out.size() < minSize) {
                if (moveStart) {
                    out.start = out.end - minSize
                } else if (moveEnd) {
                    out.end = out.start + minSize
                }
            }
            return if (moveEnd) out.size() - size() else size() - out.size()
        }
    }

    companion object {
        private const val SNAP_DURATION = 150
        private const val DIMMED_HANDLE_ALPHA = 0f
        private const val RESIZE_THRESHOLD = 0.66f

        private val sTmpRect = Rect()

        // Represents the cell size on the grid in the two orientations.
        private var sCellSize: Array<Point>? = null

        private const val HANDLE_COUNT = 4
        private const val INDEX_LEFT = 0
        private const val INDEX_TOP = 1
        private const val INDEX_RIGHT = 2
        private const val INDEX_BOTTOM = 3

        @JvmStatic
        fun showForWidget(widget: LauncherAppWidgetHostView, cellLayout: CellLayout) {
            val launcher = Launcher.getLauncher(cellLayout.context)
            closeAllOpenViews(launcher)

            val dl = launcher.dragLayer
            val frame = launcher.layoutInflater
                .inflate(R.layout.app_widget_resize_frame, dl, false) as AppWidgetResizeFrame
            frame.setupForWidget(widget, cellLayout, dl)
            (frame.layoutParams as BaseDragLayer.LayoutParams).customPosition = true

            dl.addView(frame)
            frame.mIsOpen = true
            frame.snapToWidget(false)
        }

        private fun getSpanIncrement(deltaFrac: Float): Int =
            if (abs(deltaFrac) > RESIZE_THRESHOLD) deltaFrac.roundToInt() else 0

        @JvmStatic
        fun updateWidgetSizeRanges(
            widgetView: AppWidgetHostView, launcher: Launcher, spanX: Int, spanY: Int
        ) {
            widgetView.updateAppWidgetSize(Bundle(), getWidgetSizes(launcher, spanX, spanY))
        }

        /**
         * Returns the widget sizes in dp for portrait and landscape, as expected by
         * [AppWidgetHostView.updateAppWidgetSize].
         */
        @JvmStatic
        fun getWidgetSizes(context: Context, spanX: Int, spanY: Int): List<SizeF> {
            val range = getWidgetSizeRanges(context, spanX, spanY, null)
            // getWidgetSizeRanges returns (portWidth, landHeight, landWidth, portHeight).
            return listOf(
                SizeF(range.left.toFloat(), range.bottom.toFloat()),
                SizeF(range.right.toFloat(), range.top.toFloat()))
        }

        @JvmStatic
        fun getWidgetSizeRanges(context: Context, spanX: Int, spanY: Int, rect: Rect?): Rect {
            var cellSize = sCellSize
            if (cellSize == null) {
                val inv = LauncherAppState.getIDP(context)

                // Initiate cell sizes.
                cellSize = arrayOf(inv.landscapeProfile!!.cellSize, inv.portraitProfile!!.cellSize)
                sCellSize = cellSize
            }

            val result = rect ?: Rect()
            val density = context.resources.displayMetrics.density

            // Compute landscape size
            val landWidth = ((spanX * cellSize[0].x) / density).toInt()
            val landHeight = ((spanY * cellSize[0].y) / density).toInt()

            // Compute portrait size
            val portWidth = ((spanX * cellSize[1].x) / density).toInt()
            val portHeight = ((spanY * cellSize[1].y) / density).toInt()
            result.set(portWidth, landHeight, landWidth, portHeight)
            return result
        }
    }
}
