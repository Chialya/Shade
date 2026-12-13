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

import android.animation.ValueAnimator
import android.graphics.Bitmap
import android.graphics.Point
import android.graphics.Rect
import android.os.IBinder
import android.util.Log
import android.view.DragEvent
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import com.android.launcher3.AbstractFloatingView
import com.android.launcher3.AbstractFloatingView.Companion.TYPE_DISCOVERY_BOUNCE
import com.android.launcher3.DragSource
import com.android.launcher3.DropTarget
import com.android.launcher3.ItemInfo
import com.android.launcher3.Launcher
import com.android.launcher3.LauncherAnimUtils.SPRING_LOADED_EXIT_DELAY
import com.android.launcher3.LauncherState.Companion.NORMAL
import com.android.launcher3.R
import com.android.launcher3.WorkspaceItemInfo
import com.android.launcher3.accessibility.DragViewStateAnnouncer
import com.android.launcher3.testing.TestProtocol
import com.android.launcher3.util.ItemInfoMatcher
import com.android.launcher3.util.TouchController
import com.android.launcher3.util.UiThreadHelper
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * Class for initiating a drag within a view or across multiple views.
 */
class DragController(private val mLauncher: Launcher) : DragDriver.EventListener,
    TouchController {

    private val mFlingToDeleteHelper = FlingToDeleteHelper(mLauncher)

    // temporaries to avoid gc thrash
    private val mRectTemp = Rect()
    private val mCoordinatesTemp = IntArray(2)

    /**
     * Drag driver for the current drag/drop operation, or null if there is no active DND
     * operation. It's null during accessible drag operations.
     */
    private var mDragDriver: DragDriver? = null

    /** Options controlling the drag behavior. */
    private var mOptions: DragOptions? = null

    /** X coordinate of the down event. */
    private var mMotionDownX = 0

    /** Y coordinate of the down event. */
    private var mMotionDownY = 0

    private var mDragObject: DropTarget.DragObject? = null

    /** Who can receive drop events */
    private val mDropTargets = ArrayList<DropTarget>()
    private val mListeners = ArrayList<DragListener>()

    /** The window token used as the parent for the DragView. */
    private var mWindowToken: IBinder? = null

    private var mMoveTarget: View? = null

    private var mLastDropTarget: DropTarget? = null

    private val mLastTouch = IntArray(2)
    private var mLastTouchUpTime: Long = -1
    private var mLastTouchClassification = 0
    private var mDistanceSinceScroll = 0

    private val mTmpPoint = IntArray(2)
    private val mDragLayerRect = Rect()

    private var mIsInPreDrag = false

    /**
     * Interface to receive notifications when a drag starts or stops
     */
    interface DragListener {
        /**
         * A drag has begun
         *
         * @param dragObject The object being dragged
         * @param options Options used to start the drag
         */
        fun onDragStart(dragObject: DropTarget.DragObject, options: DragOptions)

        /**
         * The drag has ended
         */
        fun onDragEnd()
    }

    /**
     * Starts a drag.
     * When the drag is started, the UI automatically goes into spring loaded mode. On a
     * successful drop, it is the responsibility of the [DropTarget] to exit out of the spring
     * loaded mode. If the drop was cancelled for some reason, the UI will automatically exit out
     * of this mode.
     *
     * @param b The bitmap to display as the drag image.  It will be re-scaled to the
     *          enlarged size.
     * @param dragLayerX The x position in the DragLayer of the left-top of the bitmap.
     * @param dragLayerY The y position in the DragLayer of the left-top of the bitmap.
     * @param source An object representing where the drag originated
     * @param dragInfo The data associated with the object that is being dragged
     * @param dragRegion Coordinates within the bitmap b for the position of item being dragged.
     *          Makes dragging feel more precise, e.g. you can clip out a transparent border
     */
    fun startDrag(b: Bitmap, dragLayerX: Int, dragLayerY: Int,
            source: DragSource, dragInfo: ItemInfo, dragOffset: Point?, dragRegion: Rect?,
            initialDragViewScale: Float, dragViewScaleOnDrop: Float,
            options: DragOptions): DragView {
        if (PROFILE_DRAWING_DURING_DRAG) {
            android.os.Debug.startMethodTracing("Launcher")
        }

        // Hide soft keyboard, if visible
        UiThreadHelper.hideKeyboardAsync(mLauncher, mWindowToken)
        AbstractFloatingView.closeOpenViews(mLauncher, false, TYPE_DISCOVERY_BOUNCE)

        mOptions = options
        val systemDndStartPoint = options.systemDndStartPoint
        if (systemDndStartPoint != null) {
            mMotionDownX = systemDndStartPoint.x
            mMotionDownY = systemDndStartPoint.y
        }

        val registrationX = mMotionDownX - dragLayerX
        val registrationY = mMotionDownY - dragLayerY

        val dragRegionLeft = dragRegion?.left ?: 0
        val dragRegionTop = dragRegion?.top ?: 0

        mLastDropTarget = null

        val dragObject = DropTarget.DragObject()
        mDragObject = dragObject

        mIsInPreDrag = options.preDragCondition != null &&
                !options.preDragCondition!!.shouldStartDrag(0.0)

        val res = mLauncher.resources
        val scaleDps = if (mIsInPreDrag)
            res.getDimensionPixelSize(R.dimen.pre_drag_view_scale).toFloat() else 0f
        val dragView = DragView(mLauncher, b, registrationX,
            registrationY, initialDragViewScale, dragViewScaleOnDrop, scaleDps)
        dragObject.dragView = dragView
        dragView.setItemInfo(dragInfo)
        dragObject.dragComplete = false
        if (options.isAccessibleDrag) {
            // For an accessible drag, we assume the view is being dragged from the center.
            dragObject.xOffset = b.width / 2
            dragObject.yOffset = b.height / 2
            dragObject.accessibleDrag = true
        } else {
            dragObject.xOffset = mMotionDownX - (dragLayerX + dragRegionLeft)
            dragObject.yOffset = mMotionDownY - (dragLayerY + dragRegionTop)
            dragObject.stateAnnouncer = DragViewStateAnnouncer.createFor(dragView)

            mDragDriver = DragDriver.create(mLauncher, this, dragObject, options)
        }

        dragObject.dragSource = source
        dragObject.dragInfo = dragInfo
        dragObject.originalDragInfo = ItemInfo()
        dragObject.originalDragInfo!!.copyFrom(dragInfo)

        if (dragOffset != null) {
            dragView.dragVisualizeOffset = Point(dragOffset)
        }
        if (dragRegion != null) {
            dragView.dragRegion = Rect(dragRegion)
        }

        mLauncher.dragLayer.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        dragView.show(mLastTouch[0], mLastTouch[1])
        mDistanceSinceScroll = 0

        if (!mIsInPreDrag) {
            callOnDragStart()
        } else {
            options.preDragCondition?.onPreDragStart(dragObject)
        }

        handleMoveEvent(mLastTouch[0], mLastTouch[1])
        return dragView
    }

    private fun callOnDragStart() {
        val options = mOptions!!
        val dragObject = mDragObject!!
        options.preDragCondition?.onPreDragEnd(dragObject, true /* dragStarted*/)
        mIsInPreDrag = false
        for (listener in ArrayList(mListeners)) {
            listener.onDragStart(dragObject, options)
        }
    }

    fun addFirstFrameAnimationHelper(anim: ValueAnimator) {
        mDragObject?.dragView?.mFirstFrameAnimatorHelper?.addTo(anim)
    }

    /**
     * Call this from a drag source view like this:
     *
     * <pre>
     *  @Override
     *  public boolean dispatchKeyEvent(KeyEvent event) {
     *      return mDragController.dispatchKeyEvent(this, event)
     *              || super.dispatchKeyEvent(event);
     * </pre>
     */
    fun dispatchKeyEvent(@Suppress("UNUSED_PARAMETER") event: KeyEvent?): Boolean {
        return mDragDriver != null
    }

    val isDragging: Boolean
        get() = mDragDriver != null || (mOptions != null && mOptions!!.isAccessibleDrag)

    /**
     * Stop dragging without dropping.
     */
    fun cancelDrag() {
        if (isDragging) {
            val dragObject = mDragObject!!
            mLastDropTarget?.onDragExit(dragObject)
            dragObject.deferDragViewCleanupPostAnimation = false
            dragObject.cancelled = true
            dragObject.dragComplete = true
            if (!mIsInPreDrag) {
                dispatchDropComplete(null, false)
            }
        }
        endDrag()
    }

    private fun dispatchDropComplete(dropTarget: View?, accepted: Boolean) {
        val dragObject = mDragObject!!
        if (!accepted) {
            // If it was not accepted, cleanup the state. If it was accepted, it is the
            // responsibility of the drop target to cleanup the state.
            mLauncher.stateManager.goToState(NORMAL, SPRING_LOADED_EXIT_DELAY.toLong())
            dragObject.deferDragViewCleanupPostAnimation = false
        }

        dragObject.dragSource!!.onDropCompleted(dropTarget, dragObject, accepted)
    }

    fun onAppsRemoved(matcher: ItemInfoMatcher) {
        // Cancel the current drag if we are removing an app that we are dragging
        val dragObject = mDragObject ?: return
        val dragInfo = dragObject.dragInfo
        if (dragInfo is WorkspaceItemInfo) {
            val cn = dragInfo.targetComponent
            if (cn != null && matcher.matches(dragInfo, cn)) {
                cancelDrag()
            }
        }
    }

    private fun endDrag() {
        if (isDragging) {
            mDragDriver = null
            var isDeferred = false
            val dragObject = mDragObject!!
            val dragView = dragObject.dragView
            if (dragView != null) {
                isDeferred = dragObject.deferDragViewCleanupPostAnimation
                if (!isDeferred) {
                    dragView.remove()
                } else if (mIsInPreDrag) {
                    animateDragViewToOriginalPosition(null, null, -1)
                }
                dragObject.dragView = null
            }

            // Only end the drag if we are not deferred
            if (!isDeferred) {
                callOnDragEnd()
            }
        }

        mFlingToDeleteHelper.releaseVelocityTracker()
    }

    fun animateDragViewToOriginalPosition(onComplete: Runnable?,
            originalIcon: View?, duration: Int) {
        val onCompleteRunnable = Runnable {
            originalIcon?.visibility = View.VISIBLE
            onComplete?.run()
        }
        mDragObject!!.dragView!!.animateTo(mMotionDownX, mMotionDownY, onCompleteRunnable,
            duration)
    }

    private fun callOnDragEnd() {
        if (mIsInPreDrag) {
            mOptions?.preDragCondition?.onPreDragEnd(mDragObject!!, false /* dragStarted*/)
        }
        mIsInPreDrag = false
        mOptions = null
        for (listener in ArrayList(mListeners)) {
            listener.onDragEnd()
        }
    }

    /**
     * This only gets called as a result of drag view cleanup being deferred in endDrag();
     */
    fun onDeferredEndDrag(dragView: DragView) {
        dragView.remove()

        if (mDragObject!!.deferDragViewCleanupPostAnimation) {
            // If we skipped calling onDragEnd() before, do it now
            callOnDragEnd()
        }
    }

    /**
     * Clamps the position to the drag layer bounds.
     */
    private fun getClampedDragLayerPos(x: Float, y: Float): IntArray {
        mLauncher.dragLayer.getLocalVisibleRect(mDragLayerRect)
        mTmpPoint[0] = max(mDragLayerRect.left.toFloat(),
            min(x, (mDragLayerRect.right - 1).toFloat())).toInt()
        mTmpPoint[1] = max(mDragLayerRect.top.toFloat(),
            min(y, (mDragLayerRect.bottom - 1).toFloat())).toInt()
        return mTmpPoint
    }

    val lastGestureUpTime: Long
        get() = if (mDragDriver != null) {
            System.currentTimeMillis()
        } else {
            mLastTouchUpTime
        }

    fun resetLastGestureUpTime() {
        mLastTouchUpTime = -1
    }

    override fun onDriverDragMove(x: Float, y: Float) {
        val dragLayerPos = getClampedDragLayerPos(x, y)

        handleMoveEvent(dragLayerPos[0], dragLayerPos[1])
    }

    override fun onDriverDragExitWindow() {
        mLastDropTarget?.let {
            it.onDragExit(mDragObject!!)
            mLastDropTarget = null
        }
    }

    override fun onDriverDragEnd(x: Float, y: Float) {
        val dropTarget: DropTarget?
        val flingAnimation = mFlingToDeleteHelper.getFlingAnimation(mDragObject!!, mOptions!!)
        dropTarget = if (flingAnimation != null) {
            mFlingToDeleteHelper.dropTarget
        } else {
            findDropTarget(x.toInt(), y.toInt(), mCoordinatesTemp)
        }

        drop(dropTarget, flingAnimation)

        endDrag()
    }

    override fun onDriverDragCancel() {
        cancelDrag()
    }

    /**
     * Call this from a drag source view.
     */
    override fun onControllerInterceptTouchEvent(ev: MotionEvent): Boolean {
        if (mOptions != null && mOptions!!.isAccessibleDrag) {
            return false
        }

        // Update the velocity tracker
        mFlingToDeleteHelper.recordMotionEvent(ev)

        val action = ev.action
        val dragLayerPos = getClampedDragLayerPos(ev.x, ev.y)
        val dragLayerX = dragLayerPos[0]
        val dragLayerY = dragLayerPos[1]
        mLastTouch[0] = dragLayerX
        mLastTouch[1] = dragLayerY
        mLastTouchClassification = ev.classification

        when (action) {
            MotionEvent.ACTION_DOWN -> {
                // Remember location of down touch
                mMotionDownX = dragLayerX
                mMotionDownY = dragLayerY
            }
            MotionEvent.ACTION_UP -> mLastTouchUpTime = System.currentTimeMillis()
        }

        return mDragDriver?.onInterceptTouchEvent(ev) ?: false
    }

    /**
     * Call this from a drag source view.
     */
    fun onDragEvent(dragStartTime: Long, event: DragEvent): Boolean {
        mFlingToDeleteHelper.recordDragEvent(dragStartTime, event)
        return mDragDriver?.onDragEvent(event) ?: false
    }

    /**
     * Call this from a drag view.
     */
    fun onDragViewAnimationEnd() {
        mDragDriver?.onDragViewAnimationEnd()
    }

    /**
     * Sets the view that should handle move events.
     */
    fun setMoveTarget(view: View?) {
        mMoveTarget = view
    }

    fun dispatchUnhandledMove(focused: View?, direction: Int): Boolean {
        return mMoveTarget?.dispatchUnhandledMove(focused, direction) ?: false
    }

    private fun handleMoveEvent(x: Int, y: Int) {
        val dragObject = mDragObject!!
        dragObject.dragView!!.move(x, y)

        // Drop on someone?
        val coordinates = mCoordinatesTemp
        val dropTarget = findDropTarget(x, y, coordinates)
        dragObject.x = coordinates[0]
        dragObject.y = coordinates[1]
        checkTouchMove(dropTarget)

        // Check if we are hovering over the scroll areas
        mDistanceSinceScroll = (mDistanceSinceScroll +
                hypot((mLastTouch[0] - x).toDouble(), (mLastTouch[1] - y).toDouble())).toInt()
        mLastTouch[0] = x
        mLastTouch[1] = y

        var distanceDragged = mDistanceSinceScroll
        if (mLastTouchClassification == MotionEvent.CLASSIFICATION_DEEP_PRESS) {
            distanceDragged /= DEEP_PRESS_DISTANCE_FACTOR
        }
        val preDragCondition = mOptions?.preDragCondition
        if (mIsInPreDrag && preDragCondition != null &&
            preDragCondition.shouldStartDrag(distanceDragged.toDouble())) {
            callOnDragStart()
        }
    }

    val distanceDragged: Float
        get() = mDistanceSinceScroll.toFloat()

    fun forceTouchMove() {
        val dummyCoordinates = mCoordinatesTemp
        val dropTarget = findDropTarget(mLastTouch[0], mLastTouch[1], dummyCoordinates)
        mDragObject!!.x = dummyCoordinates[0]
        mDragObject!!.y = dummyCoordinates[1]
        checkTouchMove(dropTarget)
    }

    private fun checkTouchMove(dropTarget: DropTarget?) {
        if (dropTarget != null) {
            if (mLastDropTarget !== dropTarget) {
                mLastDropTarget?.onDragExit(mDragObject!!)
                dropTarget.onDragEnter(mDragObject!!)
            }
            dropTarget.onDragOver(mDragObject!!)
        } else {
            mLastDropTarget?.onDragExit(mDragObject!!)
        }
        mLastDropTarget = dropTarget
    }

    /**
     * Call this from a drag source view.
     */
    override fun onControllerTouchEvent(ev: MotionEvent): Boolean {
        val dragDriver = mDragDriver
        if (dragDriver == null || mOptions == null || mOptions!!.isAccessibleDrag) {
            return false
        }

        // Update the velocity tracker
        mFlingToDeleteHelper.recordMotionEvent(ev)

        val action = ev.action
        val dragLayerPos = getClampedDragLayerPos(ev.x, ev.y)
        val dragLayerX = dragLayerPos[0]
        val dragLayerY = dragLayerPos[1]

        when (action) {
            MotionEvent.ACTION_DOWN -> {
                // Remember where the motion event started
                mMotionDownX = dragLayerX
                mMotionDownY = dragLayerY
            }
        }

        return dragDriver.onTouchEvent(ev)
    }

    /**
     * Since accessible drag and drop won't cause the same sequence of touch events, we manually
     * inject the appropriate state.
     */
    fun prepareAccessibleDrag(x: Int, y: Int) {
        mMotionDownX = x
        mMotionDownY = y
    }

    /**
     * As above, since accessible drag and drop won't cause the same sequence of touch events,
     * we manually ensure appropriate drag and drop events get emulated for accessible drag.
     */
    fun completeAccessibleDrag(location: IntArray) {
        val coordinates = mCoordinatesTemp

        // We make sure that we prime the target for drop.
        val dropTarget = findDropTarget(location[0], location[1], coordinates)
        mDragObject!!.x = coordinates[0]
        mDragObject!!.y = coordinates[1]
        checkTouchMove(dropTarget)

        dropTarget.prepareAccessibilityDrop()
        // Perform the drop
        drop(dropTarget, null)
        endDrag()
    }

    private fun drop(dropTarget: DropTarget?, flingAnimation: Runnable?) {
        if (TestProtocol.sDebugTracing) {
            Log.d(TestProtocol.NO_DRAG_TO_WORKSPACE, "DragController.drop")
        }
        val dragObject = mDragObject!!
        val coordinates = mCoordinatesTemp
        dragObject.x = coordinates[0]
        dragObject.y = coordinates[1]

        // Move dragging to the final target.
        if (dropTarget !== mLastDropTarget) {
            mLastDropTarget?.onDragExit(dragObject)
            mLastDropTarget = dropTarget
            dropTarget?.onDragEnter(dragObject)
        }

        dragObject.dragComplete = true
        if (mIsInPreDrag) {
            dropTarget?.onDragExit(dragObject)
            return
        }

        // Drop onto the target.
        var accepted = false
        if (dropTarget != null) {
            dropTarget.onDragExit(dragObject)
            if (dropTarget.acceptDrop(dragObject)) {
                if (flingAnimation != null) {
                    flingAnimation.run()
                } else {
                    dropTarget.onDrop(dragObject, mOptions!!)
                }
                accepted = true
            }
        }
        val dropTargetAsView = dropTarget as? View
        dispatchDropComplete(dropTargetAsView, accepted)
    }

    private fun findDropTarget(x: Int, y: Int, dropCoordinates: IntArray): DropTarget {
        val dragObject = mDragObject!!
        dragObject.x = x
        dragObject.y = y

        val r = mRectTemp
        val dropTargets = mDropTargets
        val count = dropTargets.size
        for (i in count - 1 downTo 0) {
            val target = dropTargets[i]
            if (!target.isDropEnabled()) continue

            target.getHitRectRelativeToDragLayer(r)
            if (r.contains(x, y)) {
                dropCoordinates[0] = x
                dropCoordinates[1] = y
                mLauncher.dragLayer.mapCoordInSelfToDescendant(target as View, dropCoordinates)
                return target
            }
        }
        // Pass all unhandled drag to workspace. Workspace finds the correct
        // cell layout to drop to in the existing drag/drop logic.
        dropCoordinates[0] = x
        dropCoordinates[1] = y
        mLauncher.dragLayer.mapCoordInSelfToDescendant(mLauncher.workspace, dropCoordinates)
        return mLauncher.workspace
    }

    fun setWindowToken(token: IBinder?) {
        mWindowToken = token
    }

    /**
     * Sets the drag listener which will be notified when a drag starts or ends.
     */
    fun addDragListener(l: DragListener) {
        mListeners.add(l)
    }

    /**
     * Remove a previously installed drag listener.
     */
    fun removeDragListener(l: DragListener) {
        mListeners.remove(l)
    }

    /**
     * Add a DropTarget to the list of potential places to receive drop events.
     */
    fun addDropTarget(target: DropTarget) {
        mDropTargets.add(target)
    }

    /**
     * Don't send drop events to <em>target</em> any more.
     */
    fun removeDropTarget(target: DropTarget) {
        mDropTargets.remove(target)
    }

    companion object {
        private const val PROFILE_DRAWING_DURING_DRAG = false

        /**
         * When a drag is started from a deep press, you need to drag this much farther than
         * normal to end a pre-drag. See [DragOptions.PreDragCondition.shouldStartDrag].
         */
        private const val DEEP_PRESS_DISTANCE_FACTOR = 3
    }
}
