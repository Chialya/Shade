/*
 * Copyright (C) 2015 The Android Open Source Project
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

import android.content.Context
import android.util.Log
import android.view.DragEvent
import android.view.MotionEvent
import com.android.launcher3.DropTarget.DragObject
import com.android.launcher3.testing.TestProtocol

/**
 * Base class for driving a drag/drop operation.
 */
abstract class DragDriver(@JvmField protected val mEventListener: EventListener) {

    interface EventListener {
        fun onDriverDragMove(x: Float, y: Float)
        fun onDriverDragExitWindow()
        fun onDriverDragEnd(x: Float, y: Float)
        fun onDriverDragCancel()
    }

    /**
     * Handles ending of the DragView animation.
     */
    open fun onDragViewAnimationEnd() {}

    open fun onTouchEvent(ev: MotionEvent): Boolean {
        when (ev.action) {
            MotionEvent.ACTION_MOVE -> mEventListener.onDriverDragMove(ev.x, ev.y)
            MotionEvent.ACTION_UP -> {
                if (TestProtocol.sDebugTracing) {
                    Log.d(TestProtocol.NO_DRAG_TO_WORKSPACE, "DragDriver.ACTION_UP")
                }
                mEventListener.onDriverDragMove(ev.x, ev.y)
                mEventListener.onDriverDragEnd(ev.x, ev.y)
            }
            MotionEvent.ACTION_CANCEL -> {
                if (TestProtocol.sDebugTracing) {
                    Log.d(TestProtocol.NO_DRAG_TO_WORKSPACE, "DragDriver.ACTION_CANCEL")
                }
                mEventListener.onDriverDragCancel()
            }
        }

        return true
    }

    abstract fun onDragEvent(event: DragEvent): Boolean

    open fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        when (ev.action) {
            MotionEvent.ACTION_UP -> mEventListener.onDriverDragEnd(ev.x, ev.y)
            MotionEvent.ACTION_CANCEL -> mEventListener.onDriverDragCancel()
        }

        return true
    }

    companion object {
        @JvmStatic
        fun create(context: Context, dragController: DragController,
                dragObject: DragObject, options: DragOptions): DragDriver {
            return if (options.systemDndStartPoint != null) {
                SystemDragDriver(dragController, context, dragObject)
            } else {
                InternalDragDriver(dragController)
            }
        }
    }
}

/**
 * Class for driving a system (i.e. framework) drag/drop operation.
 */
internal class SystemDragDriver(
    dragController: DragController,
    @Suppress("UNUSED_PARAMETER") context: Context,
    @Suppress("UNUSED_PARAMETER") dragObject: DragObject
) : DragDriver(dragController) {

    var mLastX = 0f
    var mLastY = 0f

    override fun onTouchEvent(ev: MotionEvent): Boolean = false

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean = false

    override fun onDragEvent(event: DragEvent): Boolean {
        return when (event.action) {
            DragEvent.ACTION_DRAG_STARTED -> {
                mLastX = event.x
                mLastY = event.y
                true
            }
            DragEvent.ACTION_DRAG_ENTERED -> true
            DragEvent.ACTION_DRAG_LOCATION -> {
                mLastX = event.x
                mLastY = event.y
                mEventListener.onDriverDragMove(event.x, event.y)
                true
            }
            DragEvent.ACTION_DROP -> {
                mLastX = event.x
                mLastY = event.y
                mEventListener.onDriverDragMove(event.x, event.y)
                mEventListener.onDriverDragEnd(mLastX, mLastY)
                true
            }
            DragEvent.ACTION_DRAG_EXITED -> {
                mEventListener.onDriverDragExitWindow()
                true
            }
            DragEvent.ACTION_DRAG_ENDED -> {
                mEventListener.onDriverDragCancel()
                true
            }
            else -> false
        }
    }
}

/**
 * Class for driving an internal (i.e. not using framework) drag/drop operation.
 */
internal class InternalDragDriver(dragController: DragController) : DragDriver(dragController) {
    override fun onDragEvent(event: DragEvent): Boolean = false
}
