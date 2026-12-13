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
package com.android.launcher3.touch

import android.util.Log
import android.view.View
import android.view.View.INVISIBLE
import android.view.View.OnLongClickListener
import android.view.View.VISIBLE
import com.android.launcher3.CellLayout
import com.android.launcher3.DropTarget
import com.android.launcher3.ItemInfo
import com.android.launcher3.Launcher
import com.android.launcher3.LauncherState.Companion.ALL_APPS
import com.android.launcher3.LauncherState.Companion.NORMAL
import com.android.launcher3.LauncherState.Companion.OVERVIEW
import com.android.launcher3.dragndrop.DragController
import com.android.launcher3.dragndrop.DragOptions
import com.android.launcher3.folder.Folder
import com.android.launcher3.testing.TestProtocol

/**
 * Class to handle long-clicks on workspace items and start drag as a result.
 */
class ItemLongClickListener private constructor() {

    companion object {

        @JvmField
        var INSTANCE_WORKSPACE = OnLongClickListener { v -> onWorkspaceItemLongClick(v) }

        @JvmField
        var INSTANCE_ALL_APPS = OnLongClickListener { v -> onAllAppsItemLongClick(v) }

        private fun onWorkspaceItemLongClick(v: View): Boolean {
            val launcher = Launcher.getLauncher(v.context)
            if (!canStartDrag(launcher)) return false
            if (!launcher.isInState(NORMAL) && !launcher.isInState(OVERVIEW)) return false
            if (v.tag !is ItemInfo) return false

            launcher.setWaitingForResult(null)
            beginDrag(v, launcher, v.tag as ItemInfo, DragOptions())
            return true
        }

        @JvmStatic
        fun beginDrag(v: View, launcher: Launcher, info: ItemInfo, dragOptions: DragOptions) {
            if (info.container >= 0) {
                val folder = Folder.getOpen(launcher)
                if (folder != null) {
                    if (!folder.iconsInReadingOrder.contains(v)) {
                        folder.close(true)
                    } else {
                        folder.startDrag(v, dragOptions)
                        return
                    }
                }
            }

            val longClickCellInfo = CellLayout.CellInfo(v, info)
            launcher.workspace.startDrag(longClickCellInfo, dragOptions)
        }

        private fun onAllAppsItemLongClick(v: View): Boolean {
            if (TestProtocol.sDebugTracing) {
                Log.d(TestProtocol.NO_CONTEXT_MENU, "onAllAppsItemLongClick1")
            }
            val launcher = Launcher.getLauncher(v.context)
            if (!canStartDrag(launcher)) return false
            if (TestProtocol.sDebugTracing) {
                Log.d(TestProtocol.NO_CONTEXT_MENU, "onAllAppsItemLongClick2")
            }
            // When we have exited all apps or are in transition, disregard long clicks
            if (!launcher.isInState(ALL_APPS) && !launcher.isInState(OVERVIEW)) return false
            if (TestProtocol.sDebugTracing) {
                Log.d(TestProtocol.NO_CONTEXT_MENU, "onAllAppsItemLongClick3")
            }
            if (launcher.workspace.isSwitchingState) return false

            // Start the drag
            val dragController = launcher.dragController
            dragController.addDragListener(object : DragController.DragListener {
                override fun onDragStart(dragObject: DropTarget.DragObject, options: DragOptions) {
                    v.visibility = INVISIBLE
                }

                override fun onDragEnd() {
                    v.visibility = VISIBLE
                    dragController.removeDragListener(this)
                }
            })

            val grid = launcher.deviceProfile
            val options = DragOptions()
            options.intrinsicIconScaleFactor = grid.allAppsIconSizePx.toFloat() / grid.iconSizePx
            launcher.workspace.beginDragShared(v, launcher.appsView, options)
            return false
        }

        @JvmStatic
        fun canStartDrag(launcher: Launcher?): Boolean {
            if (launcher == null) {
                return false
            }
            // We prevent dragging when we are loading the workspace as it is possible to pick up a
            // view that is subsequently removed from the workspace in startBinding().
            if (launcher.isWorkspaceLocked) return false
            // Return early if an item is already being dragged (e.g. when long-pressing two
            // shortcuts)
            if (launcher.dragController.isDragging) return false

            return true
        }
    }
}
