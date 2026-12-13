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

package com.android.launcher3.shortcuts

import android.content.Context
import android.content.pm.ShortcutInfo
import android.graphics.Point
import android.text.TextUtils
import android.util.AttributeSet
import android.view.View
import android.widget.FrameLayout
import com.android.launcher3.BubbleTextView
import com.android.launcher3.Launcher
import com.android.launcher3.R
import com.android.launcher3.Utilities
import com.android.launcher3.WorkspaceItemInfo
import com.android.launcher3.popup.PopupContainerWithArrow

/**
 * A [android.widget.FrameLayout] that contains a [DeepShortcutView].
 * This lets us animate the DeepShortcutView (icon and text) separately from the background.
 */
open class DeepShortcutView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null, defStyle: Int = 0
) : FrameLayout(context, attrs, defStyle) {

    lateinit var bubbleText: BubbleTextView
        private set
    lateinit var iconView: View
        private set
    private lateinit var mDivider: View

    private var mInfo: WorkspaceItemInfo? = null
    var detail: ShortcutInfo? = null
        private set

    override fun onFinishInflate() {
        super.onFinishInflate()
        bubbleText = findViewById(R.id.bubble_text)
        iconView = findViewById(R.id.icon)
        mDivider = findViewById(R.id.divider)
    }

    fun setDividerVisibility(visibility: Int) {
        mDivider.visibility = visibility
    }

    fun setWillDrawIcon(willDraw: Boolean) {
        iconView.visibility = if (willDraw) View.VISIBLE else View.INVISIBLE
    }

    fun willDrawIcon(): Boolean = iconView.visibility == View.VISIBLE

    /**
     * Returns the position of the center of the icon relative to the container.
     */
    val iconCenter: Point
        get() {
            sTempPoint.x = measuredHeight / 2
            sTempPoint.y = sTempPoint.x
            if (Utilities.isRtl(resources)) {
                sTempPoint.x = measuredWidth - sTempPoint.x
            }
            return sTempPoint
        }

    /** package private  */
    fun applyShortcutInfo(
        info: WorkspaceItemInfo, detail: ShortcutInfo,
        container: PopupContainerWithArrow
    ) {
        mInfo = info
        this.detail = detail
        bubbleText.applyFromWorkspaceItem(info)
        iconView.background = bubbleText.icon

        // Use the long label as long as it exists and fits.
        val longLabel = detail.longLabel
        val availableWidth = bubbleText.width - bubbleText.totalPaddingLeft -
            bubbleText.totalPaddingRight
        val usingLongLabel = !TextUtils.isEmpty(longLabel) &&
            bubbleText.paint.measureText(longLabel.toString()) <= availableWidth
        bubbleText.text = if (usingLongLabel) longLabel else detail.shortLabel

        // TODO: Add the click handler to this view directly and not the child view.
        bubbleText.setOnClickListener(container.getItemClickListener())
        bubbleText.setOnLongClickListener(container)
        bubbleText.setOnTouchListener(container)
    }

    /**
     * Returns the shortcut info that is suitable to be added on the homescreen
     */
    val finalInfo: WorkspaceItemInfo
        get() {
            val badged = WorkspaceItemInfo(mInfo!!)
            // Queue an update task on the worker thread. This ensures that the badged
            // shortcut eventually gets its icon updated.
            Launcher.getLauncher(context).model.updateAndBindWorkspaceItem(badged, detail)
            return badged
        }

    companion object {
        private val sTempPoint = Point()
    }
}
