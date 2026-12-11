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

package amirz.shade.hidden

import android.content.Context
import android.text.TextUtils
import android.util.AttributeSet
import android.view.View
import com.android.launcher3.AppInfo
import com.android.launcher3.ButtonDropTarget
import com.android.launcher3.DropTarget
import com.android.launcher3.ItemInfo
import com.android.launcher3.R
import com.android.launcher3.dragndrop.DragOptions
import com.android.launcher3.views.Snackbar
import amirz.shade.util.AppReloader
import amirz.unread.UnreadSession

class HideDropTarget @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet?,
    defStyle: Int = 0
) : ButtonDropTarget(context, attrs, defStyle) {

    override fun onFinishInflate() {
        super.onFinishInflate()
        // Get the hover color
        mHoverColor = resources.getColor(R.color.delete_target_hover_tint, null)
        setDrawable(R.drawable.ic_eye_hide_shadow)
    }

    override fun onDragStart(dragObject: DropTarget.DragObject, options: DragOptions) {
        super.onDragStart(dragObject, options)
        setTextBasedOnDragSource(dragObject.dragInfo)
    }

    override fun supportsAccessibilityDrop(info: ItemInfo?, view: View?): Boolean = false

    override fun getAccessibilityAction(): Int = 0

    override fun supportsDrop(info: ItemInfo?): Boolean = canHide(info)

    /**
     * Set the drop target's text to either "Hide" or "Show" depending on the drag item.
     */
    private fun setTextBasedOnDragSource(item: ItemInfo?) {
        if (!TextUtils.isEmpty(mText) && item != null && canHide(item)) {
            val isHidden = HiddenAppsDatabase.isHidden(mLauncher, item)
            setDrawable(if (isHidden) R.drawable.ic_eye_unhide_shadow else R.drawable.ic_eye_hide_shadow)
            mText = resources.getString(
                if (isHidden) R.string.show_drop_target_label else R.string.hide_drop_target_label)
            contentDescription = mText
            requestLayout()
        }
    }

    private fun canHide(item: ItemInfo?): Boolean = item is AppInfo && item.id == ItemInfo.NO_ID

    override fun completeDrop(d: DropTarget.DragObject) {
        val item = d.dragInfo
        if (item != null && canHide(item)) {
            val isHidden = HiddenAppsDatabase.isHidden(mLauncher, item)
            HiddenAppsDatabase.setHidden(mLauncher, item, !isHidden)
            UnreadSession.getInstance(mLauncher).forceUpdate() // Show or hide notifications.
            AppReloader.get(mLauncher).reload(item)

            if (!isHidden) {
                val onUndoClicked = Runnable {
                    HiddenAppsDatabase.setHidden(mLauncher, item, false)
                    UnreadSession.getInstance(mLauncher).forceUpdate()
                    AppReloader.get(mLauncher).reload(item)
                }
                Snackbar.show(mLauncher, R.string.item_hidden, R.string.undo, null, onUndoClicked)
            }
        }
    }

    override fun onAccessibilityDrop(view: View?, item: ItemInfo?) {}
}
