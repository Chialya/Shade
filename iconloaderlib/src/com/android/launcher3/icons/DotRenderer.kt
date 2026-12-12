/*
 * Copyright (C) 2017 The Android Open Source Project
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

package com.android.launcher3.icons

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Paint.ANTI_ALIAS_FLAG
import android.graphics.Paint.FILTER_BITMAP_FLAG
import android.graphics.Path
import android.graphics.PathMeasure
import android.graphics.Rect
import android.util.Log
import android.view.ViewDebug
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Used to draw a notification dot on top of an icon.
 */
class DotRenderer(iconSizePx: Int, iconShapePath: Path, pathSize: Int) {

    private val mCircleRadius: Float
    private val mCirclePaint = Paint(ANTI_ALIAS_FLAG or FILTER_BITMAP_FLAG)

    private val mBackgroundWithShadow: Bitmap
    private val mBitmapOffset: Float

    // Stores the center x and y position as a percentage (0 to 1) of the icon size
    private val mRightDotPosition: FloatArray
    private val mLeftDotPosition: FloatArray

    init {
        val size = (SIZE_PERCENTAGE * iconSizePx).roundToInt()
        val builder = ShadowGenerator.Builder(Color.TRANSPARENT)
        builder.ambientShadowAlpha = 88
        mBackgroundWithShadow = builder.setupBlurForSize(size).createPill(size, size)
        mCircleRadius = builder.radius
        mBitmapOffset = -mBackgroundWithShadow.height * 0.5f // Same as width.

        // Find the points on the path that are closest to the top left and right corners.
        mLeftDotPosition = getPathPoint(iconShapePath, pathSize.toFloat(), -1f)
        mRightDotPosition = getPathPoint(iconShapePath, pathSize.toFloat(), 1f)
    }

    fun getLeftDotPosition(): FloatArray = mLeftDotPosition

    fun getRightDotPosition(): FloatArray = mRightDotPosition

    /**
     * Draw a circle on top of the canvas according to the given params.
     */
    fun draw(canvas: Canvas, params: DrawParams?) {
        if (params == null) {
            Log.e(TAG, "Invalid null argument(s) passed in call to draw.")
            return
        }
        canvas.save()

        val iconBounds = params.iconBounds
        val dotPosition = if (params.leftAlign) mLeftDotPosition else mRightDotPosition
        val dotCenterX = iconBounds.left + iconBounds.width() * dotPosition[0]
        val dotCenterY = iconBounds.top + iconBounds.height() * dotPosition[1]

        // Ensure dot fits entirely in canvas clip bounds.
        val canvasBounds = canvas.clipBounds
        val offsetX = if (params.leftAlign)
            max(0f, canvasBounds.left - (dotCenterX + mBitmapOffset))
        else
            min(0f, canvasBounds.right - (dotCenterX - mBitmapOffset))
        val offsetY = max(0f, canvasBounds.top - (dotCenterY + mBitmapOffset))

        // We draw the dot relative to its center.
        canvas.translate(dotCenterX + offsetX, dotCenterY + offsetY)
        canvas.scale(params.scale, params.scale)

        mCirclePaint.color = Color.BLACK
        canvas.drawBitmap(mBackgroundWithShadow, mBitmapOffset, mBitmapOffset, mCirclePaint)
        mCirclePaint.color = params.color
        canvas.drawCircle(0f, 0f, mCircleRadius, mCirclePaint)
        canvas.restore()
    }

    class DrawParams {
        /** The color (possibly based on the icon) to use for the dot.  */
        @JvmField
        @ViewDebug.ExportedProperty(category = "notification dot", formatToHexString = true)
        var color: Int = 0

        /** The bounds of the icon that the dot is drawn on top of.  */
        @JvmField
        @ViewDebug.ExportedProperty(category = "notification dot")
        var iconBounds: Rect = Rect()

        /** The progress of the animation, from 0 to 1.  */
        @JvmField
        @ViewDebug.ExportedProperty(category = "notification dot")
        var scale: Float = 0f

        /** Whether the dot should align to the top left of the icon rather than the top right.  */
        @JvmField
        @ViewDebug.ExportedProperty(category = "notification dot")
        var leftAlign: Boolean = false
    }

    companion object {
        private const val TAG = "DotRenderer"

        // The dot size is defined as a percentage of the app icon size.
        private const val SIZE_PERCENTAGE = 0.228f

        private fun getPathPoint(path: Path, size: Float, direction: Float): FloatArray {
            val halfSize = size / 2
            // Small delta so that we don't get a zero size triangle
            val delta = 1f
            val x = halfSize + direction * halfSize
            val trianglePath = Path()
            trianglePath.moveTo(halfSize, halfSize)
            trianglePath.lineTo(x + delta * direction, 0f)
            trianglePath.lineTo(x, -delta)
            trianglePath.close()
            trianglePath.op(path, Path.Op.INTERSECT)

            val pos = FloatArray(2)
            PathMeasure(trianglePath, false).getPosTan(0f, pos, null)
            pos[0] = pos[0] / size
            pos[1] = pos[1] / size
            return pos
        }
    }
}
