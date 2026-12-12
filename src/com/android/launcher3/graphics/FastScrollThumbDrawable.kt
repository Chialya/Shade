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

package com.android.launcher3.graphics

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Matrix
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.drawable.Drawable

open class FastScrollThumbDrawable(
    private val mPaint: Paint,
    private val mIsRtl: Boolean
) : Drawable() {

    private val mPath = Path()

    override fun getOutline(outline: Outline) {
        // Since API 30 outlines support any path shape.
        outline.setPath(mPath)
    }

    override fun onBoundsChange(bounds: Rect) {
        mPath.reset()

        val r = bounds.height() * 0.5f
        // The path represents a rotate tear-drop shape, with radius of one corner is 1/5th of the
        // other 3 corners.
        val diameter = 2 * r
        val r2 = r / 5
        mPath.addRoundRect(
            bounds.left.toFloat(), bounds.top.toFloat(),
            bounds.left + diameter, bounds.top + diameter,
            floatArrayOf(r, r, r, r, r2, r2, r, r),
            Path.Direction.CCW)

        sMatrix.setRotate(-45f, bounds.left + r, bounds.top + r)
        if (mIsRtl) {
            sMatrix.postTranslate(bounds.width().toFloat(), 0f)
            sMatrix.postScale(-1f, 1f, bounds.width().toFloat(), 0f)
        }
        mPath.transform(sMatrix)
    }

    override fun draw(canvas: Canvas) {
        canvas.drawPath(mPath, mPaint)
    }

    override fun setAlpha(i: Int) {
        // Not supported
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        // Not supported
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT

    companion object {
        private val sMatrix = Matrix()
    }
}
