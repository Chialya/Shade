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
package com.android.launcher3

import android.util.Log
import android.view.View
import com.android.launcher3.folder.Folder
import com.android.launcher3.folder.FolderIcon
import com.android.launcher3.touch.ItemLongClickListener

interface WorkspaceLayoutManager {

    /**
     * At bind time, we use the rank (screenId) to compute x and y for hotseat items.
     * See [addInScreen].
     */
    fun addInScreenFromBind(child: View, info: ItemInfo) {
        var x = info.cellX
        var y = info.cellY
        if (info.container == LauncherSettings.Favorites.CONTAINER_HOTSEAT) {
            val screenId = info.screenId
            x = getHotseat().getCellXFromOrder(screenId)
            y = getHotseat().getCellYFromOrder(screenId)
        }
        addInScreen(child, info.container, info.screenId, x, y, info.spanX, info.spanY)
    }

    /**
     * Adds the specified child in the specified screen based on the {@param info}
     * See [addInScreen].
     */
    fun addInScreen(child: View, info: ItemInfo) {
        addInScreen(
            child, info.container, info.screenId, info.cellX, info.cellY,
            info.spanX, info.spanY
        )
    }

    /**
     * Adds the specified child in the specified screen. The position and dimension of
     * the child are defined by x, y, spanX and spanY.
     *
     * @param child The child to add in one of the workspace's screens.
     * @param screenId The screen in which to add the child.
     * @param x The X position of the child in the screen's grid.
     * @param y The Y position of the child in the screen's grid.
     * @param spanX The number of cells spanned horizontally by the child.
     * @param spanY The number of cells spanned vertically by the child.
     */
    fun addInScreen(
        child: View, container: Int, screenId: Int, x: Int, y: Int,
        spanX: Int, spanY: Int
    ) {
        if (container == LauncherSettings.Favorites.CONTAINER_DESKTOP) {
            if (getScreenWithId(screenId) == null) {
                Log.e(TAG, "Skipping child, screenId $screenId not found")
                // DEBUGGING - Print out the stack trace to see where we are adding from
                Throwable().printStackTrace()
                return
            }
        }
        if (screenId == EXTRA_EMPTY_SCREEN_ID) {
            // This should never happen
            throw RuntimeException("Screen id should not be EXTRA_EMPTY_SCREEN_ID")
        }

        val layout: CellLayout
        if (container == LauncherSettings.Favorites.CONTAINER_HOTSEAT) {
            layout = getHotseat()

            // Hide folder title in the hotseat
            if (child is FolderIcon) {
                child.textVisible = false
            }
        } else {
            // Show folder title if not in the hotseat
            if (child is FolderIcon) {
                child.textVisible = true
            }
            layout = getScreenWithId(screenId)!!
        }

        val genericLp = child.layoutParams
        val lp: CellLayout.LayoutParams
        if (genericLp == null || genericLp !is CellLayout.LayoutParams) {
            lp = CellLayout.LayoutParams(x, y, spanX, spanY)
        } else {
            lp = genericLp
            lp.cellX = x
            lp.cellY = y
            lp.cellHSpan = spanX
            lp.cellVSpan = spanY
        }

        if (spanX < 0 && spanY < 0) {
            lp.isLockedToGrid = false
        }

        // Get the canonical child id to uniquely represent this view in this screen
        val info = child.tag as ItemInfo
        val childId = info.getViewId()

        val markCellsAsOccupied = child !is Folder
        if (!layout.addViewToCellLayout(child, -1, childId, lp, markCellsAsOccupied)) {
            // TODO: This branch occurs when the workspace is adding views
            // outside of the defined grid
            // maybe we should be deleting these items from the LauncherModel?
            Log.e(TAG, "Failed to add to item at (" + lp.cellX + "," + lp.cellY + ") to CellLayout")
        }

        child.isHapticFeedbackEnabled = false
        child.setOnLongClickListener(ItemLongClickListener.INSTANCE_WORKSPACE)
        if (child is DropTarget) {
            onAddDropTarget(child)
        }
    }

    fun getHotseat(): Hotseat

    fun getScreenWithId(screenId: Int): CellLayout?

    fun onAddDropTarget(target: DropTarget) {}

    companion object {
        const val TAG = "Launcher.Workspace"

        // The screen id used for the empty screen always present to the right.
        const val EXTRA_EMPTY_SCREEN_ID = -201

        // The is the first screen. It is always present, even if its empty.
        const val FIRST_SCREEN_ID = 0
    }
}
