/*
 * Copyright (C) 2008 The Android Open Source Project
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

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ObjectAnimator
import android.animation.TimeInterpolator
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Point
import android.graphics.Rect
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.os.Parcelable
import android.util.ArrayMap
import android.util.AttributeSet
import android.util.Log
import android.util.Property
import android.util.SparseArray
import android.view.MotionEvent
import android.view.View
import android.view.ViewDebug
import android.view.ViewGroup
import android.view.accessibility.AccessibilityEvent
import androidx.annotation.IntDef
import androidx.core.view.ViewCompat
import com.android.launcher3.LauncherSettings.Favorites
import com.android.launcher3.accessibility.DragAndDropAccessibilityDelegate
import com.android.launcher3.accessibility.FolderAccessibilityHelper
import com.android.launcher3.accessibility.WorkspaceAccessibilityHelper
import com.android.launcher3.anim.Interpolators
import com.android.launcher3.anim.Interpolators.DEACCEL_1_5
import com.android.launcher3.anim.PropertyListBuilder
import com.android.launcher3.config.BaseFlags
import com.android.launcher3.folder.PreviewBackground
import com.android.launcher3.graphics.DragPreviewProvider
import com.android.launcher3.graphics.RotationMode
import com.android.launcher3.util.CellAndSpan
import com.android.launcher3.util.GridOccupancy
import com.android.launcher3.util.ParcelableSparseArray
import com.android.launcher3.util.Themes
import com.android.launcher3.util.Thunk
import com.android.launcher3.views.ActivityContext
import com.android.launcher3.views.Transposable
import com.android.launcher3.widget.LauncherAppWidgetHostView
import java.util.Arrays
import java.util.Collections
import java.util.Stack

open class CellLayout @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null, defStyle: Int = 0
) : ViewGroup(context, attrs, defStyle), Transposable {

    @JvmField
    protected val mActivity: ActivityContext

    @ViewDebug.ExportedProperty(category = "launcher")
    @Thunk
    @JvmField
    var mCellWidth: Int

    @ViewDebug.ExportedProperty(category = "launcher")
    @Thunk
    @JvmField
    var mCellHeight: Int
    private var mFixedCellWidth: Int
    private var mFixedCellHeight: Int

    @ViewDebug.ExportedProperty(category = "launcher")
    private var mCountX: Int

    @ViewDebug.ExportedProperty(category = "launcher")
    private var mCountY: Int

    private var mDropPending = false

    // These are temporary variables to prevent having to allocate a new object just to
    // return an (x, y) value from helper functions. Do NOT use them to maintain other state.
    @Thunk
    @JvmField
    val mTmpPoint = IntArray(2)

    @Thunk
    @JvmField
    val mTempLocation = IntArray(2)

    private var mOccupied: GridOccupancy
    private var mTmpOccupied: GridOccupancy

    private var mInterceptTouchListener: OnTouchListener? = null

    private val mFolderBackgrounds = ArrayList<PreviewBackground>()

    @JvmField
    val mFolderLeaveBehind = PreviewBackground()

    private val mBackground: Drawable

    // These values allow a fixed measurement to be set on the CellLayout.
    private var mFixedWidth = -1
    private var mFixedHeight = -1

    // If we're actively dragging something over this screen, mIsDragOverlapping is true
    private var mIsDragOverlapping = false

    // These arrays are used to implement the drag visualization on x-large screens.
    // They are used as circular arrays, indexed by mDragOutlineCurrent.
    @Thunk
    @JvmField
    val mDragOutlines = arrayOfNulls<Rect>(4)

    @Thunk
    @JvmField
    val mDragOutlineAlphas = FloatArray(mDragOutlines.size)
    private val mDragOutlineAnims = arrayOfNulls<InterruptibleInOutAnimator>(mDragOutlines.size)

    // Used as an index into the above 3 arrays; indicates which is the most current value.
    private var mDragOutlineCurrent = 0
    private val mDragOutlinePaint = Paint()

    @Thunk
    @JvmField
    val mReorderAnimators = ArrayMap<LayoutParams, Animator>()

    @Thunk
    @JvmField
    val mShakeAnimators = ArrayMap<View, ReorderPreviewAnimation>()

    private var mItemPlacementDirty = false

    // When a drag operation is in progress, holds the nearest cell to the touch point
    private val mDragCell = IntArray(2)

    private var mDragging = false

    private val mEaseOutInterpolator: TimeInterpolator
    private val mShortcutsAndWidgets: ShortcutAndWidgetContainer

    @Retention(AnnotationRetention.SOURCE)
    @IntDef(WORKSPACE, HOTSEAT, FOLDER)
    annotation class ContainerType

    @ContainerType
    private val mContainerType: Int

    private val mChildScale = 1f

    @Thunk
    @JvmField
    val mReorderPreviewAnimationMagnitude: Float

    private val mIntersectingViews = ArrayList<View>()
    private val mOccupiedRect = Rect()
    private val mDirectionVector = IntArray(2)

    @JvmField
    val mPreviousReorderDirection = IntArray(2)

    private val mTempRect = Rect()

    // Related to accessible drag and drop
    private var mTouchHelper: DragAndDropAccessibilityDelegate? = null
    private var mUseTouchHelper = false
    private var mRotationMode: RotationMode = RotationMode.NORMAL

    private val mTempRectStack = Stack<Rect>()

    init {
        val a = context.obtainStyledAttributes(attrs, R.styleable.CellLayout, defStyle, 0)
        mContainerType = a.getInteger(R.styleable.CellLayout_containerType, WORKSPACE)
        a.recycle()

        // A ViewGroup usually does not draw, but CellLayout needs to draw a rectangle to show
        // the user where a dragged item will land when dropped.
        setWillNotDraw(false)
        clipToPadding = false
        mActivity = ActivityContext.lookupContext(context)

        val grid = mActivity.wallpaperDeviceProfile

        mCellWidth = -1
        mCellHeight = -1
        mFixedCellWidth = -1
        mFixedCellHeight = -1

        mCountX = grid.inv.numColumns
        mCountY = grid.inv.numRows
        mOccupied = GridOccupancy(mCountX, mCountY)
        mTmpOccupied = GridOccupancy(mCountX, mCountY)

        mPreviousReorderDirection[0] = INVALID_DIRECTION
        mPreviousReorderDirection[1] = INVALID_DIRECTION

        mFolderLeaveBehind.delegateCellX = -1
        mFolderLeaveBehind.delegateCellY = -1

        val res = resources

        mBackground = res.getDrawable(R.drawable.bg_celllayout, null)
        mBackground.callback = this
        mBackground.alpha = 0

        mReorderPreviewAnimationMagnitude = REORDER_PREVIEW_MAGNITUDE * grid.iconSizePx

        // Initialize the data structures used for the drag visualization.
        mEaseOutInterpolator = Interpolators.DEACCEL_2_5 // Quint ease out
        mDragCell[0] = -1
        mDragCell[1] = -1
        for (i in mDragOutlines.indices) {
            mDragOutlines[i] = Rect(-1, -1, -1, -1)
        }
        mDragOutlinePaint.color = Themes.getAttrColor(context, R.attr.workspaceTextColor)

        // When dragging things around the home screens, we show a green outline of
        // where the item will land. The outlines gradually fade out, leaving a trail
        // behind the drag path.
        // Set up all the animations that are used to implement this fading.
        val duration = res.getInteger(R.integer.config_dragOutlineFadeTime)
        val fromAlphaValue = 0f
        val toAlphaValue = res.getInteger(R.integer.config_dragOutlineMaxAlpha).toFloat()

        Arrays.fill(mDragOutlineAlphas, fromAlphaValue)

        for (i in mDragOutlineAnims.indices) {
            val anim = InterruptibleInOutAnimator(duration.toLong(), fromAlphaValue, toAlphaValue)
            anim.animator.interpolator = mEaseOutInterpolator
            val thisIndex = i
            anim.animator.addUpdateListener { animation ->
                val outline = anim.tag as Bitmap?

                // If an animation is started and then stopped very quickly, we can still
                // get spurious updates we've cleared the tag. Guard against this.
                if (outline == null) {
                    if (LOGD) {
                        val v = animation.animatedValue
                        Log.d(
                            TAG, "anim " + thisIndex + " update: " + v +
                                    ", isStopped " + anim.isStopped
                        )
                    }
                    // Try to prevent it from continuing to run
                    animation.cancel()
                } else {
                    mDragOutlineAlphas[thisIndex] = animation.animatedValue as Float
                    this@CellLayout.invalidate()
                }
            }
            // The animation holds a reference to the drag outline bitmap as long is it's
            // running. This way the bitmap can be GCed when the animations are complete.
            anim.animator.addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    if ((animation as ValueAnimator).animatedValue as Float == 0f) {
                        anim.tag = null
                    }
                }
            })
            mDragOutlineAnims[i] = anim
        }

        mShortcutsAndWidgets = ShortcutAndWidgetContainer(context, mContainerType)
        mShortcutsAndWidgets.setCellDimensions(mCellWidth, mCellHeight, mCountX, mCountY)
        addView(mShortcutsAndWidgets)
    }

    fun enableAccessibleDrag(enable: Boolean, dragType: Int) {
        mUseTouchHelper = enable
        if (!enable) {
            ViewCompat.setAccessibilityDelegate(this, null)
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
            shortcutsAndWidgets.importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
            setOnClickListener(null)
        } else {
            if (dragType == WORKSPACE_ACCESSIBILITY_DRAG &&
                mTouchHelper !is WorkspaceAccessibilityHelper
            ) {
                mTouchHelper = WorkspaceAccessibilityHelper(this)
            } else if (dragType == FOLDER_ACCESSIBILITY_DRAG &&
                mTouchHelper !is FolderAccessibilityHelper
            ) {
                mTouchHelper = FolderAccessibilityHelper(this)
            }
            ViewCompat.setAccessibilityDelegate(this, mTouchHelper)
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
            shortcutsAndWidgets.importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
            setOnClickListener(mTouchHelper)
        }

        // Invalidate the accessibility hierarchy
        parent?.notifySubtreeAccessibilityStateChanged(
            this, this, AccessibilityEvent.CONTENT_CHANGE_TYPE_SUBTREE
        )
    }

    fun setRotationMode(mode: RotationMode) {
        if (mRotationMode !== mode) {
            mRotationMode = mode
            requestLayout()
        }
    }

    override val rotationMode: RotationMode
        get() = mRotationMode

    override fun setPadding(left: Int, top: Int, right: Int, bottom: Int) {
        mRotationMode.mapRect(left, top, right, bottom, mTempRect)
        super.setPadding(mTempRect.left, mTempRect.top, mTempRect.right, mTempRect.bottom)
    }

    override fun dispatchHoverEvent(event: MotionEvent): Boolean {
        // Always attempt to dispatch hover events to accessibility first.
        if (mUseTouchHelper && mTouchHelper!!.dispatchHoverEvent(event)) {
            return true
        }
        return super.dispatchHoverEvent(event)
    }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        return mUseTouchHelper || mInterceptTouchListener?.onTouch(this, ev) == true
    }

    fun enableHardwareLayer(hasLayer: Boolean) {
        mShortcutsAndWidgets.setLayerType(
            if (hasLayer) LAYER_TYPE_HARDWARE else LAYER_TYPE_NONE, sPaint
        )
    }

    val isHardwareLayerEnabled: Boolean
        get() = mShortcutsAndWidgets.layerType == LAYER_TYPE_HARDWARE

    fun setCellDimensions(width: Int, height: Int) {
        mCellWidth = width
        mFixedCellWidth = width
        mCellHeight = height
        mFixedCellHeight = height
        mShortcutsAndWidgets.setCellDimensions(mCellWidth, mCellHeight, mCountX, mCountY)
    }

    fun setGridSize(x: Int, y: Int) {
        mCountX = x
        mCountY = y
        mOccupied = GridOccupancy(mCountX, mCountY)
        mTmpOccupied = GridOccupancy(mCountX, mCountY)
        mTempRectStack.clear()
        mShortcutsAndWidgets.setCellDimensions(mCellWidth, mCellHeight, mCountX, mCountY)
        requestLayout()
    }

    // Set whether or not to invert the layout horizontally if the layout is in RTL mode.
    fun setInvertIfRtl(invert: Boolean) {
        mShortcutsAndWidgets.setInvertIfRtl(invert)
    }

    fun setDropPending(pending: Boolean) {
        mDropPending = pending
    }

    fun isDropPending(): Boolean {
        return mDropPending
    }

    fun setIsDragOverlapping(isDragOverlapping: Boolean) {
        if (mIsDragOverlapping != isDragOverlapping) {
            mIsDragOverlapping = isDragOverlapping
            mBackground.state = if (mIsDragOverlapping)
                BACKGROUND_STATE_ACTIVE
            else
                BACKGROUND_STATE_DEFAULT
            invalidate()
        }
    }

    override fun dispatchSaveInstanceState(container: SparseArray<Parcelable>) {
        val jail = getJailedArray(container)
        super.dispatchSaveInstanceState(jail)
        container.put(R.id.cell_layout_jail_id, jail)
    }

    override fun dispatchRestoreInstanceState(container: SparseArray<Parcelable>) {
        super.dispatchRestoreInstanceState(getJailedArray(container))
    }

    /**
     * Wrap the SparseArray in another Parcelable so that the item ids do not conflict with our
     * our internal resource ids
     */
    private fun getJailedArray(container: SparseArray<Parcelable>): ParcelableSparseArray {
        val parcelable = container.get(R.id.cell_layout_jail_id)
        return parcelable as? ParcelableSparseArray ?: ParcelableSparseArray()
    }

    fun getIsDragOverlapping(): Boolean {
        return mIsDragOverlapping
    }

    override fun onDraw(canvas: Canvas) {
        // When we're large, we are either drawn in a "hover" state (ie when dragging an item to
        // a neighboring page) or with just a normal background (if backgroundAlpha > 0.0f)
        // When we're small, we are either drawn normally or in the "accepts drops" state (during
        // a drag). However, we also drag the mini hover background *over* one of those two
        // backgrounds
        if (mBackground.alpha > 0) {
            mBackground.draw(canvas)
        }

        val paint = mDragOutlinePaint
        for (i in mDragOutlines.indices) {
            val alpha = mDragOutlineAlphas[i]
            if (alpha > 0) {
                val b = mDragOutlineAnims[i]!!.tag as Bitmap
                paint.alpha = (alpha + .5f).toInt()
                canvas.drawBitmap(b, null, mDragOutlines[i]!!, paint)
            }
        }

        if (DEBUG_VISUALIZE_OCCUPIED) {
            val pt = IntArray(2)
            val cd = ColorDrawable(Color.RED)
            cd.setBounds(0, 0, mCellWidth, mCellHeight)
            for (i in 0 until mCountX) {
                for (j in 0 until mCountY) {
                    if (mOccupied.cells[i][j]) {
                        cellToPoint(i, j, pt)
                        canvas.save()
                        canvas.translate(pt[0].toFloat(), pt[1].toFloat())
                        cd.draw(canvas)
                        canvas.restore()
                    }
                }
            }
        }

        for (i in mFolderBackgrounds.indices) {
            val bg = mFolderBackgrounds[i]
            cellToPoint(bg.delegateCellX, bg.delegateCellY, mTempLocation)
            canvas.save()
            canvas.translate(mTempLocation[0].toFloat(), mTempLocation[1].toFloat())
            bg.drawBackground(canvas)
            if (!bg.isClipping) {
                bg.drawBackgroundStroke(canvas)
            }
            canvas.restore()
        }

        if (mFolderLeaveBehind.delegateCellX >= 0 && mFolderLeaveBehind.delegateCellY >= 0) {
            cellToPoint(
                mFolderLeaveBehind.delegateCellX,
                mFolderLeaveBehind.delegateCellY, mTempLocation
            )
            canvas.save()
            canvas.translate(mTempLocation[0].toFloat(), mTempLocation[1].toFloat())
            mFolderLeaveBehind.drawLeaveBehind(canvas)
            canvas.restore()
        }
    }

    override fun dispatchDraw(canvas: Canvas) {
        super.dispatchDraw(canvas)

        for (i in mFolderBackgrounds.indices) {
            val bg = mFolderBackgrounds[i]
            if (bg.isClipping) {
                cellToPoint(bg.delegateCellX, bg.delegateCellY, mTempLocation)
                canvas.save()
                canvas.translate(mTempLocation[0].toFloat(), mTempLocation[1].toFloat())
                bg.drawBackgroundStroke(canvas)
                canvas.restore()
            }
        }
    }

    fun addFolderBackground(bg: PreviewBackground) {
        mFolderBackgrounds.add(bg)
    }

    fun removeFolderBackground(bg: PreviewBackground) {
        mFolderBackgrounds.remove(bg)
    }

    fun setFolderLeaveBehindCell(x: Int, y: Int) {
        val child = getChildAt(x, y)!!
        mFolderLeaveBehind.setup(
            context, mActivity, null,
            child.measuredWidth, child.paddingTop
        )

        mFolderLeaveBehind.delegateCellX = x
        mFolderLeaveBehind.delegateCellY = y
        invalidate()
    }

    fun clearFolderLeaveBehind() {
        mFolderLeaveBehind.delegateCellX = -1
        mFolderLeaveBehind.delegateCellY = -1
        invalidate()
    }

    override fun shouldDelayChildPressedState(): Boolean {
        return false
    }

    fun restoreInstanceState(states: SparseArray<Parcelable>) {
        try {
            dispatchRestoreInstanceState(states)
        } catch (ex: IllegalArgumentException) {
            if (BaseFlags.IS_DOGFOOD_BUILD) {
                throw ex
            }
            // Mismatched viewId / viewType preventing restore. Skip restore on production builds.
            Log.e(TAG, "Ignoring an error while restoring a view instance state", ex)
        }
    }

    override fun cancelLongPress() {
        super.cancelLongPress()

        // Cancel long press for all children
        val count = childCount
        for (i in 0 until count) {
            val child = getChildAt(i)
            child.cancelLongPress()
        }
    }

    fun setOnInterceptTouchListener(listener: OnTouchListener?) {
        mInterceptTouchListener = listener
    }

    val countX: Int
        get() = mCountX

    val countY: Int
        get() = mCountY

    fun acceptsWidget(): Boolean {
        return mContainerType == WORKSPACE
    }

    fun addViewToCellLayout(
        child: View, index: Int, childId: Int, params: LayoutParams,
        markCells: Boolean
    ): Boolean {
        val lp = params

        // Hotseat icons - remove text
        if (child is BubbleTextView) {
            child.setTextVisibility(mContainerType != HOTSEAT)
        }

        child.scaleX = mChildScale
        child.scaleY = mChildScale

        // Generate an id for each view, this assumes we have at most 256x256 cells
        // per workspace screen
        if (lp.cellX >= 0 && lp.cellX <= mCountX - 1 && lp.cellY >= 0 && lp.cellY <= mCountY - 1) {
            // If the horizontal or vertical span is set to -1, it is taken to
            // mean that it spans the extent of the CellLayout
            if (lp.cellHSpan < 0) lp.cellHSpan = mCountX
            if (lp.cellVSpan < 0) lp.cellVSpan = mCountY

            child.id = childId
            if (LOGD) {
                Log.d(TAG, "Adding view to ShortcutsAndWidgetsContainer: $child")
            }
            mShortcutsAndWidgets.addView(child, index, lp)

            if (markCells) markCellsAsOccupiedForView(child)

            return true
        }
        return false
    }

    override fun removeAllViews() {
        mOccupied.clear()
        mShortcutsAndWidgets.removeAllViews()
    }

    override fun removeAllViewsInLayout() {
        if (mShortcutsAndWidgets.childCount > 0) {
            mOccupied.clear()
            mShortcutsAndWidgets.removeAllViewsInLayout()
        }
    }

    override fun removeView(view: View?) {
        markCellsAsUnoccupiedForView(view)
        mShortcutsAndWidgets.removeView(view)
    }

    override fun removeViewAt(index: Int) {
        markCellsAsUnoccupiedForView(mShortcutsAndWidgets.getChildAt(index))
        mShortcutsAndWidgets.removeViewAt(index)
    }

    override fun removeViewInLayout(view: View) {
        markCellsAsUnoccupiedForView(view)
        mShortcutsAndWidgets.removeViewInLayout(view)
    }

    override fun removeViews(start: Int, count: Int) {
        for (i in start until start + count) {
            markCellsAsUnoccupiedForView(mShortcutsAndWidgets.getChildAt(i))
        }
        mShortcutsAndWidgets.removeViews(start, count)
    }

    override fun removeViewsInLayout(start: Int, count: Int) {
        for (i in start until start + count) {
            markCellsAsUnoccupiedForView(mShortcutsAndWidgets.getChildAt(i))
        }
        mShortcutsAndWidgets.removeViewsInLayout(start, count)
    }

    /**
     * Given a point, return the cell that strictly encloses that point
     * @param x X coordinate of the point
     * @param y Y coordinate of the point
     * @param result Array of 2 ints to hold the x and y coordinate of the cell
     */
    fun pointToCellExact(x: Int, y: Int, result: IntArray) {
        val hStartPadding = paddingLeft
        val vStartPadding = paddingTop

        result[0] = (x - hStartPadding) / mCellWidth
        result[1] = (y - vStartPadding) / mCellHeight

        val xAxis = mCountX
        val yAxis = mCountY

        if (result[0] < 0) result[0] = 0
        if (result[0] >= xAxis) result[0] = xAxis - 1
        if (result[1] < 0) result[1] = 0
        if (result[1] >= yAxis) result[1] = yAxis - 1
    }

    /**
     * Given a point, return the cell that most closely encloses that point
     * @param x X coordinate of the point
     * @param y Y coordinate of the point
     * @param result Array of 2 ints to hold the x and y coordinate of the cell
     */
    fun pointToCellRounded(x: Int, y: Int, result: IntArray) {
        pointToCellExact(x + mCellWidth / 2, y + mCellHeight / 2, result)
    }

    /**
     * Given a cell coordinate, return the point that represents the upper left corner of that cell
     *
     * @param cellX X coordinate of the cell
     * @param cellY Y coordinate of the cell
     *
     * @param result Array of 2 ints to hold the x and y coordinate of the point
     */
    fun cellToPoint(cellX: Int, cellY: Int, result: IntArray) {
        val hStartPadding = paddingLeft
        val vStartPadding = paddingTop

        result[0] = hStartPadding + cellX * mCellWidth
        result[1] = vStartPadding + cellY * mCellHeight
    }

    /**
     * Given a cell coordinate, return the point that represents the center of the cell
     *
     * @param cellX X coordinate of the cell
     * @param cellY Y coordinate of the cell
     *
     * @param result Array of 2 ints to hold the x and y coordinate of the point
     */
    fun cellToCenterPoint(cellX: Int, cellY: Int, result: IntArray) {
        regionToCenterPoint(cellX, cellY, 1, 1, result)
    }

    /**
     * Given a cell coordinate and span return the point that represents the center of the regio
     *
     * @param cellX X coordinate of the cell
     * @param cellY Y coordinate of the cell
     *
     * @param result Array of 2 ints to hold the x and y coordinate of the point
     */
    fun regionToCenterPoint(cellX: Int, cellY: Int, spanX: Int, spanY: Int, result: IntArray) {
        val hStartPadding = paddingLeft
        val vStartPadding = paddingTop
        result[0] = hStartPadding + cellX * mCellWidth + spanX * mCellWidth / 2
        result[1] = vStartPadding + cellY * mCellHeight + spanY * mCellHeight / 2
    }

    /**
     * Given a cell coordinate and span fills out a corresponding pixel rect
     *
     * @param cellX X coordinate of the cell
     * @param cellY Y coordinate of the cell
     * @param result Rect in which to write the result
     */
    fun regionToRect(cellX: Int, cellY: Int, spanX: Int, spanY: Int, result: Rect) {
        val hStartPadding = paddingLeft
        val vStartPadding = paddingTop
        val left = hStartPadding + cellX * mCellWidth
        val top = vStartPadding + cellY * mCellHeight
        result.set(left, top, left + spanX * mCellWidth, top + spanY * mCellHeight)
    }

    fun getDistanceFromCell(x: Float, y: Float, cell: IntArray): Float {
        cellToCenterPoint(cell[0], cell[1], mTmpPoint)
        return Math.hypot((x - mTmpPoint[0]).toDouble(), (y - mTmpPoint[1]).toDouble()).toFloat()
    }

    val cellWidth: Int
        get() = mCellWidth

    val cellHeight: Int
        get() = mCellHeight

    fun setFixedSize(width: Int, height: Int) {
        mFixedWidth = width
        mFixedHeight = height
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val widthSpecMode = MeasureSpec.getMode(widthMeasureSpec)
        val heightSpecMode = MeasureSpec.getMode(heightMeasureSpec)
        val widthSize = MeasureSpec.getSize(widthMeasureSpec)
        val heightSize = MeasureSpec.getSize(heightMeasureSpec)
        var childWidthSize = widthSize - (paddingLeft + paddingRight)
        var childHeightSize = heightSize - (paddingTop + paddingBottom)

        mShortcutsAndWidgets.rotation = mRotationMode.surfaceRotation
        if (mRotationMode.isTransposed) {
            val tmp = childWidthSize
            childWidthSize = childHeightSize
            childHeightSize = tmp
        }

        if (mFixedCellWidth < 0 || mFixedCellHeight < 0) {
            val cw = DeviceProfile.calculateCellWidth(childWidthSize, mCountX)
            val ch = DeviceProfile.calculateCellHeight(childHeightSize, mCountY)
            if (cw != mCellWidth || ch != mCellHeight) {
                mCellWidth = cw
                mCellHeight = ch
                mShortcutsAndWidgets.setCellDimensions(mCellWidth, mCellHeight, mCountX, mCountY)
            }
        }

        var newWidth = childWidthSize
        var newHeight = childHeightSize
        if (mFixedWidth > 0 && mFixedHeight > 0) {
            newWidth = mFixedWidth
            newHeight = mFixedHeight
        } else if (widthSpecMode == MeasureSpec.UNSPECIFIED || heightSpecMode == MeasureSpec.UNSPECIFIED) {
            throw RuntimeException("CellLayout cannot have UNSPECIFIED dimensions")
        }

        mShortcutsAndWidgets.measure(
            MeasureSpec.makeMeasureSpec(newWidth, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(newHeight, MeasureSpec.EXACTLY)
        )

        val maxWidth = mShortcutsAndWidgets.measuredWidth
        val maxHeight = mShortcutsAndWidgets.measuredHeight
        if (mFixedWidth > 0 && mFixedHeight > 0) {
            setMeasuredDimension(maxWidth, maxHeight)
        } else {
            setMeasuredDimension(widthSize, heightSize)
        }
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        var left = paddingLeft
        left += Math.ceil((getUnusedHorizontalSpace() / 2f).toDouble()).toInt()
        var right = r - l - paddingRight
        right -= Math.ceil((getUnusedHorizontalSpace() / 2f).toDouble()).toInt()

        val top = paddingTop
        val bottom = b - t - paddingBottom

        // Expand the background drawing bounds by the padding baked into the background drawable
        mBackground.getPadding(mTempRect)
        mBackground.setBounds(
            left - mTempRect.left - paddingLeft,
            top - mTempRect.top - paddingTop,
            right + mTempRect.right + paddingRight,
            bottom + mTempRect.bottom + paddingBottom
        )

        if (mRotationMode.isTransposed) {
            val halfW = mShortcutsAndWidgets.measuredWidth / 2
            val halfH = mShortcutsAndWidgets.measuredHeight / 2
            val cX = (left + right) / 2
            val cY = (top + bottom) / 2
            mShortcutsAndWidgets.layout(cX - halfW, cY - halfH, cX + halfW, cY + halfH)
        } else {
            mShortcutsAndWidgets.layout(left, top, right, bottom)
        }
    }

    /**
     * Returns the amount of space left over after subtracting padding and cells. This space will be
     * very small, a few pixels at most, and is a result of rounding down when calculating the cell
     * width in [DeviceProfile.calculateCellWidth].
     */
    fun getUnusedHorizontalSpace(): Int {
        return ((if (mRotationMode.isTransposed) measuredHeight else measuredWidth)
                - paddingLeft - paddingRight - mCountX * mCellWidth)
    }

    fun getScrimBackground(): Drawable {
        return mBackground
    }

    override fun verifyDrawable(who: Drawable): Boolean {
        return super.verifyDrawable(who) || who === mBackground
    }

    val shortcutsAndWidgets: ShortcutAndWidgetContainer
        get() = mShortcutsAndWidgets

    fun getChildAt(x: Int, y: Int): View? {
        return mShortcutsAndWidgets.getChildAt(x, y)
    }

    fun animateChildToPosition(
        childOrNull: View?, cellX: Int, cellY: Int, duration: Int,
        delay: Int, permanent: Boolean, adjustOccupied: Boolean
    ): Boolean {
        val clc = shortcutsAndWidgets

        if (clc.indexOfChild(childOrNull) != -1) {
            val child: View = childOrNull!!
            val lp = child.layoutParams as LayoutParams
            val info = child.tag as ItemInfo?

            // We cancel any existing animations
            if (mReorderAnimators.containsKey(lp)) {
                mReorderAnimators[lp]!!.cancel()
                mReorderAnimators.remove(lp)
            }

            val oldX = lp.x
            val oldY = lp.y
            if (adjustOccupied) {
                val occupied = if (permanent) mOccupied else mTmpOccupied
                occupied.markCells(lp.cellX, lp.cellY, lp.cellHSpan, lp.cellVSpan, false)
                occupied.markCells(cellX, cellY, lp.cellHSpan, lp.cellVSpan, true)
            }
            lp.isLockedToGrid = true
            if (permanent) {
                info!!.cellX = cellX
                lp.cellX = cellX
                info.cellY = cellY
                lp.cellY = cellY
            } else {
                lp.tmpCellX = cellX
                lp.tmpCellY = cellY
            }
            clc.setupLp(child)
            lp.isLockedToGrid = false
            val newX = lp.x
            val newY = lp.y

            lp.x = oldX
            lp.y = oldY

            // Exit early if we're not actually moving the view
            if (oldX == newX && oldY == newY) {
                lp.isLockedToGrid = true
                return true
            }

            val va = ValueAnimator.ofFloat(0f, 1f)
            va.duration = duration.toLong()
            mReorderAnimators[lp] = va

            va.addUpdateListener { animation ->
                val r = animation.animatedValue as Float
                lp.x = ((1 - r) * oldX + r * newX).toInt()
                lp.y = ((1 - r) * oldY + r * newY).toInt()
                child.requestLayout()
            }
            va.addListener(object : AnimatorListenerAdapter() {
                var cancelled = false
                override fun onAnimationEnd(animation: Animator) {
                    // If the animation was cancelled, it means that another animation
                    // has interrupted this one, and we don't want to lock the item into
                    // place just yet.
                    if (!cancelled) {
                        lp.isLockedToGrid = true
                        child.requestLayout()
                    }
                    if (mReorderAnimators.containsKey(lp)) {
                        mReorderAnimators.remove(lp)
                    }
                }

                override fun onAnimationCancel(animation: Animator) {
                    cancelled = true
                }
            })
            va.startDelay = delay.toLong()
            va.start()
            return true
        }
        return false
    }

    fun visualizeDropLocation(
        v: View?, outlineProvider: DragPreviewProvider?, cellX: Int, cellY: Int,
        spanX: Int, spanY: Int, resize: Boolean, dragObject: DropTarget.DragObject
    ) {
        val oldDragCellX = mDragCell[0]
        val oldDragCellY = mDragCell[1]

        if (outlineProvider == null || outlineProvider.generatedDragOutline == null) {
            return
        }

        val dragOutline = outlineProvider.generatedDragOutline!!
        if (cellX != oldDragCellX || cellY != oldDragCellY) {
            val dragOffset = dragObject.dragView!!.dragVisualizeOffset
            val dragRegion = dragObject.dragView!!.dragRegion

            mDragCell[0] = cellX
            mDragCell[1] = cellY

            val oldIndex = mDragOutlineCurrent
            mDragOutlineAnims[oldIndex]!!.animateOut()
            mDragOutlineCurrent = (oldIndex + 1) % mDragOutlines.size
            val r = mDragOutlines[mDragOutlineCurrent]!!

            if (resize) {
                cellToRect(cellX, cellY, spanX, spanY, r)
                if (v is LauncherAppWidgetHostView) {
                    val profile = mActivity.wallpaperDeviceProfile
                    Utilities.shrinkRect(r, profile.appWidgetScale.x, profile.appWidgetScale.y)
                }
            } else {
                // Find the top left corner of the rect the object will occupy
                val topLeft = mTmpPoint
                cellToPoint(cellX, cellY, topLeft)

                var left = topLeft[0]
                var top = topLeft[1]

                if (v != null && dragOffset == null) {
                    // When drawing the drag outline, it did not account for margin offsets
                    // added by the view's parent.
                    val lp = v.layoutParams as MarginLayoutParams
                    left += lp.leftMargin
                    top += lp.topMargin

                    // Offsets due to the size difference between the View and the dragOutline.
                    // There is a size difference to account for the outer blur, which may lie
                    // outside the bounds of the view.
                    top += (mCellHeight * spanY - dragOutline.height) / 2
                    // We center about the x axis
                    left += (mCellWidth * spanX - dragOutline.width) / 2
                } else {
                    if (dragOffset != null && dragRegion != null) {
                        // Center the drag region *horizontally* in the cell and apply a drag
                        // outline offset
                        left += dragOffset.x + (mCellWidth * spanX - dragRegion.width()) / 2
                        val cHeight = shortcutsAndWidgets.cellContentHeight
                        val cellPaddingY = Math.max(0f, (mCellHeight - cHeight) / 2f).toInt()
                        top += dragOffset.y + cellPaddingY
                    } else {
                        // Center the drag outline in the cell
                        left += (mCellWidth * spanX - dragOutline.width) / 2
                        top += (mCellHeight * spanY - dragOutline.height) / 2
                    }
                }
                r.set(left, top, left + dragOutline.width, top + dragOutline.height)
            }

            Utilities.scaleRectAboutCenter(r, mChildScale)
            mDragOutlineAnims[mDragOutlineCurrent]!!.tag = dragOutline
            mDragOutlineAnims[mDragOutlineCurrent]!!.animateIn()

            dragObject.stateAnnouncer?.announce(getItemMoveDescription(cellX, cellY))
        }
    }

    @SuppressLint("StringFormatMatches")
    fun getItemMoveDescription(cellX: Int, cellY: Int): String {
        return if (mContainerType == HOTSEAT) {
            context.getString(
                R.string.move_to_hotseat_position,
                Math.max(cellX, cellY) + 1
            )
        } else {
            context.getString(
                R.string.move_to_empty_cell,
                cellY + 1, cellX + 1
            )
        }
    }

    fun clearDragOutlines() {
        val oldIndex = mDragOutlineCurrent
        mDragOutlineAnims[oldIndex]!!.animateOut()
        mDragCell[0] = -1
        mDragCell[1] = -1
    }

    /**
     * Find a vacant area that will fit the given bounds nearest the requested
     * cell location. Uses Euclidean distance to score multiple vacant areas.
     *
     * @param pixelX The X location at which you want to search for a vacant area.
     * @param pixelY The Y location at which you want to search for a vacant area.
     * @param minSpanX The minimum horizontal span required
     * @param minSpanY The minimum vertical span required
     * @param spanX Horizontal span of the object.
     * @param spanY Vertical span of the object.
     * @param result Array in which to place the result, or null (in which case a new array will
     * be allocated)
     * @return The X, Y cell of a vacant area that can contain this object,
     * nearest the requested location.
     */
    fun findNearestVacantArea(
        pixelX: Int, pixelY: Int, minSpanX: Int, minSpanY: Int, spanX: Int,
        spanY: Int, result: IntArray?, resultSpan: IntArray?
    ): IntArray {
        return findNearestArea(
            pixelX, pixelY, minSpanX, minSpanY, spanX, spanY, true,
            result, resultSpan
        )
    }

    private fun lazyInitTempRectStack() {
        if (mTempRectStack.isEmpty()) {
            for (i in 0 until mCountX * mCountY) {
                mTempRectStack.push(Rect())
            }
        }
    }

    private fun recycleTempRects(used: Stack<Rect>) {
        while (!used.isEmpty()) {
            mTempRectStack.push(used.pop())
        }
    }

    /**
     * Find a vacant area that will fit the given bounds nearest the requested
     * cell location. Uses Euclidean distance to score multiple vacant areas.
     *
     * @param pixelX The X location at which you want to search for a vacant area.
     * @param pixelY The Y location at which you want to search for a vacant area.
     * @param minSpanX The minimum horizontal span required
     * @param minSpanY The minimum vertical span required
     * @param spanX Horizontal span of the object.
     * @param spanY Vertical span of the object.
     * @param ignoreOccupied If true, the result can be an occupied cell
     * @param result Array in which to place the result, or null (in which case a new array will
     * be allocated)
     * @return The X, Y cell of a vacant area that can contain this object,
     * nearest the requested location.
     */
    private fun findNearestArea(
        pixelXIn: Int, pixelYIn: Int, minSpanX: Int, minSpanY: Int, spanX: Int,
        spanY: Int, ignoreOccupied: Boolean, result: IntArray?, resultSpan: IntArray?
    ): IntArray {
        lazyInitTempRectStack()

        // For items with a spanX / spanY > 1, the passed in point (pixelX, pixelY) corresponds
        // to the center of the item, but we are searching based on the top-left cell, so
        // we translate the point over to correspond to the top-left.
        val pixelX = (pixelXIn - mCellWidth * (spanX - 1) / 2f).toInt()
        val pixelY = (pixelYIn - mCellHeight * (spanY - 1) / 2f).toInt()

        // Keep track of best-scoring drop area
        val bestXY = result ?: IntArray(2)
        var bestDistance = Double.MAX_VALUE
        val bestRect = Rect(-1, -1, -1, -1)
        val validRegions = Stack<Rect>()

        val countX = mCountX
        val countY = mCountY

        if (minSpanX <= 0 || minSpanY <= 0 || spanX <= 0 || spanY <= 0 ||
            spanX < minSpanX || spanY < minSpanY
        ) {
            return bestXY
        }

        for (y in 0 until countY - (minSpanY - 1)) {
            inner@ for (x in 0 until countX - (minSpanX - 1)) {
                var ySize = -1
                var xSize = -1
                if (ignoreOccupied) {
                    // First, let's see if this thing fits anywhere
                    for (i in 0 until minSpanX) {
                        for (j in 0 until minSpanY) {
                            if (mOccupied.cells[x + i][y + j]) {
                                continue@inner
                            }
                        }
                    }
                    xSize = minSpanX
                    ySize = minSpanY

                    // We know that the item will fit at _some_ acceptable size, now let's see
                    // how big we can make it. We'll alternate between incrementing x and y spans
                    // until we hit a limit.
                    var incX = true
                    var hitMaxX = xSize >= spanX
                    var hitMaxY = ySize >= spanY
                    while (!(hitMaxX && hitMaxY)) {
                        if (incX && !hitMaxX) {
                            for (j in 0 until ySize) {
                                if (x + xSize > countX - 1 || mOccupied.cells[x + xSize][y + j]) {
                                    // We can't move out horizontally
                                    hitMaxX = true
                                }
                            }
                            if (!hitMaxX) {
                                xSize++
                            }
                        } else if (!hitMaxY) {
                            for (i in 0 until xSize) {
                                if (y + ySize > countY - 1 || mOccupied.cells[x + i][y + ySize]) {
                                    // We can't move out vertically
                                    hitMaxY = true
                                }
                            }
                            if (!hitMaxY) {
                                ySize++
                            }
                        }
                        hitMaxX = hitMaxX or (xSize >= spanX)
                        hitMaxY = hitMaxY or (ySize >= spanY)
                        incX = !incX
                    }
                }
                val cellXY = mTmpPoint
                cellToCenterPoint(x, y, cellXY)

                // We verify that the current rect is not a sub-rect of any of our previous
                // candidates. In this case, the current rect is disqualified in favour of the
                // containing rect.
                val currentRect = mTempRectStack.pop()
                currentRect.set(x, y, x + xSize, y + ySize)
                var contained = false
                for (r in validRegions) {
                    if (r.contains(currentRect)) {
                        contained = true
                        break
                    }
                }
                validRegions.push(currentRect)
                val distance = Math.hypot(
                    (cellXY[0] - pixelX).toDouble(), (cellXY[1] - pixelY).toDouble()
                )

                if (distance <= bestDistance && !contained || currentRect.contains(bestRect)) {
                    bestDistance = distance
                    bestXY[0] = x
                    bestXY[1] = y
                    if (resultSpan != null) {
                        resultSpan[0] = xSize
                        resultSpan[1] = ySize
                    }
                    bestRect.set(currentRect)
                }
            }
        }

        // Return -1, -1 if no suitable location found
        if (bestDistance == Double.MAX_VALUE) {
            bestXY[0] = -1
            bestXY[1] = -1
        }
        recycleTempRects(validRegions)
        return bestXY
    }

    /**
     * Find a vacant area that will fit the given bounds nearest the requested
     * cell location, and will also weigh in a suggested direction vector of the
     * desired location. This method computers distance based on unit grid distances,
     * not pixel distances.
     *
     * @param cellX The X cell nearest to which you want to search for a vacant area.
     * @param cellY The Y cell nearest which you want to search for a vacant area.
     * @param spanX Horizontal span of the object.
     * @param spanY Vertical span of the object.
     * @param direction The favored direction in which the views should move from x, y
     * @param occupied The array which represents which cells in the CellLayout are occupied
     * @param blockOccupied The array which represents which cells in the specified block (cellX,
     * cellY, spanX, spanY) are occupied. This is used when try to move a group of views.
     * @param result Array in which to place the result, or null (in which case a new array will
     * be allocated)
     * @return The X, Y cell of a vacant area that can contain this object,
     * nearest the requested location.
     */
    private fun findNearestArea(
        cellX: Int, cellY: Int, spanX: Int, spanY: Int, direction: IntArray,
        occupied: Array<BooleanArray>, blockOccupied: Array<BooleanArray>?, result: IntArray?
    ): IntArray {
        // Keep track of best-scoring drop area
        val bestXY = result ?: IntArray(2)
        var bestDistance = Float.MAX_VALUE
        var bestDirectionScore = Int.MIN_VALUE

        val countX = mCountX
        val countY = mCountY

        for (y in 0 until countY - (spanY - 1)) {
            inner@ for (x in 0 until countX - (spanX - 1)) {
                // First, let's see if this thing fits anywhere
                for (i in 0 until spanX) {
                    for (j in 0 until spanY) {
                        if (occupied[x + i][y + j] && (blockOccupied == null || blockOccupied[i][j])) {
                            continue@inner
                        }
                    }
                }

                val distance = Math.hypot((x - cellX).toDouble(), (y - cellY).toDouble()).toFloat()
                val curDirection = mTmpPoint
                computeDirectionVector((x - cellX).toFloat(), (y - cellY).toFloat(), curDirection)
                // The direction score is just the dot product of the two candidate direction
                // and that passed in.
                val curDirectionScore = direction[0] * curDirection[0] +
                        direction[1] * curDirection[1]
                if (java.lang.Float.compare(distance, bestDistance) < 0 ||
                    (java.lang.Float.compare(distance, bestDistance) == 0
                            && curDirectionScore > bestDirectionScore)
                ) {
                    bestDistance = distance
                    bestDirectionScore = curDirectionScore
                    bestXY[0] = x
                    bestXY[1] = y
                }
            }
        }

        // Return -1, -1 if no suitable location found
        if (bestDistance == Float.MAX_VALUE) {
            bestXY[0] = -1
            bestXY[1] = -1
        }
        return bestXY
    }

    private fun addViewToTempLocation(
        v: View, rectOccupiedByPotentialDrop: Rect,
        direction: IntArray, currentState: ItemConfiguration
    ): Boolean {
        val c = currentState.map[v]!!
        var success = false
        mTmpOccupied.markCells(c, false)
        mTmpOccupied.markCells(rectOccupiedByPotentialDrop, true)

        findNearestArea(
            c.cellX, c.cellY, c.spanX, c.spanY, direction,
            mTmpOccupied.cells, null, mTempLocation
        )

        if (mTempLocation[0] >= 0 && mTempLocation[1] >= 0) {
            c.cellX = mTempLocation[0]
            c.cellY = mTempLocation[1]
            success = true
        }
        mTmpOccupied.markCells(c, true)
        return success
    }

    /**
     * This helper class defines a cluster of views. It helps with defining complex edges
     * of the cluster and determining how those edges interact with other views. The edges
     * essentially define a fine-grained boundary around the cluster of views -- like a more
     * precise version of a bounding box.
     */
    private inner class ViewCluster(views: ArrayList<View>, val config: ItemConfiguration) {

        @Suppress("UNCHECKED_CAST")
        val views: ArrayList<View> = views.clone() as ArrayList<View>
        private val mBoundingRect = Rect()

        val leftEdge = IntArray(mCountY)
        val rightEdge = IntArray(mCountY)
        val topEdge = IntArray(mCountX)
        val bottomEdge = IntArray(mCountX)
        var dirtyEdges = 0
        var boundingRectDirty = false

        val comparator = PositionComparator()

        init {
            resetEdges()
        }

        fun resetEdges() {
            for (i in 0 until mCountX) {
                topEdge[i] = -1
                bottomEdge[i] = -1
            }
            for (i in 0 until mCountY) {
                leftEdge[i] = -1
                rightEdge[i] = -1
            }
            dirtyEdges = LEFT or TOP or RIGHT or BOTTOM
            boundingRectDirty = true
        }

        fun computeEdge(which: Int) {
            val count = views.size
            for (i in 0 until count) {
                val cs = config.map[views[i]]!!
                when (which) {
                    LEFT -> {
                        val left = cs.cellX
                        for (j in cs.cellY until cs.cellY + cs.spanY) {
                            if (left < leftEdge[j] || leftEdge[j] < 0) {
                                leftEdge[j] = left
                            }
                        }
                    }
                    RIGHT -> {
                        val right = cs.cellX + cs.spanX
                        for (j in cs.cellY until cs.cellY + cs.spanY) {
                            if (right > rightEdge[j]) {
                                rightEdge[j] = right
                            }
                        }
                    }
                    TOP -> {
                        val top = cs.cellY
                        for (j in cs.cellX until cs.cellX + cs.spanX) {
                            if (top < topEdge[j] || topEdge[j] < 0) {
                                topEdge[j] = top
                            }
                        }
                    }
                    BOTTOM -> {
                        val bottom = cs.cellY + cs.spanY
                        for (j in cs.cellX until cs.cellX + cs.spanX) {
                            if (bottom > bottomEdge[j]) {
                                bottomEdge[j] = bottom
                            }
                        }
                    }
                }
            }
        }

        fun isViewTouchingEdge(v: View, whichEdge: Int): Boolean {
            val cs = config.map[v]!!

            if ((dirtyEdges and whichEdge) == whichEdge) {
                computeEdge(whichEdge)
                dirtyEdges = dirtyEdges and whichEdge.inv()
            }

            when (whichEdge) {
                LEFT -> for (i in cs.cellY until cs.cellY + cs.spanY) {
                    if (leftEdge[i] == cs.cellX + cs.spanX) {
                        return true
                    }
                }
                RIGHT -> for (i in cs.cellY until cs.cellY + cs.spanY) {
                    if (rightEdge[i] == cs.cellX) {
                        return true
                    }
                }
                TOP -> for (i in cs.cellX until cs.cellX + cs.spanX) {
                    if (topEdge[i] == cs.cellY + cs.spanY) {
                        return true
                    }
                }
                BOTTOM -> for (i in cs.cellX until cs.cellX + cs.spanX) {
                    if (bottomEdge[i] == cs.cellY) {
                        return true
                    }
                }
            }
            return false
        }

        fun shift(whichEdge: Int, delta: Int) {
            for (v in views) {
                val c = config.map[v]!!
                when (whichEdge) {
                    LEFT -> c.cellX -= delta
                    RIGHT -> c.cellX += delta
                    TOP -> c.cellY -= delta
                    BOTTOM -> c.cellY += delta
                    else -> c.cellY += delta
                }
            }
            resetEdges()
        }

        fun addView(v: View) {
            views.add(v)
            resetEdges()
        }

        fun getBoundingRect(): Rect {
            if (boundingRectDirty) {
                config.getBoundingRectForViews(views, mBoundingRect)
            }
            return mBoundingRect
        }

        inner class PositionComparator : Comparator<View> {
            var whichEdge = 0
            override fun compare(left: View, right: View): Int {
                val l = config.map[left]!!
                val r = config.map[right]!!
                return when (whichEdge) {
                    LEFT -> r.cellX + r.spanX - (l.cellX + l.spanX)
                    RIGHT -> l.cellX - r.cellX
                    TOP -> r.cellY + r.spanY - (l.cellY + l.spanY)
                    BOTTOM -> l.cellY - r.cellY
                    else -> l.cellY - r.cellY
                }
            }
        }

        fun sortConfigurationForEdgePush(edge: Int) {
            comparator.whichEdge = edge
            Collections.sort(config.sortedViews, comparator)
        }
    }

    private fun pushViewsToTempLocation(
        views: ArrayList<View>, rectOccupiedByPotentialDrop: Rect,
        direction: IntArray, dragView: View?, currentState: ItemConfiguration
    ): Boolean {

        val cluster = ViewCluster(views, currentState)
        var clusterRect = cluster.getBoundingRect()
        val whichEdge: Int
        var pushDistance: Int
        var fail = false

        // Determine the edge of the cluster that will be leading the push and how far
        // the cluster must be shifted.
        if (direction[0] < 0) {
            whichEdge = LEFT
            pushDistance = clusterRect.right - rectOccupiedByPotentialDrop.left
        } else if (direction[0] > 0) {
            whichEdge = RIGHT
            pushDistance = rectOccupiedByPotentialDrop.right - clusterRect.left
        } else if (direction[1] < 0) {
            whichEdge = TOP
            pushDistance = clusterRect.bottom - rectOccupiedByPotentialDrop.top
        } else {
            whichEdge = BOTTOM
            pushDistance = rectOccupiedByPotentialDrop.bottom - clusterRect.top
        }

        // Break early for invalid push distance.
        if (pushDistance <= 0) {
            return false
        }

        // Mark the occupied state as false for the group of views we want to move.
        for (v in views) {
            val c = currentState.map[v]!!
            mTmpOccupied.markCells(c, false)
        }

        // We save the current configuration -- if we fail to find a solution we will revert
        // to the initial state. The process of finding a solution modifies the configuration
        // in place, hence the need for revert in the failure case.
        currentState.save()

        // The pushing algorithm is simplified by considering the views in the order in which
        // they would be pushed by the cluster. For example, if the cluster is leading with its
        // left edge, we consider sort the views by their right edge, from right to left.
        cluster.sortConfigurationForEdgePush(whichEdge)

        while (pushDistance > 0 && !fail) {
            for (v in currentState.sortedViews) {
                // For each view that isn't in the cluster, we see if the leading edge of the
                // cluster is contacting the edge of that view. If so, we add that view to the
                // cluster.
                if (!cluster.views.contains(v) && v !== dragView) {
                    if (cluster.isViewTouchingEdge(v, whichEdge)) {
                        val lp = v.layoutParams as LayoutParams
                        if (!lp.canReorder) {
                            // The push solution includes the all apps button, this is not viable.
                            fail = true
                            break
                        }
                        cluster.addView(v)
                        val c = currentState.map[v]!!

                        // Adding view to cluster, mark it as not occupied.
                        mTmpOccupied.markCells(c, false)
                    }
                }
            }
            pushDistance--

            // The cluster has been completed, now we move the whole thing over in the appropriate
            // direction.
            cluster.shift(whichEdge, 1)
        }

        var foundSolution = false
        clusterRect = cluster.getBoundingRect()

        // Due to the nature of the algorithm, the only check required to verify a valid solution
        // is to ensure that completed shifted cluster lies completely within the cell layout.
        if (!fail && clusterRect.left >= 0 && clusterRect.right <= mCountX && clusterRect.top >= 0 &&
            clusterRect.bottom <= mCountY
        ) {
            foundSolution = true
        } else {
            currentState.restore()
        }

        // In either case, we set the occupied array as marked for the location of the views
        for (v in cluster.views) {
            val c = currentState.map[v]!!
            mTmpOccupied.markCells(c, true)
        }

        return foundSolution
    }

    private fun addViewsToTempLocation(
        views: ArrayList<View>, rectOccupiedByPotentialDrop: Rect,
        direction: IntArray, dragView: View?, currentState: ItemConfiguration
    ): Boolean {
        if (views.size == 0) return true

        var success = false
        val boundingRect = Rect()
        // We construct a rect which represents the entire group of views passed in
        currentState.getBoundingRectForViews(views, boundingRect)

        // Mark the occupied state as false for the group of views we want to move.
        for (v in views) {
            val c = currentState.map[v]!!
            mTmpOccupied.markCells(c, false)
        }

        val blockOccupied = GridOccupancy(boundingRect.width(), boundingRect.height())
        val top = boundingRect.top
        val left = boundingRect.left
        // We mark more precisely which parts of the bounding rect are truly occupied, allowing
        // for interlocking.
        for (v in views) {
            val c = currentState.map[v]!!
            blockOccupied.markCells(c.cellX - left, c.cellY - top, c.spanX, c.spanY, true)
        }

        mTmpOccupied.markCells(rectOccupiedByPotentialDrop, true)

        findNearestArea(
            boundingRect.left, boundingRect.top, boundingRect.width(),
            boundingRect.height(), direction,
            mTmpOccupied.cells, blockOccupied.cells, mTempLocation
        )

        // If we successfuly found a location by pushing the block of views, we commit it
        if (mTempLocation[0] >= 0 && mTempLocation[1] >= 0) {
            val deltaX = mTempLocation[0] - boundingRect.left
            val deltaY = mTempLocation[1] - boundingRect.top
            for (v in views) {
                val c = currentState.map[v]!!
                c.cellX += deltaX
                c.cellY += deltaY
            }
            success = true
        }

        // In either case, we set the occupied array as marked for the location of the views
        for (v in views) {
            val c = currentState.map[v]!!
            mTmpOccupied.markCells(c, true)
        }
        return success
    }

    // This method tries to find a reordering solution which satisfies the push mechanic by trying
    // to push items in each of the cardinal directions, in an order based on the direction vector
    // passed.
    private fun attemptPushInDirection(
        intersectingViews: ArrayList<View>, occupied: Rect,
        direction: IntArray, ignoreView: View?, solution: ItemConfiguration
    ): Boolean {
        if (Math.abs(direction[0]) + Math.abs(direction[1]) > 1) {
            // If the direction vector has two non-zero components, we try pushing
            // separately in each of the components.
            var temp = direction[1]
            direction[1] = 0

            if (pushViewsToTempLocation(
                    intersectingViews, occupied, direction,
                    ignoreView, solution
                )
            ) {
                return true
            }
            direction[1] = temp
            temp = direction[0]
            direction[0] = 0

            if (pushViewsToTempLocation(
                    intersectingViews, occupied, direction,
                    ignoreView, solution
                )
            ) {
                return true
            }
            // Revert the direction
            direction[0] = temp

            // Now we try pushing in each component of the opposite direction
            direction[0] *= -1
            direction[1] *= -1
            temp = direction[1]
            direction[1] = 0
            if (pushViewsToTempLocation(
                    intersectingViews, occupied, direction,
                    ignoreView, solution
                )
            ) {
                return true
            }

            direction[1] = temp
            temp = direction[0]
            direction[0] = 0
            if (pushViewsToTempLocation(
                    intersectingViews, occupied, direction,
                    ignoreView, solution
                )
            ) {
                return true
            }
            // revert the direction
            direction[0] = temp
            direction[0] *= -1
            direction[1] *= -1

        } else {
            // If the direction vector has a single non-zero component, we push first in the
            // direction of the vector
            if (pushViewsToTempLocation(
                    intersectingViews, occupied, direction,
                    ignoreView, solution
                )
            ) {
                return true
            }
            // Then we try the opposite direction
            direction[0] *= -1
            direction[1] *= -1
            if (pushViewsToTempLocation(
                    intersectingViews, occupied, direction,
                    ignoreView, solution
                )
            ) {
                return true
            }
            // Switch the direction back
            direction[0] *= -1
            direction[1] *= -1

            // If we have failed to find a push solution with the above, then we try
            // to find a solution by pushing along the perpendicular axis.

            // Swap the components
            var temp = direction[1]
            direction[1] = direction[0]
            direction[0] = temp
            if (pushViewsToTempLocation(
                    intersectingViews, occupied, direction,
                    ignoreView, solution
                )
            ) {
                return true
            }

            // Then we try the opposite direction
            direction[0] *= -1
            direction[1] *= -1
            if (pushViewsToTempLocation(
                    intersectingViews, occupied, direction,
                    ignoreView, solution
                )
            ) {
                return true
            }
            // Switch the direction back
            direction[0] *= -1
            direction[1] *= -1

            // Swap the components back
            temp = direction[1]
            direction[1] = direction[0]
            direction[0] = temp
        }
        return false
    }

    private fun rearrangementExists(
        cellX: Int, cellY: Int, spanX: Int, spanY: Int, direction: IntArray,
        ignoreView: View?, solution: ItemConfiguration
    ): Boolean {
        // Return early if get invalid cell positions
        if (cellX < 0 || cellY < 0) return false

        mIntersectingViews.clear()
        mOccupiedRect.set(cellX, cellY, cellX + spanX, cellY + spanY)

        // Mark the desired location of the view currently being dragged.
        if (ignoreView != null) {
            val c = solution.map[ignoreView]
            if (c != null) {
                c.cellX = cellX
                c.cellY = cellY
            }
        }
        val r0 = Rect(cellX, cellY, cellX + spanX, cellY + spanY)
        val r1 = Rect()
        for (child in solution.map.keys) {
            if (child === ignoreView) continue
            val c = solution.map[child]!!
            val lp = child.layoutParams as LayoutParams
            r1.set(c.cellX, c.cellY, c.cellX + c.spanX, c.cellY + c.spanY)
            if (Rect.intersects(r0, r1)) {
                if (!lp.canReorder) {
                    return false
                }
                mIntersectingViews.add(child)
            }
        }

        solution.intersectingViews = ArrayList(mIntersectingViews)

        // First we try to find a solution which respects the push mechanic. That is,
        // we try to find a solution such that no displaced item travels through another item
        // without also displacing that item.
        if (attemptPushInDirection(
                mIntersectingViews, mOccupiedRect, direction, ignoreView,
                solution
            )
        ) {
            return true
        }

        // Next we try moving the views as a block, but without requiring the push mechanic.
        if (addViewsToTempLocation(
                mIntersectingViews, mOccupiedRect, direction, ignoreView,
                solution
            )
        ) {
            return true
        }

        // Ok, they couldn't move as a block, let's move them individually
        for (v in mIntersectingViews) {
            if (!addViewToTempLocation(v, mOccupiedRect, direction, solution)) {
                return false
            }
        }
        return true
    }

    /*
     * Returns a pair (x, y), where x,y are in {-1, 0, 1} corresponding to vector between
     * the provided point and the provided cell
     */
    private fun computeDirectionVector(deltaX: Float, deltaY: Float, result: IntArray) {
        val angle = Math.atan((deltaY / deltaX).toDouble())

        result[0] = 0
        result[1] = 0
        if (Math.abs(Math.cos(angle)) > 0.5f) {
            result[0] = Math.signum(deltaX).toInt()
        }
        if (Math.abs(Math.sin(angle)) > 0.5f) {
            result[1] = Math.signum(deltaY).toInt()
        }
    }

    private fun findReorderSolution(
        pixelX: Int, pixelY: Int, minSpanX: Int, minSpanY: Int,
        spanX: Int, spanY: Int, direction: IntArray, dragView: View?, decX: Boolean,
        solution: ItemConfiguration
    ): ItemConfiguration {
        // Copy the current state into the solution. This solution will be manipulated as necessary.
        copyCurrentStateToSolution(solution, false)
        // Copy the current occupied array into the temporary occupied array. This array will be
        // manipulated as necessary to find a solution.
        mOccupied.copyTo(mTmpOccupied)

        // We find the nearest cell into which we would place the dragged item, assuming there's
        // nothing in its way.
        var result = IntArray(2)
        result = findNearestArea(pixelX, pixelY, spanX, spanY, result)

        // First we try the exact nearest position of the item being dragged,
        // we will then want to try to move this around to other neighbouring positions
        val success = rearrangementExists(
            result[0], result[1], spanX, spanY, direction, dragView,
            solution
        )

        if (!success) {
            // We try shrinking the widget down to size in an alternating pattern, shrink 1 in
            // x, then 1 in y etc.
            if (spanX > minSpanX && (minSpanY == spanY || decX)) {
                return findReorderSolution(
                    pixelX, pixelY, minSpanX, minSpanY, spanX - 1, spanY,
                    direction, dragView, false, solution
                )
            } else if (spanY > minSpanY) {
                return findReorderSolution(
                    pixelX, pixelY, minSpanX, minSpanY, spanX, spanY - 1,
                    direction, dragView, true, solution
                )
            }
            solution.isSolution = false
        } else {
            solution.isSolution = true
            solution.cellX = result[0]
            solution.cellY = result[1]
            solution.spanX = spanX
            solution.spanY = spanY
        }
        return solution
    }

    private fun copyCurrentStateToSolution(solution: ItemConfiguration, temp: Boolean) {
        val childCount = mShortcutsAndWidgets.childCount
        for (i in 0 until childCount) {
            val child = mShortcutsAndWidgets.getChildAt(i)
            val lp = child.layoutParams as LayoutParams
            val c: CellAndSpan = if (temp) {
                CellAndSpan(lp.tmpCellX, lp.tmpCellY, lp.cellHSpan, lp.cellVSpan)
            } else {
                CellAndSpan(lp.cellX, lp.cellY, lp.cellHSpan, lp.cellVSpan)
            }
            solution.add(child, c)
        }
    }

    private fun copySolutionToTempState(solution: ItemConfiguration, dragView: View?) {
        mTmpOccupied.clear()

        val childCount = mShortcutsAndWidgets.childCount
        for (i in 0 until childCount) {
            val child = mShortcutsAndWidgets.getChildAt(i)
            if (child === dragView) continue
            val lp = child.layoutParams as LayoutParams
            val c = solution.map[child]
            if (c != null) {
                lp.tmpCellX = c.cellX
                lp.tmpCellY = c.cellY
                lp.cellHSpan = c.spanX
                lp.cellVSpan = c.spanY
                mTmpOccupied.markCells(c, true)
            }
        }
        mTmpOccupied.markCells(solution, true)
    }

    private fun animateItemsToSolution(
        solution: ItemConfiguration, dragView: View?, commitDragView: Boolean
    ) {

        val occupied = if (DESTRUCTIVE_REORDER) mOccupied else mTmpOccupied
        occupied.clear()

        val childCount = mShortcutsAndWidgets.childCount
        for (i in 0 until childCount) {
            val child = mShortcutsAndWidgets.getChildAt(i)
            if (child === dragView) continue
            val c = solution.map[child]
            if (c != null) {
                animateChildToPosition(
                    child, c.cellX, c.cellY, REORDER_ANIMATION_DURATION, 0,
                    DESTRUCTIVE_REORDER, false
                )
                occupied.markCells(c, true)
            }
        }
        if (commitDragView) {
            occupied.markCells(solution, true)
        }
    }

    // This method starts or changes the reorder preview animations
    private fun beginOrAdjustReorderPreviewAnimations(
        solution: ItemConfiguration,
        dragView: View?, delay: Int, mode: Int
    ) {
        val childCount = mShortcutsAndWidgets.childCount
        for (i in 0 until childCount) {
            val child = mShortcutsAndWidgets.getChildAt(i)
            if (child === dragView) continue
            val c = solution.map[child]
            val skip = mode == MODE_HINT &&
                    solution.intersectingViews != null &&
                    !solution.intersectingViews!!.contains(child)

            val lp = child.layoutParams as LayoutParams
            if (c != null && !skip) {
                val rha = ReorderPreviewAnimation(
                    child, mode, lp.cellX,
                    lp.cellY, c.cellX, c.cellY, c.spanX, c.spanY
                )
                rha.animate()
            }
        }
    }

    // Class which represents the reorder preview animations. These animations show that an item is
    // in a temporary state, and hint at where the item will return to.
    inner class ReorderPreviewAnimation(
        @JvmField val child: View, @JvmField val mode: Int, cellX0: Int, cellY0: Int,
        cellX1: Int, cellY1: Int, spanX: Int, spanY: Int
    ) {
        var finalDeltaX = 0f
        var finalDeltaY = 0f
        var initDeltaX = 0f
        var initDeltaY = 0f
        val finalScale: Float
        var initScale = 0f
        var repeating = false

        private var mAnimationProgress = 0f
        var a: ValueAnimator? = null

        init {
            regionToCenterPoint(cellX0, cellY0, spanX, spanY, mTmpPoint)
            val x0 = mTmpPoint[0]
            val y0 = mTmpPoint[1]
            regionToCenterPoint(cellX1, cellY1, spanX, spanY, mTmpPoint)
            val x1 = mTmpPoint[0]
            val y1 = mTmpPoint[1]
            val dX = x1 - x0
            val dY = y1 - y0

            setInitialAnimationValues(false)
            finalScale = (mChildScale - CHILD_DIVIDEND / child.width) * initScale
            finalDeltaX = initDeltaX
            finalDeltaY = initDeltaY
            val dir = if (mode == MODE_HINT) -1 else 1
            if (dX == dY && dX == 0) {
            } else {
                if (dY == 0) {
                    finalDeltaX += -dir * Math.signum(dX.toFloat()) * mReorderPreviewAnimationMagnitude
                } else if (dX == 0) {
                    finalDeltaY += -dir * Math.signum(dY.toFloat()) * mReorderPreviewAnimationMagnitude
                } else {
                    val angle = Math.atan((dY.toFloat() / dX).toDouble())
                    finalDeltaX += (-dir * Math.signum(dX.toFloat()) *
                            Math.abs(Math.cos(angle) * mReorderPreviewAnimationMagnitude)).toInt()
                    finalDeltaY += (-dir * Math.signum(dY.toFloat()) *
                            Math.abs(Math.sin(angle) * mReorderPreviewAnimationMagnitude)).toInt()
                }
            }
        }

        fun setInitialAnimationValues(restoreOriginalValues: Boolean) {
            if (restoreOriginalValues) {
                if (child is LauncherAppWidgetHostView) {
                    initScale = child.scaleToFit
                    initDeltaX = child.translationForCentering.x
                    initDeltaY = child.translationForCentering.y
                } else {
                    initScale = mChildScale
                    initDeltaX = 0f
                    initDeltaY = 0f
                }
            } else {
                initScale = child.scaleX
                initDeltaX = child.translationX
                initDeltaY = child.translationY
            }
        }

        fun animate() {
            val noMovement = finalDeltaX == initDeltaX && finalDeltaY == initDeltaY

            if (mShakeAnimators.containsKey(child)) {
                val oldAnimation = mShakeAnimators[child]!!
                oldAnimation.cancel()
                mShakeAnimators.remove(child)
                if (noMovement) {
                    completeAnimationImmediately()
                    return
                }
            }
            if (noMovement) {
                return
            }
            val va: ValueAnimator = ObjectAnimator.ofFloat(this, ANIMATION_PROGRESS, 0f, 1f)
            a = va

            // Animations are disabled in power save mode, causing the repeated animation to jump
            // spastically between beginning and end states. Since this looks bad, we don't repeat
            // the animation in power save mode.
            if (Utilities.areAnimationsEnabled(context)) {
                va.repeatMode = ValueAnimator.REVERSE
                va.repeatCount = ValueAnimator.INFINITE
            }

            va.duration = (if (mode == MODE_HINT) HINT_DURATION else PREVIEW_DURATION).toLong()
            va.startDelay = (Math.random() * 60).toInt().toLong()
            va.addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationRepeat(animation: Animator) {
                    // We make sure to end only after a full period
                    setInitialAnimationValues(true)
                    repeating = true
                }
            })
            mShakeAnimators[child] = this
            va.start()
        }

        fun getAnimationProgress(): Float = mAnimationProgress

        fun setAnimationProgress(progress: Float) {
            mAnimationProgress = progress
            val r1 = if (mode == MODE_HINT && repeating) 1.0f else mAnimationProgress
            val x = r1 * finalDeltaX + (1 - r1) * initDeltaX
            val y = r1 * finalDeltaY + (1 - r1) * initDeltaY
            child.translationX = x
            child.translationY = y
            val s = mAnimationProgress * finalScale + (1 - mAnimationProgress) * initScale
            child.scaleX = s
            child.scaleY = s
        }

        fun cancel() {
            a?.cancel()
        }

        @Thunk
        fun completeAnimationImmediately() {
            a?.cancel()

            setInitialAnimationValues(true)
            val anim: ValueAnimator = PropertyListBuilder()
                .scale(initScale)
                .translationX(initDeltaX)
                .translationY(initDeltaY)
                .build(child)
                .setDuration(REORDER_ANIMATION_DURATION.toLong())
            a = anim
            Launcher.cast<Launcher>(mActivity).dragController.addFirstFrameAnimationHelper(anim)
            anim.interpolator = DEACCEL_1_5
            anim.start()
        }
    }

    private fun completeAndClearReorderPreviewAnimations() {
        for (a in mShakeAnimators.values) {
            a.completeAnimationImmediately()
        }
        mShakeAnimators.clear()
    }

    private fun commitTempPlacement() {
        mTmpOccupied.copyTo(mOccupied)

        var screenId = Launcher.cast<Launcher>(mActivity).workspace.getIdForScreen(this)
        var container = Favorites.CONTAINER_DESKTOP

        if (mContainerType == HOTSEAT) {
            screenId = -1
            container = Favorites.CONTAINER_HOTSEAT
        }

        val childCount = mShortcutsAndWidgets.childCount
        for (i in 0 until childCount) {
            val child = mShortcutsAndWidgets.getChildAt(i)
            val lp = child.layoutParams as LayoutParams
            val info = child.tag as ItemInfo?
            // We do a null check here because the item info can be null in the case of the
            // AllApps button in the hotseat.
            if (info != null) {
                val requiresDbUpdate = (info.cellX != lp.tmpCellX
                        || info.cellY != lp.tmpCellY || info.spanX != lp.cellHSpan
                        || info.spanY != lp.cellVSpan)

                lp.cellX = lp.tmpCellX
                info.cellX = lp.cellX
                lp.cellY = lp.tmpCellY
                info.cellY = lp.cellY
                info.spanX = lp.cellHSpan
                info.spanY = lp.cellVSpan

                if (requiresDbUpdate) {
                    Launcher.cast<Launcher>(mActivity).modelWriter.modifyItemInDatabase(
                        info, container,
                        screenId, info.cellX, info.cellY, info.spanX, info.spanY
                    )
                }
            }
        }
    }

    private fun setUseTempCoords(useTempCoords: Boolean) {
        val childCount = mShortcutsAndWidgets.childCount
        for (i in 0 until childCount) {
            val lp = mShortcutsAndWidgets.getChildAt(i).layoutParams as LayoutParams
            lp.useTmpCoords = useTempCoords
        }
    }

    private fun findConfigurationNoShuffle(
        pixelX: Int, pixelY: Int, minSpanX: Int, minSpanY: Int,
        spanX: Int, spanY: Int, dragView: View?, solution: ItemConfiguration
    ): ItemConfiguration {
        val result = IntArray(2)
        val resultSpan = IntArray(2)
        findNearestVacantArea(
            pixelX, pixelY, minSpanX, minSpanY, spanX, spanY, result,
            resultSpan
        )
        if (result[0] >= 0 && result[1] >= 0) {
            copyCurrentStateToSolution(solution, false)
            solution.cellX = result[0]
            solution.cellY = result[1]
            solution.spanX = resultSpan[0]
            solution.spanY = resultSpan[1]
            solution.isSolution = true
        } else {
            solution.isSolution = false
        }
        return solution
    }

    /* This seems like it should be obvious and straight-forward, but when the direction vector
    needs to match with the notion of the dragView pushing other views, we have to employ
    a slightly more subtle notion of the direction vector. The question is what two points is
    the vector between? The center of the dragView and its desired destination? Not quite, as
    this doesn't necessarily coincide with the interaction of the dragView and items occupying
    those cells. Instead we use some heuristics to often lock the vector to up, down, left
    or right, which helps make pushing feel right.
    */
    private fun getDirectionVectorForDrop(
        dragViewCenterX: Int, dragViewCenterY: Int, spanX: Int,
        spanY: Int, dragView: View?, resultDirection: IntArray
    ) {
        val targetDestination = IntArray(2)

        findNearestArea(dragViewCenterX, dragViewCenterY, spanX, spanY, targetDestination)
        val dragRect = Rect()
        regionToRect(targetDestination[0], targetDestination[1], spanX, spanY, dragRect)
        dragRect.offset(dragViewCenterX - dragRect.centerX(), dragViewCenterY - dragRect.centerY())

        val dropRegionRect = Rect()
        getViewsIntersectingRegion(
            targetDestination[0], targetDestination[1], spanX, spanY,
            dragView, dropRegionRect, mIntersectingViews
        )

        val dropRegionSpanX = dropRegionRect.width()
        val dropRegionSpanY = dropRegionRect.height()

        regionToRect(
            dropRegionRect.left, dropRegionRect.top, dropRegionRect.width(),
            dropRegionRect.height(), dropRegionRect
        )

        var deltaX = (dropRegionRect.centerX() - dragViewCenterX) / spanX
        var deltaY = (dropRegionRect.centerY() - dragViewCenterY) / spanY

        if (dropRegionSpanX == mCountX || spanX == mCountX) {
            deltaX = 0
        }
        if (dropRegionSpanY == mCountY || spanY == mCountY) {
            deltaY = 0
        }

        if (deltaX == 0 && deltaY == 0) {
            // No idea what to do, give a random direction.
            resultDirection[0] = 1
            resultDirection[1] = 0
        } else {
            computeDirectionVector(deltaX.toFloat(), deltaY.toFloat(), resultDirection)
        }
    }

    // For a given cell and span, fetch the set of views intersecting the region.
    private fun getViewsIntersectingRegion(
        cellX: Int, cellY: Int, spanX: Int, spanY: Int,
        dragView: View?, boundingRect: Rect?, intersectingViews: ArrayList<View>
    ) {
        boundingRect?.set(cellX, cellY, cellX + spanX, cellY + spanY)
        intersectingViews.clear()
        val r0 = Rect(cellX, cellY, cellX + spanX, cellY + spanY)
        val r1 = Rect()
        val count = mShortcutsAndWidgets.childCount
        for (i in 0 until count) {
            val child = mShortcutsAndWidgets.getChildAt(i)
            if (child === dragView) continue
            val lp = child.layoutParams as LayoutParams
            r1.set(lp.cellX, lp.cellY, lp.cellX + lp.cellHSpan, lp.cellY + lp.cellVSpan)
            if (Rect.intersects(r0, r1)) {
                mIntersectingViews.add(child)
                boundingRect?.union(r1)
            }
        }
    }

    fun isNearestDropLocationOccupied(
        pixelX: Int, pixelY: Int, spanX: Int, spanY: Int,
        dragView: View?, result: IntArray?
    ): Boolean {
        val r = findNearestArea(pixelX, pixelY, spanX, spanY, result)
        getViewsIntersectingRegion(
            r[0], r[1], spanX, spanY, dragView, null,
            mIntersectingViews
        )
        return !mIntersectingViews.isEmpty()
    }

    fun revertTempState() {
        completeAndClearReorderPreviewAnimations()
        if (isItemPlacementDirty() && !DESTRUCTIVE_REORDER) {
            val count = mShortcutsAndWidgets.childCount
            for (i in 0 until count) {
                val child = mShortcutsAndWidgets.getChildAt(i)
                val lp = child.layoutParams as LayoutParams
                if (lp.tmpCellX != lp.cellX || lp.tmpCellY != lp.cellY) {
                    lp.tmpCellX = lp.cellX
                    lp.tmpCellY = lp.cellY
                    animateChildToPosition(
                        child, lp.cellX, lp.cellY, REORDER_ANIMATION_DURATION,
                        0, false, false
                    )
                }
            }
            setItemPlacementDirty(false)
        }
    }

    fun createAreaForResize(
        cellX: Int, cellY: Int, spanX: Int, spanY: Int,
        dragView: View?, direction: IntArray, commit: Boolean
    ): Boolean {
        val pixelXY = IntArray(2)
        regionToCenterPoint(cellX, cellY, spanX, spanY, pixelXY)

        // First we determine if things have moved enough to cause a different layout
        val swapSolution = findReorderSolution(
            pixelXY[0], pixelXY[1], spanX, spanY,
            spanX, spanY, direction, dragView, true, ItemConfiguration()
        )

        setUseTempCoords(true)
        if (swapSolution.isSolution) {
            // If we're just testing for a possible location (MODE_ACCEPT_DROP), we don't bother
            // committing anything or animating anything as we just want to determine if a solution
            // exists
            copySolutionToTempState(swapSolution, dragView)
            setItemPlacementDirty(true)
            animateItemsToSolution(swapSolution, dragView, commit)

            if (commit) {
                commitTempPlacement()
                completeAndClearReorderPreviewAnimations()
                setItemPlacementDirty(false)
            } else {
                beginOrAdjustReorderPreviewAnimations(
                    swapSolution, dragView,
                    REORDER_ANIMATION_DURATION, MODE_PREVIEW
                )
            }
            mShortcutsAndWidgets.requestLayout()
        }
        return swapSolution.isSolution
    }

    fun performReorder(
        pixelX: Int, pixelY: Int, minSpanX: Int, minSpanY: Int, spanX: Int, spanY: Int,
        dragView: View?, resultIn: IntArray?, resultSpanIn: IntArray?, mode: Int
    ): IntArray {
        // First we determine if things have moved enough to cause a different layout
        val result = findNearestArea(pixelX, pixelY, spanX, spanY, resultIn)

        val resultSpan = resultSpanIn ?: IntArray(2)

        // When we are checking drop validity or actually dropping, we don't recompute the
        // direction vector, since we want the solution to match the preview, and it's possible
        // that the exact position of the item has changed to result in a new reordering outcome.
        if ((mode == MODE_ON_DROP || mode == MODE_ON_DROP_EXTERNAL || mode == MODE_ACCEPT_DROP)
            && mPreviousReorderDirection[0] != INVALID_DIRECTION
        ) {
            mDirectionVector[0] = mPreviousReorderDirection[0]
            mDirectionVector[1] = mPreviousReorderDirection[1]
            // We reset this vector after drop
            if (mode == MODE_ON_DROP || mode == MODE_ON_DROP_EXTERNAL) {
                mPreviousReorderDirection[0] = INVALID_DIRECTION
                mPreviousReorderDirection[1] = INVALID_DIRECTION
            }
        } else {
            getDirectionVectorForDrop(pixelX, pixelY, spanX, spanY, dragView, mDirectionVector)
            mPreviousReorderDirection[0] = mDirectionVector[0]
            mPreviousReorderDirection[1] = mDirectionVector[1]
        }

        // Find a solution involving pushing / displacing any items in the way
        val swapSolution = findReorderSolution(
            pixelX, pixelY, minSpanX, minSpanY,
            spanX, spanY, mDirectionVector, dragView, true, ItemConfiguration()
        )

        // We attempt the approach which doesn't shuffle views at all
        val noShuffleSolution = findConfigurationNoShuffle(
            pixelX, pixelY, minSpanX,
            minSpanY, spanX, spanY, dragView, ItemConfiguration()
        )

        var finalSolution: ItemConfiguration? = null

        // If the reorder solution requires resizing (shrinking) the item being dropped, we instead
        // favor a solution in which the item is not resized, but
        if (swapSolution.isSolution && swapSolution.area() >= noShuffleSolution.area()) {
            finalSolution = swapSolution
        } else if (noShuffleSolution.isSolution) {
            finalSolution = noShuffleSolution
        }

        if (mode == MODE_SHOW_REORDER_HINT) {
            if (finalSolution != null) {
                beginOrAdjustReorderPreviewAnimations(
                    finalSolution, dragView, 0,
                    MODE_HINT
                )
                result[0] = finalSolution.cellX
                result[1] = finalSolution.cellY
                resultSpan[0] = finalSolution.spanX
                resultSpan[1] = finalSolution.spanY
            } else {
                result[0] = -1
                result[1] = -1
                resultSpan[0] = -1
                resultSpan[1] = -1
            }
            return result
        }

        var foundSolution = true
        if (!DESTRUCTIVE_REORDER) {
            setUseTempCoords(true)
        }

        if (finalSolution != null) {
            result[0] = finalSolution.cellX
            result[1] = finalSolution.cellY
            resultSpan[0] = finalSolution.spanX
            resultSpan[1] = finalSolution.spanY

            // If we're just testing for a possible location (MODE_ACCEPT_DROP), we don't bother
            // committing anything or animating anything as we just want to determine if a solution
            // exists
            if (mode == MODE_DRAG_OVER || mode == MODE_ON_DROP || mode == MODE_ON_DROP_EXTERNAL) {
                if (!DESTRUCTIVE_REORDER) {
                    copySolutionToTempState(finalSolution, dragView)
                }
                setItemPlacementDirty(true)
                animateItemsToSolution(finalSolution, dragView, mode == MODE_ON_DROP)

                if (!DESTRUCTIVE_REORDER &&
                    (mode == MODE_ON_DROP || mode == MODE_ON_DROP_EXTERNAL)
                ) {
                    commitTempPlacement()
                    completeAndClearReorderPreviewAnimations()
                    setItemPlacementDirty(false)
                } else {
                    beginOrAdjustReorderPreviewAnimations(
                        finalSolution, dragView,
                        REORDER_ANIMATION_DURATION, MODE_PREVIEW
                    )
                }
            }
        } else {
            foundSolution = false
            result[0] = -1
            result[1] = -1
            resultSpan[0] = -1
            resultSpan[1] = -1
        }

        if ((mode == MODE_ON_DROP || !foundSolution) && !DESTRUCTIVE_REORDER) {
            setUseTempCoords(false)
        }

        mShortcutsAndWidgets.requestLayout()
        return result
    }

    fun setItemPlacementDirty(dirty: Boolean) {
        mItemPlacementDirty = dirty
    }

    fun isItemPlacementDirty(): Boolean {
        return mItemPlacementDirty
    }

    private class ItemConfiguration : CellAndSpan() {
        val map = ArrayMap<View, CellAndSpan>()
        private val savedMap = ArrayMap<View, CellAndSpan>()
        val sortedViews = ArrayList<View>()
        var intersectingViews: ArrayList<View>? = null
        var isSolution = false

        fun save() {
            // Copy current state into savedMap
            for (v in map.keys) {
                savedMap[v]!!.copyFrom(map[v]!!)
            }
        }

        fun restore() {
            // Restore current state from savedMap
            for (v in savedMap.keys) {
                map[v]!!.copyFrom(savedMap[v]!!)
            }
        }

        fun add(v: View, cs: CellAndSpan) {
            map[v] = cs
            savedMap[v] = CellAndSpan()
            sortedViews.add(v)
        }

        fun area(): Int {
            return spanX * spanY
        }

        fun getBoundingRectForViews(views: ArrayList<View>, outRect: Rect) {
            var first = true
            for (v in views) {
                val c = map[v]!!
                if (first) {
                    outRect.set(c.cellX, c.cellY, c.cellX + c.spanX, c.cellY + c.spanY)
                    first = false
                } else {
                    outRect.union(c.cellX, c.cellY, c.cellX + c.spanX, c.cellY + c.spanY)
                }
            }
        }
    }

    /**
     * Find a starting cell position that will fit the given bounds nearest the requested
     * cell location. Uses Euclidean distance to score multiple vacant areas.
     *
     * @param pixelX The X location at which you want to search for a vacant area.
     * @param pixelY The Y location at which you want to search for a vacant area.
     * @param spanX Horizontal span of the object.
     * @param spanY Vertical span of the object.
     * @param result Previously returned value to possibly recycle.
     * @return The X, Y cell of a vacant area that can contain this object,
     * nearest the requested location.
     */
    fun findNearestArea(pixelX: Int, pixelY: Int, spanX: Int, spanY: Int, result: IntArray?): IntArray {
        return findNearestArea(pixelX, pixelY, spanX, spanY, spanX, spanY, false, result, null)
    }

    fun existsEmptyCell(): Boolean {
        return findCellForSpan(null, 1, 1)
    }

    /**
     * Finds the upper-left coordinate of the first rectangle in the grid that can
     * hold a cell of the specified dimensions. If intersectX and intersectY are not -1,
     * then this method will only return coordinates for rectangles that contain the cell
     * (intersectX, intersectY)
     *
     * @param cellXY The array that will contain the position of a vacant cell if such a cell
     * can be found.
     * @param spanX The horizontal span of the cell we want to find.
     * @param spanY The vertical span of the cell we want to find.
     *
     * @return True if a vacant cell of the specified dimension was found, false otherwise.
     */
    fun findCellForSpan(cellXY: IntArray?, spanX: Int, spanY: Int): Boolean {
        return mOccupied.findVacantCell(cellXY ?: IntArray(2), spanX, spanY)
    }

    /**
     * A drag event has begun over this layout.
     * It may have begun over this layout (in which case onDragChild is called first),
     * or it may have begun on another layout.
     */
    fun onDragEnter() {
        mDragging = true
    }

    /**
     * Called when drag has left this CellLayout or has been completed (successfully or not)
     */
    fun onDragExit() {
        // This can actually be called when we aren't in a drag, e.g. when adding a new
        // item to this layout via the customize drawer.
        // Guard against that case.
        if (mDragging) {
            mDragging = false
        }

        // Invalidate the drag data
        mDragCell[0] = -1
        mDragCell[1] = -1
        mDragOutlineAnims[mDragOutlineCurrent]!!.animateOut()
        mDragOutlineCurrent = (mDragOutlineCurrent + 1) % mDragOutlineAnims.size
        revertTempState()
        setIsDragOverlapping(false)
    }

    /**
     * Mark a child as having been dropped.
     * At the beginning of the drag operation, the child may have been on another
     * screen, but it is re-parented before this method is called.
     *
     * @param child The child that is being dropped
     */
    fun onDropChild(child: View?) {
        if (child != null) {
            val lp = child.layoutParams as LayoutParams
            lp.dropped = true
            child.requestLayout()
            markCellsAsOccupiedForView(child)
        }
    }

    /**
     * Computes a bounding rectangle for a range of cells
     *
     * @param cellX X coordinate of upper left corner expressed as a cell position
     * @param cellY Y coordinate of upper left corner expressed as a cell position
     * @param cellHSpan Width in cells
     * @param cellVSpan Height in cells
     * @param resultRect Rect into which to put the results
     */
    fun cellToRect(cellX: Int, cellY: Int, cellHSpan: Int, cellVSpan: Int, resultRect: Rect) {
        val cellWidth = mCellWidth
        val cellHeight = mCellHeight

        val hStartPadding = paddingLeft
        val vStartPadding = paddingTop

        val width = cellHSpan * cellWidth
        val height = cellVSpan * cellHeight
        val x = hStartPadding + cellX * cellWidth
        val y = vStartPadding + cellY * cellHeight

        resultRect.set(x, y, x + width, y + height)
    }

    fun markCellsAsOccupiedForView(view: View?) {
        if (view == null || view.parent !== mShortcutsAndWidgets) return
        val lp = view.layoutParams as LayoutParams
        mOccupied.markCells(lp.cellX, lp.cellY, lp.cellHSpan, lp.cellVSpan, true)
    }

    fun markCellsAsUnoccupiedForView(view: View?) {
        if (view == null || view.parent !== mShortcutsAndWidgets) return
        val lp = view.layoutParams as LayoutParams
        mOccupied.markCells(lp.cellX, lp.cellY, lp.cellHSpan, lp.cellVSpan, false)
    }

    val desiredWidth: Int
        get() = paddingLeft + paddingRight + mCountX * mCellWidth

    val desiredHeight: Int
        get() = paddingTop + paddingBottom + mCountY * mCellHeight

    fun isOccupied(x: Int, y: Int): Boolean {
        return if (x < mCountX && y < mCountY) {
            mOccupied.cells[x][y]
        } else {
            throw RuntimeException("Position exceeds the bound of this CellLayout")
        }
    }

    override fun generateLayoutParams(attrs: AttributeSet): ViewGroup.LayoutParams {
        return LayoutParams(context, attrs)
    }

    override fun checkLayoutParams(p: ViewGroup.LayoutParams?): Boolean {
        return p is LayoutParams
    }

    override fun generateLayoutParams(p: ViewGroup.LayoutParams): ViewGroup.LayoutParams {
        return LayoutParams(p)
    }

    open class LayoutParams : MarginLayoutParams {
        /**
         * Horizontal location of the item in the grid.
         */
        @ViewDebug.ExportedProperty
        @JvmField
        var cellX = 0

        /**
         * Vertical location of the item in the grid.
         */
        @ViewDebug.ExportedProperty
        @JvmField
        var cellY = 0

        /**
         * Temporary horizontal location of the item in the grid during reorder
         */
        @JvmField
        var tmpCellX = 0

        /**
         * Temporary vertical location of the item in the grid during reorder
         */
        @JvmField
        var tmpCellY = 0

        /**
         * Indicates that the temporary coordinates should be used to layout the items
         */
        @JvmField
        var useTmpCoords = false

        /**
         * Number of cells spanned horizontally by the item.
         */
        @ViewDebug.ExportedProperty
        @JvmField
        var cellHSpan = 0

        /**
         * Number of cells spanned vertically by the item.
         */
        @ViewDebug.ExportedProperty
        @JvmField
        var cellVSpan = 0

        /**
         * Indicates whether the item will set its x, y, width and height parameters freely,
         * or whether these will be computed based on cellX, cellY, cellHSpan and cellVSpan.
         */
        @JvmField
        var isLockedToGrid = true

        /**
         * Indicates whether this item can be reordered. Always true except in the case of the
         * the AllApps button and QSB place holder.
         */
        @JvmField
        var canReorder = true

        // X coordinate of the view in the layout.
        @ViewDebug.ExportedProperty
        @JvmField
        var x = 0

        // Y coordinate of the view in the layout.
        @ViewDebug.ExportedProperty
        @JvmField
        var y = 0

        @JvmField
        var dropped = false

        constructor(c: Context, attrs: AttributeSet?) : super(c, attrs) {
            cellHSpan = 1
            cellVSpan = 1
        }

        constructor(source: ViewGroup.LayoutParams) : super(source) {
            cellHSpan = 1
            cellVSpan = 1
        }

        constructor(source: LayoutParams) : super(source) {
            this.cellX = source.cellX
            this.cellY = source.cellY
            this.cellHSpan = source.cellHSpan
            this.cellVSpan = source.cellVSpan
        }

        constructor(cellX: Int, cellY: Int, cellHSpan: Int, cellVSpan: Int) :
                super(MATCH_PARENT, MATCH_PARENT) {
            this.cellX = cellX
            this.cellY = cellY
            this.cellHSpan = cellHSpan
            this.cellVSpan = cellVSpan
        }

        fun setup(cellWidth: Int, cellHeight: Int, invertHorizontally: Boolean, colCount: Int) {
            setup(cellWidth, cellHeight, invertHorizontally, colCount, 1.0f, 1.0f)
        }

        /**
         * Use this method, as opposed to [setup], if the view needs
         * to be scaled.
         *
         * ie. In multi-window mode, we setup widgets so that they are measured and laid out
         * using their full/invariant device profile sizes.
         */
        fun setup(
            cellWidth: Int, cellHeight: Int, invertHorizontally: Boolean, colCount: Int,
            cellScaleX: Float, cellScaleY: Float
        ) {
            if (isLockedToGrid) {
                val myCellHSpan = cellHSpan
                val myCellVSpan = cellVSpan
                var myCellX = if (useTmpCoords) tmpCellX else cellX
                val myCellY = if (useTmpCoords) tmpCellY else cellY

                if (invertHorizontally) {
                    myCellX = colCount - myCellX - cellHSpan
                }

                width = (myCellHSpan * cellWidth / cellScaleX - leftMargin - rightMargin).toInt()
                height = (myCellVSpan * cellHeight / cellScaleY - topMargin - bottomMargin).toInt()
                x = myCellX * cellWidth + leftMargin
                y = myCellY * cellHeight + topMargin
            }
        }

        /**
         * Sets the position to the provided point
         */
        fun setXY(point: Point) {
            cellX = point.x
            cellY = point.y
        }

        override fun toString(): String {
            return "(" + this.cellX + ", " + this.cellY + ")"
        }
    }

    // This class stores info for two purposes:
    // 1. When dragging items (mDragInfo in Workspace), we store the View, its cellX & cellY,
    //    its spanX, spanY, and the screen it is on
    // 2. When long clicking on an empty cell in a CellLayout, we save information about the
    //    cellX and cellY coordinates and which page was clicked. We then set this as a tag on
    //    the CellLayout that was long clicked
    class CellInfo(v: View?, info: ItemInfo) : CellAndSpan() {
        @JvmField
        val cell: View? = v

        @JvmField
        val screenId: Int = info.screenId

        @JvmField
        val container: Int = info.container

        init {
            cellX = info.cellX
            cellY = info.cellY
            spanX = info.spanX
            spanY = info.spanY
        }

        override fun toString(): String {
            return ("Cell[view=" + (if (cell == null) "null" else cell.javaClass)
                    + ", x=" + cellX + ", y=" + cellY + "]")
        }
    }

    /**
     * Returns whether an item can be placed in this CellLayout (after rearranging and/or resizing
     * if necessary).
     */
    fun hasReorderSolution(itemInfo: ItemInfo): Boolean {
        val cellPoint = IntArray(2)
        // Check for a solution starting at every cell.
        for (cellX in 0 until countX) {
            for (cellY in 0 until countY) {
                cellToPoint(cellX, cellY, cellPoint)
                if (findReorderSolution(
                        cellPoint[0], cellPoint[1], itemInfo.minSpanX,
                        itemInfo.minSpanY, itemInfo.spanX, itemInfo.spanY, mDirectionVector, null,
                        true, ItemConfiguration()
                    ).isSolution
                ) {
                    return true
                }
            }
        }
        return false
    }

    fun isRegionVacant(x: Int, y: Int, spanX: Int, spanY: Int): Boolean {
        return mOccupied.isRegionVacant(x, y, spanX, spanY)
    }

    companion object {
        const val WORKSPACE_ACCESSIBILITY_DRAG = 2
        const val FOLDER_ACCESSIBILITY_DRAG = 1

        private const val TAG = "CellLayout"
        private const val LOGD = false

        private val BACKGROUND_STATE_ACTIVE = intArrayOf(android.R.attr.state_active)
        private val BACKGROUND_STATE_DEFAULT: IntArray = EMPTY_STATE_SET

        const val WORKSPACE = 0
        const val HOTSEAT = 1
        const val FOLDER = 2

        const val MODE_SHOW_REORDER_HINT = 0
        const val MODE_DRAG_OVER = 1
        const val MODE_ON_DROP = 2
        const val MODE_ON_DROP_EXTERNAL = 3
        const val MODE_ACCEPT_DROP = 4
        private const val DESTRUCTIVE_REORDER = false
        private const val DEBUG_VISUALIZE_OCCUPIED = false

        private const val REORDER_PREVIEW_MAGNITUDE = 0.12f
        private const val REORDER_ANIMATION_DURATION = 150
        private const val INVALID_DIRECTION = -100

        private val sPaint = Paint()

        // ViewCluster edges
        private const val LEFT = 1 shl 0
        private const val TOP = 1 shl 1
        private const val RIGHT = 1 shl 2
        private const val BOTTOM = 1 shl 3

        // ReorderPreviewAnimation constants
        private const val PREVIEW_DURATION = 300
        private val HINT_DURATION = Workspace.REORDER_TIMEOUT
        private const val CHILD_DIVIDEND = 4.0f
        private const val MODE_HINT = 0
        private const val MODE_PREVIEW = 1

        private val ANIMATION_PROGRESS: Property<ReorderPreviewAnimation, Float> =
            object : Property<ReorderPreviewAnimation, Float>(Float::class.javaPrimitiveType, "animationProgress") {
                override fun get(anim: ReorderPreviewAnimation): Float {
                    return anim.getAnimationProgress()
                }

                override fun set(anim: ReorderPreviewAnimation, progress: Float) {
                    anim.setAnimationProgress(progress)
                }
            }
    }
}
