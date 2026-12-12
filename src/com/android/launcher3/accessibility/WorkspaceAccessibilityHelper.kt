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
import android.text.TextUtils
import android.view.View
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import com.android.launcher3.AppInfo
import com.android.launcher3.CellLayout
import com.android.launcher3.FolderInfo
import com.android.launcher3.ItemInfo
import com.android.launcher3.Launcher
import com.android.launcher3.R
import com.android.launcher3.WorkspaceItemInfo
import com.android.launcher3.accessibility.LauncherAccessibilityDelegate.DragType

/**
 * Implementation of [DragAndDropAccessibilityDelegate] to support DnD on workspace.
 */
class WorkspaceAccessibilityHelper(layout: CellLayout) : DragAndDropAccessibilityDelegate(layout) {

    private val mTempRect = Rect()
    private val mTempCords = IntArray(2)

    /**
     * Find the virtual view id corresponding to the top left corner of any drop region by which
     * the passed id is contained. For an icon, this is simply
     */
    override fun intersectsValidDropTarget(id: Int): Int {
        val mCountX = mView.countX
        val mCountY = mView.countY

        val x = id % mCountX
        val y = id / mCountX
        val dragInfo = mDelegate.dragInfo!!

        if (dragInfo.dragType == DragType.WIDGET && !mView.acceptsWidget()) {
            return INVALID_POSITION
        }

        if (dragInfo.dragType == DragType.WIDGET) {
            // For a widget, every cell must be vacant. In addition, we will return any valid
            // drop target by which the passed id is contained.
            var fits: Boolean

            // These represent the amount that we can back off if we hit a problem. They
            // get consumed as we move up and to the right, trying new regions.
            val spanX = dragInfo.info!!.spanX
            val spanY = dragInfo.info!!.spanY

            for (m in 0 until spanX) {
                for (n in 0 until spanY) {

                    fits = true
                    val x0 = x - m
                    val y0 = y - n

                    if (x0 < 0 || y0 < 0) continue

                    for (i in x0 until x0 + spanX) {
                        if (!fits) break
                        for (j in y0 until y0 + spanY) {
                            if (i >= mCountX || j >= mCountY || mView.isOccupied(i, j)) {
                                fits = false
                                break
                            }
                        }
                    }
                    if (fits) {
                        return x0 + mCountX * y0
                    }
                }
            }
            return INVALID_POSITION
        } else {
            // For an icon, we simply check the view directly below
            val child = mView.getChildAt(x, y)
            if (child == null || child === dragInfo.item) {
                // Empty cell. Good for an icon or folder.
                return id
            } else if (dragInfo.dragType != DragType.FOLDER) {
                // For icons, we can consider cells that have another icon or a folder.
                val info = child.tag as ItemInfo?
                if (info is AppInfo || info is FolderInfo || info is WorkspaceItemInfo) {
                    return id
                }
            }
            return INVALID_POSITION
        }
    }

    override fun getConfirmationForIconDrop(id: Int): String {
        val x = id % mView.countX
        val y = id / mView.countX
        val dragInfo = mDelegate.dragInfo!!

        val child = mView.getChildAt(x, y)
        if (child == null || child === dragInfo.item) {
            return mContext.getString(R.string.item_moved)
        } else {
            val info = child.tag as ItemInfo?
            if (info is AppInfo || info is WorkspaceItemInfo) {
                return mContext.getString(R.string.folder_created)
            } else if (info is FolderInfo) {
                return mContext.getString(R.string.added_to_folder)
            }
        }
        return ""
    }

    override fun onPopulateNodeForVirtualView(id: Int, node: AccessibilityNodeInfoCompat) {
        super.onPopulateNodeForVirtualView(id, node)

        // ExploreByTouchHelper does not currently handle view scale.
        // Update BoundsInScreen to appropriate value.
        val dragLayer = Launcher.getLauncher(mView.context).dragLayer
        mTempCords[1] = 0
        mTempCords[0] = 0
        val scale = dragLayer.getDescendantCoordRelativeToSelf(mView, mTempCords)

        node.getBoundsInParent(mTempRect)
        mTempRect.left = mTempCords[0] + (mTempRect.left * scale).toInt()
        mTempRect.right = mTempCords[0] + (mTempRect.right * scale).toInt()
        mTempRect.top = mTempCords[1] + (mTempRect.top * scale).toInt()
        mTempRect.bottom = mTempCords[1] + (mTempRect.bottom * scale).toInt()
        node.setBoundsInScreen(mTempRect)
    }

    override fun getLocationDescriptionForIconDrop(id: Int): String? {
        val x = id % mView.countX
        val y = id / mView.countX
        val dragInfo = mDelegate.dragInfo!!
        val child = mView.getChildAt(x, y)
        return if (child == null || child === dragInfo.item) {
            mView.getItemMoveDescription(x, y)
        } else {
            getDescriptionForDropOver(child, mContext)
        }
    }

    companion object {
        @JvmStatic
        fun getDescriptionForDropOver(overChild: View, context: Context): String {
            val info = overChild.tag as ItemInfo?
            if (info is WorkspaceItemInfo) {
                return context.getString(R.string.create_folder_with, info.title)
            } else if (info is FolderInfo) {
                if (TextUtils.isEmpty(info.title)) {
                    // Find the first item in the folder.
                    var firstItem: WorkspaceItemInfo? = null
                    for (shortcut in info.contents) {
                        if (firstItem == null || firstItem.rank > shortcut.rank) {
                            firstItem = shortcut
                        }
                    }

                    if (firstItem != null) {
                        return context.getString(R.string.add_to_folder_with_app, firstItem.title)
                    }
                }
                return context.getString(R.string.add_to_folder, info.title)
            }
            return ""
        }
    }
}
