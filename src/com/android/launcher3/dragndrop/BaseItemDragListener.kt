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
package com.android.launcher3.dragndrop

import android.content.Intent
import android.graphics.Point
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.DragEvent
import android.view.View
import com.android.launcher3.AbstractFloatingView
import com.android.launcher3.DragSource
import com.android.launcher3.DropTarget.DragObject
import com.android.launcher3.Launcher
import com.android.launcher3.LauncherState.Companion.NORMAL
import com.android.launcher3.R
import com.android.launcher3.states.InternalStateHandler
import com.android.launcher3.states.RotationHelper.Companion.REQUEST_LOCK
import com.android.launcher3.states.RotationHelper.Companion.REQUEST_NONE
import com.android.launcher3.widget.PendingItemDragHelper
import java.util.UUID

/**
 * [DragSource] for handling drop from a different window.
 */
abstract class BaseItemDragListener(
    // Position of preview relative to the touch location
    private val mPreviewRect: Rect,
    private val mPreviewBitmapWidth: Int,
    private val mPreviewViewWidth: Int
) : InternalStateHandler(), View.OnDragListener, DragSource, DragOptions.PreDragCondition {

    // Randomly generated id used to verify the drag event.
    private val mId: String = UUID.randomUUID().toString()

    @JvmField
    protected var mLauncher: Launcher? = null
    private var mDragController: DragController? = null
    private var mDragStartTime: Long = 0

    val mimeType: String
        get() = MIME_TYPE_PREFIX + mId

    public override fun init(launcher: Launcher, alreadyOnHome: Boolean): Boolean {
        AbstractFloatingView.closeAllOpenViews(launcher, alreadyOnHome)
        launcher.stateManager.goToState(NORMAL, alreadyOnHome /* animated */)
        launcher.dragLayer.setOnDragListener(this)
        launcher.rotationHelper.setStateHandlerRequest(REQUEST_LOCK)

        mLauncher = launcher
        mDragController = launcher.dragController
        return false
    }

    override fun onDrag(view: View, event: DragEvent): Boolean {
        val dragController = mDragController
        if (mLauncher == null || dragController == null) {
            postCleanup()
            return false
        }
        if (event.action == DragEvent.ACTION_DRAG_STARTED) {
            return if (onDragStart(event)) {
                true
            } else {
                postCleanup()
                false
            }
        }
        return dragController.onDragEvent(mDragStartTime, event)
    }

    protected open fun onDragStart(event: DragEvent): Boolean {
        return onDragStart(event, this)
    }

    protected fun onDragStart(event: DragEvent,
            preDragCondition: DragOptions.PreDragCondition?): Boolean {
        val desc = event.clipDescription
        if (desc == null || !desc.hasMimeType(mimeType)) {
            Log.e(TAG, "Someone started a dragAndDrop before us.")
            return false
        }

        val downPos = Point(event.x.toInt(), event.y.toInt())
        val options = DragOptions()
        options.systemDndStartPoint = downPos
        options.preDragCondition = preDragCondition

        // We use drag event position as the screenPos for the preview image. Since mPreviewRect
        // already includes the view position relative to the drag event on the source window,
        // and the absolute position (position relative to the screen) of drag event is same
        // across windows, using drag position here give a good estimate for relative position
        // to source window.
        createDragHelper().startDrag(Rect(mPreviewRect),
            mPreviewBitmapWidth, mPreviewViewWidth, downPos, this, options)
        mDragStartTime = SystemClock.uptimeMillis()
        return true
    }

    protected abstract fun createDragHelper(): PendingItemDragHelper

    override fun shouldStartDrag(distanceDragged: Double): Boolean {
        // Stay in pre-drag mode, if workspace is locked.
        return !mLauncher!!.isWorkspaceLocked
    }

    override fun onPreDragStart(dragObject: DragObject) {
        val launcher = mLauncher!!
        // The predrag starts when the workspace is not yet loaded. In some cases we set
        // the dragLayer alpha to 0 to have a nice fade-in animation. But that will prevent the
        // dragView from being visible. Instead just skip the fade-in animation here.
        launcher.dragLayer.alpha = 1f

        dragObject.dragView!!.setColor(
            launcher.resources.getColor(R.color.delete_target_hover_tint, null))
    }

    override fun onPreDragEnd(dragObject: DragObject, dragStarted: Boolean) {
        if (dragStarted) {
            dragObject.dragView!!.setColor(0)
        }
    }

    override fun onDropCompleted(target: View?, d: DragObject, success: Boolean) {
        postCleanup()
    }

    protected open fun postCleanup() {
        clearReference()
        val launcher = mLauncher
        if (launcher != null) {
            // Remove any drag params from the launcher intent since the drag operation is
            // complete.
            val newIntent = Intent(launcher.intent)
            newIntent.removeExtra(EXTRA_PIN_ITEM_DRAG_LISTENER)
            launcher.intent = newIntent
        }

        Handler(Looper.getMainLooper()).post { removeListener() }
    }

    fun removeListener() {
        val launcher = mLauncher ?: return
        launcher.rotationHelper.setStateHandlerRequest(REQUEST_NONE)
        launcher.dragLayer.setOnDragListener(null)
    }

    companion object {
        private const val TAG = "BaseItemDragListener"

        private const val MIME_TYPE_PREFIX = "com.android.launcher3.drag_and_drop/"
        const val EXTRA_PIN_ITEM_DRAG_LISTENER = "pin_item_drag_listener"
    }
}
