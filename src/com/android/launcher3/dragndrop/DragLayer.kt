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
package com.android.launcher3.dragndrop

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.TimeInterpolator
import android.animation.ValueAnimator
import android.animation.ValueAnimator.AnimatorUpdateListener
import android.content.Context
import android.graphics.Canvas
import android.graphics.Rect
import android.util.AttributeSet
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.View.MeasureSpec.EXACTLY
import android.view.View.MeasureSpec.getMode
import android.view.View.MeasureSpec.getSize
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityManager
import android.view.animation.Interpolator
import android.widget.FrameLayout
import android.widget.TextView
import com.android.launcher3.AbstractFloatingView
import com.android.launcher3.CellLayout
import com.android.launcher3.DropTargetBar
import com.android.launcher3.Launcher
import com.android.launcher3.R
import com.android.launcher3.ShortcutAndWidgetContainer
import com.android.launcher3.Workspace
import com.android.launcher3.anim.Interpolators
import com.android.launcher3.compat.AccessibilityManagerCompat.sendCustomAccessibilityEvent
import com.android.launcher3.folder.Folder
import com.android.launcher3.folder.FolderIcon
import com.android.launcher3.graphics.OverviewScrim
import com.android.launcher3.graphics.WorkspaceAndHotseatScrim
import com.android.launcher3.keyboard.ViewGroupFocusHelper
import com.android.launcher3.uioverrides.RecentsUiFactory
import com.android.launcher3.uioverrides.UiFactory
import com.android.launcher3.views.BaseDragLayer
import com.android.launcher3.views.Transposable
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * A ViewGroup that coordinates dragging across its descendants
 *
 * Used to create a new DragLayer from XML.
 *
 * @param context The application's context.
 * @param attrs The attributes set containing the Workspace's customization values.
 */
class DragLayer(context: Context, attrs: AttributeSet?) :
    BaseDragLayer<Launcher>(context, attrs, ALPHA_CHANNEL_COUNT) {

    private var mDragController: DragController? = null

    // Variables relating to animation of views after drop
    private var mDropAnim: ValueAnimator? = null
    private val mCubicEaseOutInterpolator: TimeInterpolator = Interpolators.DEACCEL_1_5
    private var mDropView: DragView? = null
    private var mAnchorViewInitialScrollX = 0
    private var mAnchorView: View? = null

    private var mHoverPointClosesFolder = false

    private var mTopViewIndex = 0
    private var mChildCountOnLastUpdate = -1

    // Related to adjacent page hints
    val focusIndicatorHelper: ViewGroupFocusHelper
    val scrim: WorkspaceAndHotseatScrim
    val overviewScrim: OverviewScrim

    init {
        // Disable multitouch across the workspace/all apps/customize tray
        isMotionEventSplittingEnabled = false
        isChildrenDrawingOrderEnabled = true

        focusIndicatorHelper = ViewGroupFocusHelper(this)
        scrim = WorkspaceAndHotseatScrim(this)
        overviewScrim = OverviewScrim(this)
    }

    fun setup(dragController: DragController, workspace: Workspace) {
        mDragController = dragController
        scrim.setWorkspace(workspace)
        recreateControllers()
    }

    fun recreateControllers() {
        mControllers = RecentsUiFactory.createTouchControllers(mActivity)
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        return mDragController!!.dispatchKeyEvent(event) || super.dispatchKeyEvent(event)
    }

    private fun isEventOverAccessibleDropTargetBar(ev: MotionEvent): Boolean {
        return isInAccessibleDrag && isEventOverView(mActivity.dropTargetBar, ev)
    }

    override fun onInterceptHoverEvent(ev: MotionEvent): Boolean {
        @Suppress("SENSELESS_COMPARISON")
        if (mActivity == null || mActivity.workspace == null) {
            return false
        }
        val topView = AbstractFloatingView.getTopOpenView(mActivity)
        if (topView !is Folder) {
            return false
        } else {
            val accessibilityManager =
                context.getSystemService(Context.ACCESSIBILITY_SERVICE) as AccessibilityManager
            if (accessibilityManager.isTouchExplorationEnabled) {
                val isOverFolderOrSearchBar: Boolean
                when (ev.action) {
                    MotionEvent.ACTION_HOVER_ENTER -> {
                        isOverFolderOrSearchBar = isEventOverView(topView, ev) ||
                                isEventOverAccessibleDropTargetBar(ev)
                        if (!isOverFolderOrSearchBar) {
                            sendTapOutsideFolderAccessibilityEvent(topView.isEditingName)
                            mHoverPointClosesFolder = true
                            return true
                        }
                        mHoverPointClosesFolder = false
                    }
                    MotionEvent.ACTION_HOVER_MOVE -> {
                        isOverFolderOrSearchBar = isEventOverView(topView, ev) ||
                                isEventOverAccessibleDropTargetBar(ev)
                        if (!isOverFolderOrSearchBar && !mHoverPointClosesFolder) {
                            sendTapOutsideFolderAccessibilityEvent(topView.isEditingName)
                            mHoverPointClosesFolder = true
                            return true
                        } else if (!isOverFolderOrSearchBar) {
                            return true
                        }
                        mHoverPointClosesFolder = false
                    }
                }
            }
        }
        return false
    }

    private fun sendTapOutsideFolderAccessibilityEvent(isEditingName: Boolean) {
        val stringId = if (isEditingName) R.string.folder_tap_to_rename
            else R.string.folder_tap_to_close
        sendCustomAccessibilityEvent(
            this, AccessibilityEvent.TYPE_VIEW_FOCUSED, context.getString(stringId))
    }

    override fun onHoverEvent(ev: MotionEvent): Boolean {
        // If we've received this, we've already done the necessary handling
        // in onInterceptHoverEvent. Return true to consume the event.
        return false
    }

    private val isInAccessibleDrag: Boolean
        get() = mActivity.accessibilityDelegate!!.isInAccessibleDrag()

    override fun onRequestSendAccessibilityEvent(child: View, event: AccessibilityEvent): Boolean {
        if (isInAccessibleDrag && child is DropTargetBar) {
            return true
        }
        return super.onRequestSendAccessibilityEvent(child, event)
    }

    override fun addChildrenForAccessibility(childrenForAccessibility: ArrayList<View>) {
        val topView: View? = AbstractFloatingView.getTopOpenViewWithType(mActivity,
            AbstractFloatingView.TYPE_ACCESSIBLE)
        if (topView != null) {
            addAccessibleChildToList(topView, childrenForAccessibility)
            if (isInAccessibleDrag) {
                addAccessibleChildToList(mActivity.dropTargetBar, childrenForAccessibility)
            }
        } else {
            super.addChildrenForAccessibility(childrenForAccessibility)
        }
    }

    override fun dispatchUnhandledMove(focused: View?, direction: Int): Boolean {
        return super.dispatchUnhandledMove(focused, direction) ||
                mDragController!!.dispatchUnhandledMove(focused, direction)
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        ev.offsetLocation(translationX, 0f)
        try {
            return super.dispatchTouchEvent(ev)
        } finally {
            ev.offsetLocation(-translationX, 0f)
        }
    }

    fun animateViewIntoPosition(dragView: DragView, pos: IntArray, alpha: Float,
            scaleX: Float, scaleY: Float, animationEndStyle: Int, onFinishRunnable: Runnable?,
            duration: Int) {
        val r = Rect()
        getViewRectRelativeToSelf(dragView, r)
        val fromX = r.left
        val fromY = r.top

        animateViewIntoPosition(dragView, fromX, fromY, pos[0], pos[1], alpha, 1f, 1f, scaleX,
            scaleY, onFinishRunnable, animationEndStyle, duration, null)
    }

    fun animateViewIntoPosition(dragView: DragView, child: View, anchorView: View?) {
        animateViewIntoPosition(dragView, child, -1, anchorView)
    }

    fun animateViewIntoPosition(dragView: DragView, child: View, duration: Int,
            anchorView: View?) {
        val parentChildren = child.parent as ShortcutAndWidgetContainer
        val lp = child.layoutParams as CellLayout.LayoutParams
        parentChildren.measureChild(child)

        val r = Rect()
        getViewRectRelativeToSelf(dragView, r)

        val coord = FloatArray(2)
        val childScale = child.scaleX
        coord[0] = lp.x + (child.measuredWidth * (1 - childScale) / 2)
        coord[1] = lp.y + (child.measuredHeight * (1 - childScale) / 2)

        // Since the child hasn't necessarily been laid out, we force the lp to be updated with
        // the correct coordinates (above) and use these to determine the final location
        var scale = getDescendantCoordRelativeToSelf(child.parent as View, coord)
        // We need to account for the scale of the child itself, as the above only accounts for
        // for the scale in parents.
        scale *= childScale
        var toX = coord[0].roundToInt()
        var toY = coord[1].roundToInt()
        var toScale = scale
        if (child is TextView) {
            // Account for the source scale of the icon (ie. from AllApps to Workspace, in which
            // the workspace may have smaller icon bounds).
            toScale = scale / dragView.intrinsicIconScaleFactor

            // The child may be scaled (always about the center of the view) so to account for
            // it, we have to offset the position by the scaled size.  Once we do that, we can
            // center the drag view about the scaled child view.
            // padding will remain constant (does not scale with size)
            toY += child.paddingTop
            toY = (toY - dragView.measuredHeight * (1 - toScale) / 2).toInt()
            val dragVisualizeOffset = dragView.dragVisualizeOffset
            if (dragVisualizeOffset != null) {
                toY -= (toScale * dragVisualizeOffset.y).roundToInt()
            }

            toX -= (dragView.measuredWidth - (scale * child.measuredWidth).roundToInt()) / 2
        } else if (child is FolderIcon) {
            // Account for holographic blur padding on the drag view
            toY += (scale * (child.paddingTop - dragView.dragRegionTop)).roundToInt()
            toY = (toY - scale * dragView.blurSizeOutline / 2).toInt()
            toY = (toY - (1 - scale) * dragView.measuredHeight / 2).toInt()
            // Center in the x coordinate about the target's drawable
            toX -= (dragView.measuredWidth - (scale * child.measuredWidth).roundToInt()) / 2
        } else {
            toY -= (scale * (dragView.height - child.measuredHeight)).roundToInt() / 2
            toX -= (scale * (dragView.measuredWidth - child.measuredWidth)).roundToInt() / 2
        }

        val fromX = r.left
        val fromY = r.top
        child.visibility = INVISIBLE
        val onCompleteRunnable = Runnable { child.visibility = VISIBLE }
        animateViewIntoPosition(dragView, fromX, fromY, toX, toY, 1f, 1f, 1f, toScale, toScale,
            onCompleteRunnable, ANIMATION_END_DISAPPEAR, duration, anchorView)
    }

    fun animateViewIntoPosition(view: DragView, fromX: Int, fromY: Int,
            toX: Int, toY: Int, finalAlpha: Float, initScaleX: Float, initScaleY: Float,
            finalScaleX: Float, finalScaleY: Float, onCompleteRunnable: Runnable?,
            animationEndStyle: Int, duration: Int, anchorView: View?) {
        val from = Rect(fromX, fromY, fromX + view.measuredWidth, fromY + view.measuredHeight)
        val to = Rect(toX, toY, toX + view.measuredWidth, toY + view.measuredHeight)
        animateView(view, from, to, finalAlpha, initScaleX, initScaleY, finalScaleX, finalScaleY,
            duration, null, null, onCompleteRunnable, animationEndStyle, anchorView)
    }

    /**
     * This method animates a view at the end of a drag and drop animation.
     *
     * @param view The view to be animated. This view is drawn directly into DragLayer, and so
     *        doesn't need to be a child of DragLayer.
     * @param from The initial location of the view. Only the left and top parameters are used.
     * @param to The final location of the view. Only the left and top parameters are used. This
     *        location doesn't account for scaling, and so should be centered about the desired
     *        final location (including scaling).
     * @param finalAlpha The final alpha of the view, in case we want it to fade as it animates.
     * @param finalScaleX The final scale of the view. The view is scaled about its center.
     * @param finalScaleY The final scale of the view. The view is scaled about its center.
     * @param duration The duration of the animation.
     * @param motionInterpolator The interpolator to use for the location of the view.
     * @param alphaInterpolator The interpolator to use for the alpha of the view.
     * @param onCompleteRunnable Optional runnable to run on animation completion.
     * @param animationEndStyle Whether or not to fade out the view once the animation completes.
     *        [ANIMATION_END_DISAPPEAR] or [ANIMATION_END_REMAIN_VISIBLE].
     * @param anchorView If not null, this represents the view which the animated view stays
     *        anchored to in case scrolling is currently taking place. Note: currently this is
     *        only used for the X dimension for the case of the workspace.
     */
    fun animateView(view: DragView, from: Rect, to: Rect,
            finalAlpha: Float, initScaleX: Float, initScaleY: Float,
            finalScaleX: Float, finalScaleY: Float, duration: Int,
            motionInterpolator: Interpolator?, alphaInterpolator: Interpolator?,
            onCompleteRunnable: Runnable?, animationEndStyle: Int, anchorView: View?) {
        var animDuration = duration

        // Calculate the duration of the animation based on the object's distance
        val dist = hypot((to.left - from.left).toDouble(), (to.top - from.top).toDouble())
            .toFloat()
        val res = resources
        val maxDist = res.getInteger(R.integer.config_dropAnimMaxDist).toFloat()

        // If duration < 0, this is a cue to compute the duration based on the distance
        if (animDuration < 0) {
            animDuration = res.getInteger(R.integer.config_dropAnimMaxDuration)
            if (dist < maxDist) {
                animDuration = (animDuration *
                        mCubicEaseOutInterpolator.getInterpolation(dist / maxDist)).toInt()
            }
            animDuration = max(animDuration,
                res.getInteger(R.integer.config_dropAnimMinDuration))
        }

        // Fall back to cubic ease out interpolator for the animation if none is specified
        var interpolator: TimeInterpolator? = null
        if (alphaInterpolator == null || motionInterpolator == null) {
            interpolator = mCubicEaseOutInterpolator
        }

        // Animate the view
        val initAlpha = view.alpha
        val dropViewScale = view.scaleX
        val updateCb = AnimatorUpdateListener { animation ->
            val percent = animation.animatedValue as Float
            val width = view.measuredWidth
            val height = view.measuredHeight

            val alphaPercent = alphaInterpolator?.getInterpolation(percent) ?: percent
            val motionPercent = motionInterpolator?.getInterpolation(percent) ?: percent

            val initialScaleX = initScaleX * dropViewScale
            val initialScaleY = initScaleY * dropViewScale
            val scaleX = finalScaleX * percent + initialScaleX * (1 - percent)
            val scaleY = finalScaleY * percent + initialScaleY * (1 - percent)
            val alpha = finalAlpha * alphaPercent + initAlpha * (1 - alphaPercent)

            val fromLeft = from.left + (initialScaleX - 1f) * width / 2
            val fromTop = from.top + (initialScaleY - 1f) * height / 2

            val x = (fromLeft + ((to.left - fromLeft) * motionPercent).roundToInt()).toInt()
            val y = (fromTop + ((to.top - fromTop) * motionPercent).roundToInt()).toInt()

            val anchorView2 = mAnchorView
            val anchorAdjust = if (anchorView2 == null) 0 else (anchorView2.scaleX *
                    (mAnchorViewInitialScrollX - anchorView2.scrollX)).toInt()

            val dropView = mDropView!!
            val xPos = x - dropView.scrollX + anchorAdjust
            val yPos = y - dropView.scrollY

            dropView.translationX = xPos.toFloat()
            dropView.translationY = yPos.toFloat()
            dropView.scaleX = scaleX
            dropView.scaleY = scaleY
            dropView.alpha = alpha
        }
        animateView(view, updateCb, animDuration, interpolator, onCompleteRunnable,
            animationEndStyle, anchorView)
    }

    fun animateView(view: DragView, updateCb: AnimatorUpdateListener, duration: Int,
            interpolator: TimeInterpolator?, onCompleteRunnable: Runnable?,
            animationEndStyle: Int, anchorView: View?) {
        // Clean up the previous animations
        mDropAnim?.cancel()

        // Show the drop view if it was previously hidden
        mDropView = view
        view.cancelAnimation()
        view.requestLayout()

        // Set the anchor view if the page is scrolling
        if (anchorView != null) {
            mAnchorViewInitialScrollX = anchorView.scrollX
        }
        mAnchorView = anchorView

        // Create and start the animation
        val dropAnim = ValueAnimator()
        mDropAnim = dropAnim
        dropAnim.interpolator = interpolator
        dropAnim.duration = duration.toLong()
        dropAnim.setFloatValues(0f, 1f)
        dropAnim.addUpdateListener(updateCb)
        dropAnim.addListener(object : AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: Animator) {
                onCompleteRunnable?.run()
                when (animationEndStyle) {
                    ANIMATION_END_DISAPPEAR -> clearAnimatedView()
                    ANIMATION_END_REMAIN_VISIBLE -> {}
                }
                mDropAnim = null
            }
        })
        dropAnim.start()
    }

    fun clearAnimatedView() {
        mDropAnim?.cancel()
        mDropAnim = null
        val dropView = mDropView
        if (dropView != null) {
            mDragController!!.onDeferredEndDrag(dropView)
        }
        mDropView = null
        invalidate()
    }

    val animatedView: View?
        get() = mDropView

    override fun onViewAdded(child: View) {
        super.onViewAdded(child)
        updateChildIndices()
        UiFactory.onLauncherStateOrFocusChanged(mActivity)
    }

    override fun onViewRemoved(child: View) {
        super.onViewRemoved(child)
        updateChildIndices()
        UiFactory.onLauncherStateOrFocusChanged(mActivity)
    }

    override fun bringChildToFront(child: View) {
        super.bringChildToFront(child)
        updateChildIndices()
    }

    private fun updateChildIndices() {
        mTopViewIndex = -1
        val childCount = childCount
        for (i in 0 until childCount) {
            if (getChildAt(i) is DragView) {
                mTopViewIndex = i
            }
        }
        mChildCountOnLastUpdate = childCount
    }

    override fun getChildDrawingOrder(childCount: Int, i: Int): Int {
        if (mChildCountOnLastUpdate != childCount) {
            // between platform versions 17 and 18, behavior for onChildViewRemoved / Added
            // changed. Pre-18, the child was not added / removed by the time of those callbacks.
            // We need to force update our representation of things here to avoid crashing on
            // pre-18 devices in certain instances.
            updateChildIndices()
        }

        // i represents the current draw iteration
        return if (mTopViewIndex == -1) {
            // in general we do nothing
            i
        } else if (i == childCount - 1) {
            // if we have a top index, we return it when drawing last item (highest z-order)
            mTopViewIndex
        } else if (i < mTopViewIndex) {
            i
        } else {
            // for indexes greater than the top index, we fetch one item above to shift for the
            // displacement of the top index
            i + 1
        }
    }

    override fun dispatchDraw(canvas: Canvas) {
        // Draw the background below children.
        scrim.draw(canvas)
        overviewScrim.updateCurrentScrimmedView(this)
        focusIndicatorHelper.draw(canvas)
        super.dispatchDraw(canvas)
    }

    override fun drawChild(canvas: Canvas, child: View, drawingTime: Long): Boolean {
        if (child === overviewScrim.scrimmedView) {
            overviewScrim.draw(canvas)
        }
        return super.drawChild(canvas, child, drawingTime)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        scrim.setSize(w, h)
    }

    override fun setInsets(insets: Rect) {
        super.setInsets(insets)
        scrim.onInsetsChanged(insets)
        overviewScrim.onInsetsChanged(insets)
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val rotation = mActivity.rotationMode
        val count = childCount

        if (!rotation.isTransposed ||
            getMode(widthMeasureSpec) != EXACTLY ||
            getMode(heightMeasureSpec) != EXACTLY) {

            for (i in 0 until count) {
                val child = getChildAt(i)
                child.rotation = rotation.surfaceRotation
            }
            super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        } else {

            for (i in 0 until count) {
                val child = getChildAt(i)
                if (child.visibility == GONE) {
                    continue
                }
                if (child !is Transposable) {
                    measureChildWithMargins(child, widthMeasureSpec, 0, heightMeasureSpec, 0)
                } else {
                    measureChildWithMargins(child, heightMeasureSpec, 0, widthMeasureSpec, 0)

                    child.pivotX = (child.measuredWidth / 2).toFloat()
                    child.pivotY = (child.measuredHeight / 2).toFloat()
                    child.rotation = rotation.surfaceRotation
                }
            }
            setMeasuredDimension(getSize(widthMeasureSpec), getSize(heightMeasureSpec))
        }
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        val rotation = mActivity.rotationMode
        if (!rotation.isTransposed) {
            super.onLayout(changed, left, top, right, bottom)
            return
        }

        val count = childCount

        val parentWidth = right - left
        val parentHeight = bottom - top

        for (i in 0 until count) {
            val child = getChildAt(i)
            if (child.visibility == GONE) {
                continue
            }

            val lp = child.layoutParams as FrameLayout.LayoutParams

            if (lp is BaseDragLayer.LayoutParams) {
                if (lp.customPosition) {
                    child.layout(lp.x, lp.y, lp.x + lp.width, lp.y + lp.height)
                    continue
                }
            }

            val width = child.measuredWidth
            val height = child.measuredHeight

            val childLeft: Int
            val childTop: Int

            var gravity = lp.gravity
            if (gravity == -1) {
                gravity = Gravity.TOP or Gravity.START
            }

            val layoutDirection = layoutDirection

            var absoluteGravity = Gravity.getAbsoluteGravity(gravity, layoutDirection)

            if (child is Transposable) {
                absoluteGravity = rotation.toNaturalGravity(absoluteGravity)

                childTop = when (absoluteGravity and Gravity.HORIZONTAL_GRAVITY_MASK) {
                    Gravity.CENTER_HORIZONTAL -> (parentHeight - height) / 2 +
                            lp.topMargin - lp.bottomMargin
                    Gravity.RIGHT -> width / 2 + lp.rightMargin - height / 2
                    else -> parentHeight - lp.leftMargin - width / 2 - height / 2
                }

                childLeft = when (absoluteGravity and Gravity.VERTICAL_GRAVITY_MASK) {
                    Gravity.CENTER_VERTICAL -> (parentWidth - width) / 2 +
                            lp.leftMargin - lp.rightMargin
                    Gravity.BOTTOM -> parentWidth - width / 2 - height / 2 - lp.bottomMargin
                    else -> height / 2 - width / 2 + lp.topMargin
                }
            } else {
                childLeft = when (absoluteGravity and Gravity.HORIZONTAL_GRAVITY_MASK) {
                    Gravity.CENTER_HORIZONTAL -> (parentWidth - width) / 2 +
                            lp.leftMargin - lp.rightMargin
                    Gravity.RIGHT -> parentWidth - width - lp.rightMargin
                    else -> lp.leftMargin
                }

                childTop = when (absoluteGravity and Gravity.VERTICAL_GRAVITY_MASK) {
                    Gravity.TOP -> lp.topMargin
                    Gravity.CENTER_VERTICAL -> (parentHeight - height) / 2 +
                            lp.topMargin - lp.bottomMargin
                    Gravity.BOTTOM -> parentHeight - height - lp.bottomMargin
                    else -> lp.topMargin
                }
            }

            child.layout(childLeft, childTop, childLeft + width, childTop + height)
        }
    }

    companion object {
        const val ALPHA_INDEX_OVERLAY = 0
        const val ALPHA_INDEX_LAUNCHER_LOAD = 1
        const val ALPHA_INDEX_TRANSITIONS = 2
        private const val ALPHA_CHANNEL_COUNT = 3

        const val ANIMATION_END_DISAPPEAR = 0
        const val ANIMATION_END_REMAIN_VISIBLE = 2
    }
}
