/*
 * Copyright (C) 2016 The Android Open Source Project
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

import android.view.ViewGroup
import com.android.launcher3.CellLayout
import com.android.launcher3.DropTarget.DragObject
import com.android.launcher3.Launcher
import com.android.launcher3.dragndrop.DragController.DragListener
import com.android.launcher3.dragndrop.DragOptions

/**
 * Utility listener to enable/disable accessibility drag flags for a ViewGroup
 * containing CellLayouts
 *
 * @param parent
 * @param dragType either [CellLayout.WORKSPACE_ACCESSIBILITY_DRAG] or
 *                 [CellLayout.FOLDER_ACCESSIBILITY_DRAG]
 */
open class AccessibleDragListenerAdapter(
    private val mViewGroup: ViewGroup, private val mDragType: Int
) : DragListener {

    override fun onDragStart(dragObject: DragObject, options: DragOptions) {
        enableAccessibleDrag(true)
    }

    override fun onDragEnd() {
        enableAccessibleDrag(false)
        Launcher.getLauncher(mViewGroup.context).dragController.removeDragListener(this)
    }

    protected open fun enableAccessibleDrag(enable: Boolean) {
        for (i in 0 until mViewGroup.childCount) {
            setEnableForLayout(mViewGroup.getChildAt(i) as CellLayout, enable)
        }
    }

    protected fun setEnableForLayout(layout: CellLayout, enable: Boolean) {
        layout.enableAccessibleDrag(enable, mDragType)
    }
}
