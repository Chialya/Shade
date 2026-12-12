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

package com.android.launcher3.accessibility

import android.content.Context
import android.graphics.Rect
import android.os.Bundle
import android.view.View
import android.view.View.OnClickListener
import android.view.accessibility.AccessibilityEvent
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import androidx.customview.widget.ExploreByTouchHelper
import com.android.launcher3.CellLayout
import com.android.launcher3.Launcher
import com.android.launcher3.R

/**
 * Helper class to make drag-and-drop in a [CellLayout] accessible.
 */
abstract class DragAndDropAccessibilityDelegate(forView: CellLayout) :
    ExploreByTouchHelper(forView), OnClickListener {

    @JvmField
    protected val mView: CellLayout = forView
    @JvmField
    protected val mContext: Context = mView.context
    @JvmField
    protected val mDelegate: LauncherAccessibilityDelegate =
        Launcher.getLauncher(mContext).getAccessibilityDelegate()

    private val mTempRect = Rect()

    override fun getVirtualViewAt(x: Float, y: Float): Int {
        if (x < 0 || y < 0 || x > mView.measuredWidth || y > mView.measuredHeight) {
            return ExploreByTouchHelper.INVALID_ID
        }
        mView.pointToCellExact(x.toInt(), y.toInt(), sTempArray)

        // Map cell to id
        val id = sTempArray[0] + sTempArray[1] * mView.countX
        return intersectsValidDropTarget(id)
    }

    /**
     * @return the view id of the top left corner of a valid drop region or
     * [INVALID_POSITION] if there is no such valid region.
     */
    protected abstract fun intersectsValidDropTarget(id: Int): Int

    override fun getVisibleVirtualViews(virtualViews: MutableList<Int>) {
        // We create a virtual view for each cell of the grid
        // The cell ids correspond to cells in reading order.
        val nCells = mView.countX * mView.countY

        for (i in 0 until nCells) {
            if (intersectsValidDropTarget(i) == i) {
                virtualViews.add(i)
            }
        }
    }

    override fun onPerformActionForVirtualView(viewId: Int, action: Int, args: Bundle?): Boolean {
        if (action == AccessibilityNodeInfoCompat.ACTION_CLICK
            && viewId != ExploreByTouchHelper.INVALID_ID) {
            val confirmation = getConfirmationForIconDrop(viewId)
            mDelegate.handleAccessibleDrop(mView, getItemBounds(viewId), confirmation)
            return true
        }
        return false
    }

    override fun onClick(v: View) {
        onPerformActionForVirtualView(accessibilityFocusedVirtualViewId,
            AccessibilityNodeInfoCompat.ACTION_CLICK, null)
    }

    override fun onPopulateEventForVirtualView(id: Int, event: AccessibilityEvent) {
        if (id == ExploreByTouchHelper.INVALID_ID) {
            throw IllegalArgumentException("Invalid virtual view id")
        }
        event.contentDescription = mContext.getString(R.string.action_move_here)
    }

    override fun onPopulateNodeForVirtualView(id: Int, node: AccessibilityNodeInfoCompat) {
        if (id == ExploreByTouchHelper.INVALID_ID) {
            throw IllegalArgumentException("Invalid virtual view id")
        }

        node.contentDescription = getLocationDescriptionForIconDrop(id)
        node.setBoundsInParent(getItemBounds(id))

        node.addAction(AccessibilityNodeInfoCompat.ACTION_CLICK)
        node.isClickable = true
        node.isFocusable = true
    }

    protected abstract fun getLocationDescriptionForIconDrop(id: Int): String?

    protected abstract fun getConfirmationForIconDrop(id: Int): String?

    private fun getItemBounds(id: Int): Rect {
        val cellX = id % mView.countX
        val cellY = id / mView.countX
        val dragInfo = mDelegate.dragInfo!!
        mView.cellToRect(cellX, cellY, dragInfo.info!!.spanX, dragInfo.info!!.spanY, mTempRect)
        return mTempRect
    }

    companion object {
        const val INVALID_POSITION = -1

        private val sTempArray = IntArray(2)
    }
}
