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

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Point
import android.view.View
import com.android.launcher3.Launcher
import com.android.launcher3.Utilities
import com.android.launcher3.graphics.DragPreviewProvider

/**
 * Extension of [DragPreviewProvider] which generates bitmaps scaled to the default icon size.
 */
open class ShortcutDragPreviewProvider(icon: View, private val mPositionShift: Point) :
    DragPreviewProvider(icon) {

    override fun createDragBitmap(): Bitmap {
        val d = mView.background!!
        val bounds = getDrawableBounds(d)

        val size = Launcher.getLauncher(mView.context).deviceProfile.iconSizePx
        val b = Bitmap.createBitmap(
            size + blurSizeOutline,
            size + blurSizeOutline,
            Bitmap.Config.ARGB_8888)

        val canvas = Canvas(b)
        canvas.translate((blurSizeOutline / 2).toFloat(), (blurSizeOutline / 2).toFloat())
        canvas.scale(size.toFloat() / bounds.width(), size.toFloat() / bounds.height(), 0f, 0f)
        canvas.translate(bounds.left.toFloat(), bounds.top.toFloat())
        d.draw(canvas)
        return b
    }

    override fun getScaleAndPosition(preview: Bitmap, outPos: IntArray): Float {
        val launcher = Launcher.getLauncher(mView.context)
        val iconSize = getDrawableBounds(mView.background!!).width()
        val scale = launcher.dragLayer.getLocationInDragLayer(mView, outPos)

        var iconLeft = mView.paddingStart
        if (Utilities.isRtl(mView.resources)) {
            iconLeft = mView.width - iconSize - iconLeft
        }

        outPos[0] += Math.round(scale * iconLeft + (scale * iconSize - preview.width) / 2 +
            mPositionShift.x)
        outPos[1] += Math.round((scale * mView.height - preview.height) / 2 +
            mPositionShift.y)
        val size = launcher.deviceProfile.iconSizePx.toFloat()
        return scale * iconSize / size
    }
}
