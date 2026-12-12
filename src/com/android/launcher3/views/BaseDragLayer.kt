/*
 * Copyright (C) 2018 The Android Open Source Project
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

import android.content.Context
import android.graphics.Rect
import android.graphics.RectF
import android.util.AttributeSet
import android.util.Log
import android.util.Property
import android.view.MotionEvent
import android.view.MotionEvent.ACTION_CANCEL
import android.view.MotionEvent.ACTION_DOWN
import android.view.MotionEvent.ACTION_UP
import android.view.View
import android.view.ViewDebug
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.accessibility.AccessibilityEvent
import android.widget.FrameLayout
import com.android.launcher3.AbstractFloatingView
import com.android.launcher3.InsettableFrameLayout
import com.android.launcher3.Utilities
import com.android.launcher3.testing.TestProtocol
import com.android.launcher3.util.DefaultDisplay.Companion.getSingleFrameMs
import com.android.launcher3.util.MultiValueAlpha
import com.android.launcher3.util.MultiValueAlpha.AlphaProperty
import com.android.launcher3.util.TouchController
import java.io.PrintWriter

/**
 * A viewgroup with utility methods for drag-n-drop and touch interception
 */
abstract class BaseDragLayer<T>(context: Context, attrs: AttributeSet?, alphaChannelCount: Int) :
    InsettableFrameLayout(context, attrs) where T : Context, T : ActivityContext {

    @JvmField
    protected val mTmpXY = FloatArray(2)
    @JvmField
    protected val mTmpRectPoints = FloatArray(4)
    @JvmField
    protected val mHitRect = Rect()

    @field:ViewDebug.ExportedProperty(category = "launcher")
    private val mSystemGestureRegion = RectF()
    private var mTouchDispatchState = 0

    @Suppress("UNCHECKED_CAST")
    @JvmField
    protected val mActivity: T = ActivityContext.lookupContext(context) as T
    private val mMultiValueAlpha = MultiValueAlpha(this, alphaChannelCount)

    // All the touch controllers for the view
    @JvmField
    protected var mControllers: Array<TouchController> = emptyArray()
    // Touch controller which is currently active for the normal view dispatch
    @JvmField
    protected var mActiveController: TouchController? = null
    // Touch controller which is being used for the proxy events
    @JvmField
    protected var mProxyTouchController: TouchController? = null

    private var mTouchCompleteListener: TouchCompleteListener? = null

    /**
     * Same as [isEventOverView] where evView == this drag layer.
     */
    fun isEventOverView(view: View, ev: MotionEvent): Boolean {
        getDescendantRectRelativeToSelf(view, mHitRect)
        return mHitRect.contains(ev.x.toInt(), ev.y.toInt())
    }

    /**
     * Given a motion event in evView's coordinates, return whether the event is within another
     * view's bounds.
     */
    fun isEventOverView(view: View, ev: MotionEvent, evView: View): Boolean {
        val xy = intArrayOf(ev.x.toInt(), ev.y.toInt())
        getDescendantCoordRelativeToSelf(evView, xy)
        getDescendantRectRelativeToSelf(view, mHitRect)
        return mHitRect.contains(xy[0], xy[1])
    }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        val action = ev.action

        if (action == ACTION_UP || action == ACTION_CANCEL) {
            mTouchCompleteListener?.onTouchComplete()
            mTouchCompleteListener = null
        } else if (action == ACTION_DOWN) {
            mActivity.finishAutoCancelActionMode()
        }
        return findActiveController(ev)
    }

    private fun findControllerToHandleTouch(ev: MotionEvent): TouchController? {
        val topView = AbstractFloatingView.getTopOpenView(mActivity)
        if (topView != null && topView.onControllerInterceptTouchEvent(ev)) {
            return topView
        }

        for (controller in mControllers) {
            if (controller.onControllerInterceptTouchEvent(ev)) {
                return controller
            }
        }
        return null
    }

    protected open fun findActiveController(ev: MotionEvent): Boolean {
        mActiveController = null
        if ((mTouchDispatchState and (TOUCH_DISPATCHING_GESTURE or TOUCH_DISPATCHING_PROXY)) == 0) {
            // Only look for controllers if we are not dispatching from gesture area and proxy is
            // not active
            mActiveController = findControllerToHandleTouch(ev)
        }
        return mActiveController != null
    }

    override fun onRequestSendAccessibilityEvent(child: View, event: AccessibilityEvent): Boolean {
        // Shortcuts can appear above folder
        val topView: View? = AbstractFloatingView.getTopOpenViewWithType(mActivity,
            AbstractFloatingView.TYPE_ACCESSIBLE)
        if (topView != null) {
            if (child === topView) {
                return super.onRequestSendAccessibilityEvent(child, event)
            }
            // Skip propagating onRequestSendAccessibilityEvent for all other children
            // which are not topView
            return false
        }
        return super.onRequestSendAccessibilityEvent(child, event)
    }

    override fun addChildrenForAccessibility(childrenForAccessibility: ArrayList<View>) {
        val topView: View? = AbstractFloatingView.getTopOpenViewWithType(mActivity,
            AbstractFloatingView.TYPE_ACCESSIBLE)
        if (topView != null) {
            // Only add the top view as a child for accessibility when it is open
            addAccessibleChildToList(topView, childrenForAccessibility)
        } else {
            super.addChildrenForAccessibility(childrenForAccessibility)
        }
    }

    protected fun addAccessibleChildToList(child: View, outList: ArrayList<View>) {
        if (child.isImportantForAccessibility) {
            outList.add(child)
        } else {
            child.addChildrenForAccessibility(outList)
        }
    }

    override fun onViewRemoved(child: View) {
        super.onViewRemoved(child)
        if (child is AbstractFloatingView) {
            // Handles the case where the view is removed without being properly closed.
            // This can happen if something goes wrong during a state change/transition.
            if (child.isOpen) {
                postDelayed({ child.close(false) }, getSingleFrameMs(context).toLong())
            }
        }
    }

    override fun onTouchEvent(ev: MotionEvent): Boolean {
        val action = ev.action
        if (action == ACTION_UP || action == ACTION_CANCEL) {
            mTouchCompleteListener?.onTouchComplete()
            mTouchCompleteListener = null
        }

        val active = mActiveController
        return if (active != null) {
            active.onControllerTouchEvent(ev)
        } else {
            // In case no child view handled the touch event, we may not get onIntercept anymore
            findActiveController(ev)
        }
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        when (ev.action) {
            ACTION_DOWN -> {
                val x = ev.x
                val y = ev.y
                mTouchDispatchState = mTouchDispatchState or TOUCH_DISPATCHING_VIEW

                if (y < mSystemGestureRegion.top ||
                    x < mSystemGestureRegion.left ||
                    x > (width - mSystemGestureRegion.right) ||
                    y > (height - mSystemGestureRegion.bottom)) {
                    mTouchDispatchState = mTouchDispatchState or TOUCH_DISPATCHING_GESTURE
                } else {
                    mTouchDispatchState = mTouchDispatchState and TOUCH_DISPATCHING_GESTURE.inv()
                }
            }
            ACTION_CANCEL, ACTION_UP -> {
                if (TestProtocol.sDebugTracing) {
                    Log.d(TestProtocol.NO_DRAG_TO_WORKSPACE,
                        "BaseDragLayer.ACTION_UP/CANCEL $ev")
                }
                mTouchDispatchState = mTouchDispatchState and TOUCH_DISPATCHING_GESTURE.inv()
                mTouchDispatchState = mTouchDispatchState and TOUCH_DISPATCHING_VIEW.inv()
            }
        }
        super.dispatchTouchEvent(ev)

        // We want to get all events so that mTouchDispatchSource is maintained properly
        return true
    }

    /**
     * Called before we are about to receive proxy events.
     *
     * @return false if we can't handle proxy at this time
     */
    fun prepareProxyEventStarting(): Boolean {
        mProxyTouchController = null
        if ((mTouchDispatchState and TOUCH_DISPATCHING_VIEW) != 0 && mActiveController != null) {
            // We are already dispatching using view system and have an active controller, we can't
            // handle another controller.

            // This flag was already cleared in proxy ACTION_UP or ACTION_CANCEL. Added here just
            // to be safe
            mTouchDispatchState = mTouchDispatchState and TOUCH_DISPATCHING_PROXY.inv()
            return false
        }

        mTouchDispatchState = mTouchDispatchState or TOUCH_DISPATCHING_PROXY
        return true
    }

    /**
     * Proxies the touch events to the gesture handlers
     */
    fun proxyTouchEvent(ev: MotionEvent): Boolean {
        val handled: Boolean
        val proxy = mProxyTouchController
        if (proxy != null) {
            handled = proxy.onControllerTouchEvent(ev)
        } else {
            mProxyTouchController = findControllerToHandleTouch(ev)
            handled = mProxyTouchController != null
        }
        val action = ev.action
        if (action == ACTION_UP || action == ACTION_CANCEL) {
            mProxyTouchController = null
            mTouchDispatchState = mTouchDispatchState and TOUCH_DISPATCHING_PROXY.inv()
        }
        return handled
    }

    /**
     * Determine the rect of the descendant in this DragLayer's coordinates
     *
     * @param descendant The descendant whose coordinates we want to find.
     * @param r The rect into which to place the results.
     * @return The factor by which this descendant is scaled relative to this DragLayer.
     */
    fun getDescendantRectRelativeToSelf(descendant: View, r: Rect): Float {
        mTmpRectPoints[0] = 0f
        mTmpRectPoints[1] = 0f
        mTmpRectPoints[2] = descendant.width.toFloat()
        mTmpRectPoints[3] = descendant.height.toFloat()
        val s = getDescendantCoordRelativeToSelf(descendant, mTmpRectPoints)
        r.left = Math.round(Math.min(mTmpRectPoints[0], mTmpRectPoints[2]))
        r.top = Math.round(Math.min(mTmpRectPoints[1], mTmpRectPoints[3]))
        r.right = Math.round(Math.max(mTmpRectPoints[0], mTmpRectPoints[2]))
        r.bottom = Math.round(Math.max(mTmpRectPoints[1], mTmpRectPoints[3]))
        return s
    }

    fun getLocationInDragLayer(child: View, loc: IntArray): Float {
        loc[0] = 0
        loc[1] = 0
        return getDescendantCoordRelativeToSelf(child, loc)
    }

    fun getDescendantCoordRelativeToSelf(descendant: View, coord: IntArray): Float {
        mTmpXY[0] = coord[0].toFloat()
        mTmpXY[1] = coord[1].toFloat()
        val scale = getDescendantCoordRelativeToSelf(descendant, mTmpXY)
        Utilities.roundArray(mTmpXY, coord)
        return scale
    }

    fun getDescendantCoordRelativeToSelf(descendant: View, coord: FloatArray): Float =
        getDescendantCoordRelativeToSelf(descendant, coord, false)

    /**
     * Given a coordinate relative to the descendant, find the coordinate in this DragLayer's
     * coordinates.
     *
     * @param descendant The descendant to which the passed coordinate is relative.
     * @param coord The coordinate that we want mapped.
     * @param includeRootScroll Whether or not to account for the scroll of the root descendant:
     *          sometimes this is relevant as in a child's coordinates within the root descendant.
     * @return The factor by which this descendant is scaled relative to this DragLayer. Caution
     *         this scale factor is assumed to be equal in X and Y, and so if at any point this
     *         assumption fails, we will need to return a pair of scale factors.
     */
    fun getDescendantCoordRelativeToSelf(
        descendant: View, coord: FloatArray,
        includeRootScroll: Boolean
    ): Float = Utilities.getDescendantCoordRelativeToAncestor(descendant, this,
        coord, includeRootScroll)

    /**
     * Inverse of [getDescendantCoordRelativeToSelf].
     */
    fun mapCoordInSelfToDescendant(descendant: View, coord: FloatArray) {
        Utilities.mapCoordInSelfToDescendant(descendant, this, coord)
    }

    /**
     * Inverse of [getDescendantCoordRelativeToSelf].
     */
    fun mapCoordInSelfToDescendant(descendant: View, coord: IntArray) {
        mTmpXY[0] = coord[0].toFloat()
        mTmpXY[1] = coord[1].toFloat()
        Utilities.mapCoordInSelfToDescendant(descendant, this, mTmpXY)
        Utilities.roundArray(mTmpXY, coord)
    }

    fun getViewRectRelativeToSelf(v: View, r: Rect) {
        val loc = IntArray(2)
        getLocationInWindow(loc)
        val x = loc[0]
        val y = loc[1]

        v.getLocationInWindow(loc)
        val vX = loc[0]
        val vY = loc[1]

        val left = vX - x
        val top = vY - y
        r.set(left, top, left + v.measuredWidth, top + v.measuredHeight)
    }

    override fun dispatchUnhandledMove(focused: View?, direction: Int): Boolean {
        // Consume the unhandled move if a container is open, to avoid switching pages underneath.
        return AbstractFloatingView.getTopOpenView(mActivity) != null
    }

    override fun onRequestFocusInDescendants(
        direction: Int,
        previouslyFocusedRect: Rect?
    ): Boolean {
        val topView: View? = AbstractFloatingView.getTopOpenView(mActivity)
        return topView?.requestFocus(direction, previouslyFocusedRect)
            ?: super.onRequestFocusInDescendants(direction, previouslyFocusedRect)
    }

    override fun addFocusables(views: ArrayList<View>, direction: Int, focusableMode: Int) {
        val topView: View? = AbstractFloatingView.getTopOpenView(mActivity)
        if (topView != null) {
            topView.addFocusables(views, direction)
        } else {
            super.addFocusables(views, direction, focusableMode)
        }
    }

    fun setTouchCompleteListener(listener: TouchCompleteListener?) {
        mTouchCompleteListener = listener
    }

    fun interface TouchCompleteListener {
        fun onTouchComplete()
    }

    override fun generateLayoutParams(attrs: AttributeSet): BaseDragLayer.LayoutParams =
        BaseDragLayer.LayoutParams(context, attrs)

    override fun generateDefaultLayoutParams(): BaseDragLayer.LayoutParams =
        BaseDragLayer.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT)

    // Override to allow type-checking of LayoutParams.
    override fun checkLayoutParams(p: ViewGroup.LayoutParams?): Boolean =
        p is BaseDragLayer.LayoutParams

    override fun generateLayoutParams(p: ViewGroup.LayoutParams): BaseDragLayer.LayoutParams =
        BaseDragLayer.LayoutParams(p)

    fun getAlphaProperty(index: Int): AlphaProperty = mMultiValueAlpha.getProperty(index)

    open fun dump(prefix: String, writer: PrintWriter) {
        writer.println(prefix + "DragLayer:")
        val active = mActiveController
        if (active != null) {
            writer.println("$prefix\tactiveController: $active")
            active.dump("$prefix\t", writer)
        }
        writer.println("$prefix\tdragLayerAlpha : $mMultiValueAlpha")
    }

    open class LayoutParams : InsettableFrameLayout.LayoutParams {
        @JvmField var x = 0
        @JvmField var y = 0
        @JvmField var customPosition = false

        constructor(c: Context, attrs: AttributeSet?) : super(c, attrs)

        constructor(width: Int, height: Int) : super(width, height)

        constructor(lp: ViewGroup.LayoutParams) : super(lp)
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        super.onLayout(changed, l, t, r, b)
        val count = childCount
        for (i in 0 until count) {
            val child = getChildAt(i)
            val flp = child.layoutParams as FrameLayout.LayoutParams
            if (flp is BaseDragLayer.LayoutParams) {
                if (flp.customPosition) {
                    child.layout(flp.x, flp.y, flp.x + flp.width, flp.y + flp.height)
                }
            }
        }
    }

    override fun dispatchApplyWindowInsets(insets: WindowInsets): WindowInsets {
        val gestureInsets = insets.getInsets(WindowInsets.Type.mandatorySystemGestures())
        mSystemGestureRegion.set(gestureInsets.left.toFloat(), gestureInsets.top.toFloat(),
            gestureInsets.right.toFloat(), gestureInsets.bottom.toFloat())
        return super.dispatchApplyWindowInsets(insets)
    }

    companion object {
        @JvmField
        val LAYOUT_X: Property<BaseDragLayer.LayoutParams, Int> =
            object : Property<BaseDragLayer.LayoutParams, Int>(Int::class.javaPrimitiveType, "x") {
                override fun get(lp: BaseDragLayer.LayoutParams): Int = lp.x

                override fun set(lp: BaseDragLayer.LayoutParams, x: Int) {
                    lp.x = x
                }
            }

        @JvmField
        val LAYOUT_Y: Property<BaseDragLayer.LayoutParams, Int> =
            object : Property<BaseDragLayer.LayoutParams, Int>(Int::class.javaPrimitiveType, "y") {
                override fun get(lp: BaseDragLayer.LayoutParams): Int = lp.y

                override fun set(lp: BaseDragLayer.LayoutParams, y: Int) {
                    lp.y = y
                }
            }

        // Touch is being dispatched through the normal view dispatch system
        private const val TOUCH_DISPATCHING_VIEW = 1 shl 0
        // Touch is being dispatched through the normal view dispatch system, and started at the
        // system gesture region
        private const val TOUCH_DISPATCHING_GESTURE = 1 shl 1
        // Touch is being dispatched through a proxy from InputMonitor
        private const val TOUCH_DISPATCHING_PROXY = 1 shl 2
    }
}
