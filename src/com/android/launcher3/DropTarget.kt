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

import android.graphics.Rect
import com.android.launcher3.accessibility.DragViewStateAnnouncer
import com.android.launcher3.dragndrop.DragOptions
import com.android.launcher3.dragndrop.DragView

/**
 * Interface defining an object that can receive a drag.
 *
 */
interface DropTarget {

    open class DragObject {
        @JvmField var x = -1
        @JvmField var y = -1

        /** X offset from the upper-left corner of the cell to where we touched.  */
        @JvmField var xOffset = -1

        /** Y offset from the upper-left corner of the cell to where we touched.  */
        @JvmField var yOffset = -1

        /** This indicates whether a drag is in final stages, either drop or cancel. It
         * differentiates onDragExit, since this is called when the drag is ending, above
         * the current drag target, or when the drag moves off the current drag object.
         */
        @JvmField var dragComplete = false

        /** The view that moves around while you drag.  */
        @JvmField var dragView: DragView? = null

        /** The data associated with the object, after item is dropped. */
        @JvmField var dragInfo: ItemInfo? = null

        /** The data associated with the object  being dragged */
        @JvmField var originalDragInfo: ItemInfo? = null

        /** Where the drag originated */
        @JvmField var dragSource: DragSource? = null

        /** The object is part of an accessible drag operation */
        @JvmField var accessibleDrag = false

        /** Indicates that the drag operation was cancelled */
        @JvmField var cancelled = false

        /** Defers removing the DragView from the DragLayer until after the drop animation. */
        @JvmField var deferDragViewCleanupPostAnimation = true

        @JvmField var stateAnnouncer: DragViewStateAnnouncer? = null

        /**
         * This is used to compute the visual center of the dragView. This point is then
         * used to visualize drop locations and determine where to drop an item. The idea is that
         * the visual center represents the user's interpretation of where the item is, and hence
         * is the appropriate point to use when determining drop location.
         */
        fun getVisualCenter(recycle: FloatArray?): FloatArray {
            val res = recycle ?: FloatArray(2)
            val dragRegion = dragView!!.dragRegion!!

            // These represent the visual top and left of drag view if a dragRect was provided.
            // If a dragRect was not provided, then they correspond to the actual view left and
            // top, as the dragRect is in that case taken to be the entire dragView.
            val left = x - xOffset - dragRegion.left
            val top = y - yOffset - dragRegion.top

            // In order to find the visual center, we shift by half the dragRect
            res[0] = (left + dragRegion.width() / 2).toFloat()
            res[1] = (top + dragRegion.height() / 2).toFloat()

            return res
        }
    }

    /**
     * Used to temporarily disable certain drop targets
     *
     * @return boolean specifying whether this drop target is currently enabled
     */
    fun isDropEnabled(): Boolean

    /**
     * Handle an object being dropped on the DropTarget.
     *
     * This will be called only if this target previously returned true for [acceptDrop]. It
     * is the responsibility of this target to exit out of the spring loaded mode (either
     * immediately or after any pending animations).
     *
     * If the drop was cancelled for some reason, onDrop will never get called, the UI will
     * automatically exit out of this mode.
     */
    fun onDrop(dragObject: DragObject, options: DragOptions)

    fun onDragEnter(dragObject: DragObject)

    fun onDragOver(dragObject: DragObject)

    fun onDragExit(dragObject: DragObject)

    /**
     * Check if a drop action can occur at, or near, the requested location.
     * This will be called just before onDrop.
     * @return True if the drop will be accepted, false otherwise.
     */
    fun acceptDrop(dragObject: DragObject): Boolean

    fun prepareAccessibilityDrop()

    // These methods are implemented in Views
    fun getHitRectRelativeToDragLayer(outRect: Rect)
}
