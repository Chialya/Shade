/*
 * Copyright (C) 2011 The Android Open Source Project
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

import android.content.Context
import android.text.TextUtils
import android.util.AttributeSet
import android.view.View
import com.android.launcher3.DropTarget.DragObject
import com.android.launcher3.accessibility.LauncherAccessibilityDelegate
import com.android.launcher3.compat.AccessibilityManagerCompat
import com.android.launcher3.dragndrop.DragOptions
import com.android.launcher3.views.Snackbar

open class DeleteDropTarget @JvmOverloads constructor(
    context: Context, attrs: AttributeSet?, defStyle: Int = 0
) : ButtonDropTarget(context, attrs, defStyle) {

    override fun onFinishInflate() {
        super.onFinishInflate()
        // Get the hover color
        mHoverColor = resources.getColor(R.color.delete_target_hover_tint, null)

        setDrawable(R.drawable.ic_remove_shadow)
    }

    override fun onDragStart(dragObject: DragObject, options: DragOptions) {
        super.onDragStart(dragObject, options)
        setTextBasedOnDragSource(dragObject.dragInfo!!)
    }

    /**
     * @return true for items that should have a "Remove" action in accessibility.
     */
    override fun supportsAccessibilityDrop(info: ItemInfo?, view: View?): Boolean {
        if (info is WorkspaceItemInfo) {
            // Support the action unless the item is in a context menu.
            return info.screenId >= 0
        }

        return info is LauncherAppWidgetInfo || info is FolderInfo
    }

    override fun getAccessibilityAction(): Int {
        return LauncherAccessibilityDelegate.REMOVE
    }

    override fun supportsDrop(info: ItemInfo?): Boolean {
        return true
    }

    /**
     * Set the drop target's text to either "Remove" or "Cancel" depending on the drag item.
     */
    private fun setTextBasedOnDragSource(item: ItemInfo) {
        if (!TextUtils.isEmpty(mText)) {
            mText = resources.getString(
                if (canRemove(item)) R.string.remove_drop_target_label
                else android.R.string.cancel
            )
            contentDescription = mText
            requestLayout()
        }
    }

    private fun canRemove(item: ItemInfo): Boolean {
        return item.id != ItemInfo.NO_ID
    }

    override fun onDrop(d: DragObject, options: DragOptions) {
        if (canRemove(d.dragInfo!!)) {
            mLauncher.modelWriter.prepareToUndoDelete()
        }
        super.onDrop(d, options)
    }

    override fun completeDrop(d: DragObject) {
        val item = d.dragInfo!!
        if (canRemove(item)) {
            val itemPage = mLauncher.workspace.currentPage
            onAccessibilityDrop(null, item)
            val modelWriter = mLauncher.modelWriter
            val onUndoClicked = Runnable { modelWriter.abortDelete(itemPage) }
            Snackbar.show(
                mLauncher, R.string.item_removed, R.string.undo,
                { modelWriter.commitDelete() }, onUndoClicked
            )
        }
    }

    /**
     * Removes the item from the workspace. If the view is not null, it also removes the view.
     */
    override fun onAccessibilityDrop(view: View?, item: ItemInfo?) {
        // Remove the item from launcher and the db, we can ignore the containerInfo in this call
        // because we already remove the drag view from the folder (if the drag originated from
        // a folder) in Folder.beginDrag()
        mLauncher.removeItem(view, item!!, true /* deleteFromDb */)
        mLauncher.workspace.stripEmptyScreens()
        AccessibilityManagerCompat.announce(
            mLauncher.dragLayer,
            context.getString(R.string.item_removed)
        )
    }
}
